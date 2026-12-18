package app.wisp.browser

import android.content.Intent
import android.os.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import java.io.File
import java.net.*
import java.util.concurrent.*
import java.time.*

class Acceptance {
    @get:Rule val test = TestName()
    val runner = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(runner)
    private val context = runner.targetContext
    private val server = MockWebServer()
    val base get() = "http://127.0.0.1:${server.port}"
    private val reports = ConcurrentHashMap<String, LinkedBlockingQueue<JSONObject>>()
    private val count = ConcurrentHashMap<String, Int>()
    private val cookies = ConcurrentHashMap<String, String>()
    val requests = ConcurrentHashMap<String, String>()
    private val replies = LinkedBlockingQueue<JSONObject>()
    private val receiver = Messenger(Handler(Looper.getMainLooper()) {
        replies.offer(JSONObject(it.data.getString("json")!!))
        true
    })
    private fun queue(path: String) = reports.computeIfAbsent(path) { LinkedBlockingQueue() }
    private fun asset(name: String) = runner.context.assets.open(name).bufferedReader().use { it.readText() }
    private fun page(body: String) = MockResponse().setHeader("Cache-Control","no-store")
        .setHeader("Content-Type","text/html; charset=utf-8")
        .setBody("""<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">$body""")

    @Before fun setup() {
        Configurator.getInstance().setWaitForIdleTimeout(500)
        device.setOrientationNatural()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.substringBefore('?')
                if (request.method == "POST") {
                    val json = JSONObject(request.body.readUtf8())
                        .put("requestCookie", cookies[path].orEmpty())
                        .put("accept",request.getHeader("Accept-Language"))
                    queue(path).offer(json)
                    return MockResponse().setResponseCode(204)
                }
                count.merge(path, 1, Int::plus)
                cookies[path] = request.getHeader("Cookie").orEmpty()
                requests[path] = request.path!!
                privacyRoute(request)?.let { return it }
                return when (path) {
                    "/region" -> {
                        val key = request.path!!.substringAfter('?')
                        val response = MockResponse()
                        if (key == "slow") response.setBodyDelay(35, TimeUnit.SECONDS)
                        val zone = when(key) {
                            "US" -> "America/Los_Angeles"
                            "JP" -> "Asia/Tokyo"
                            else -> ZoneId.systemDefault().id
                        }
                        response.setBody("""{"success":true,"ip":"192.0.2.1","country_code":"${if(key=="same" || key=="slow") "US" else key}","timezone":{"id":"$zone"}}""")
                    }
                    "/storage-worker.js" -> MockResponse().setHeader("Content-Type","application/javascript")
                        .setBody(storageRoute(path)!!)
                    "/probe" -> MockResponse().setHeader("Cache-Control","no-store")
                        .setHeader("Content-Type","text/html; charset=utf-8")
                        .setBody(asset("probe.html"))
                    "/storage","/permissions","/rtc" -> page(asset(path.drop(1)+".html"))
                    "/a" -> page("""<title>PAGE_A</title><a href="/b">打开乙页</a>""")
                    "/b" -> page("<title>PAGE_B</title>乙页")
                    "/body" -> page("""<span id="body">MMMMMMMM</span><script>fetch('/body',{method:'POST',body:JSON.stringify({width:document.querySelector('span').getBoundingClientRect().width})})</script>""")
                    "/link" -> page("""<a style="display:block;padding:32px" href="$base/privacy.html?${request.path!!.substringAfter('?')}">跨站访问</a>""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start(InetAddress.getByName("0.0.0.0"),0)
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        home()
    }

    @After fun teardown() {
        try {
            if (MainActivity.remote != null) destroy()
        } finally {
            server.shutdown()
            device.unfreezeRotation()
        }
    }

    fun record(s: String) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val output = if (directory != null) File(directory) else context.getExternalFilesDir(null)!!
        output.mkdirs()
        File(output, "${test.methodName}.txt").appendText("$s\n")
        android.util.Log.i("WispTest", "${test.methodName} $s")
    }

    private fun await(label: String, timeoutMs: Long = 30_000L, condition: () -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + timeoutMs
        do {
            if (condition()) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < limit)
        error("${test.methodName} timeout $label, activity=${device.currentPackageName} requests=$count media=${queue("/permissions").peek()}")
    }

    private fun element(label: String): UiObject2? =
        device.findObject(By.text(label)) ?: device.findObject(By.desc(label))

    fun click(s: String) {
        var target: UiObject2? = null
        await("click $s") { target = element(s); target != null }
        target!!.click()
    }

    fun waitText(s: String) {
        await("text or page title $s") {
            device.hasObject(By.textContains(s)) || info().optString("title") == s
        }
    }

    fun home() = await("首页可用且 Binder 已断开") {
        MainActivity.remote == null && element("新建环境")?.isEnabled == true
    }
    fun dirty() = context.marker.exists()
    fun command(name: String) {
        MainActivity.remote!!.send(Message.obtain().apply {
            data = Bundle().apply { putString("command", name) }
            replyTo = receiver
        })
    }
    fun info(): JSONObject {
        command("info")
        return replies.poll(3, TimeUnit.SECONDS) ?: error("浏览进程未返回状态")
    }
    fun start(vararg options: Pair<String,Any>) {
        home()
        Hooks.next = Bundle().apply {
            putString("endpoint", "$base/region?same")
            for ((k,v) in options) when (v) {
                is String -> putString(k,v)
                is Boolean -> putBoolean(k,v)
                is Float -> putFloat(k,v)
            }
        }
        val button = element("新建环境")!!
        val center = button.visibleCenter
        button.click()
        if (test.methodName in listOf("M01","M02")) device.click(center.x,center.y)
        await("创建浏览环境") { element("地址栏")?.isEnabled == true && element("退回主界面") != null }
        record("start " + info())
    }

    fun destroy() {
        if (MainActivity.remote == null) return
        if (test.methodName == "M02") {
            click("退回主界面")
            click("环境管理")
            val row = device.wait(Until.findObject(By.descStartsWith("查看环境 ")), 5000)!!
            val y = row.visibleCenter.y
            device.swipe(row.visibleCenter.x, y, device.displayWidth / 4, y, 16)
            val remove = device.wait(Until.findObject(By.descStartsWith("删除环境 ")), 5000)!!
            remove.click()
            val confirm = device.wait(Until.findObject(By.descStartsWith("确认删除环境 ")), 5000)!!
            assertNotNull(MainActivity.remote)
            confirm.click()
            await("环境已移除") { MainActivity.remote == null && !device.hasObject(By.descStartsWith("查看环境 ")) }
            device.pressBack()
        } else command("destroy")
        home()
        assertFalse("清理标记应移除", dirty())
    }

    fun navigate(path: String) {
        val url = if (path.startsWith("/")) base + path else path
        await("地址栏可用") { element("地址栏")?.isEnabled == true }
        val field = element("地址栏")!!
        field.click()
        field.text = url
        device.pressEnter()
    }

    fun refresh() = click("刷新")
    fun report(path: String): JSONObject = queue(path).poll(30, TimeUnit.SECONDS)
        ?: error("${test.methodName} missing POST $path requests=$count state=${info()}")
    fun probe(): JSONObject {
        navigate("/probe")
        return measurement()
    }

    private fun measurement(): JSONObject {
        val data = report("/probe")
        assertTrue("探针要求安全上下文", data.getBoolean("secure"))
        waitText("PROBE_OK")
        record(data.toString())
        return data
    }

    private fun at(path: String, title: String) {
        await("$path $title") {
            val state = info()
            state.optString("title") == title && state.optString("url") == base + path && count.containsKey(path)
        }
    }

    @Test fun M01() {
        start()
        val original = info()
        navigate("/a")
        at("/a","PAGE_A")
        click("打开乙页")
        at("/b","PAGE_B")
        click("后退")
        at("/a","PAGE_A")
        click("前进")
        at("/b","PAGE_B")
        val n = count.getValue("/b")
        refresh()
        await("刷新产生新请求") { count.getValue("/b") > n }
        at("/b","PAGE_B")
        click("历史记录")
        click(base + "/a")
        at("/a","PAGE_A")
        click("历史记录")
        click("清空记录")
        click("确认清空")
        await("清空后不能后退") { element("后退")?.isEnabled == false }
        click("历史记录")
        waitText("当前环境还没有访问记录。")
        click("关闭")
        val port = ServerSocket(0).use { it.localPort }
        navigate("http://127.0.0.1:$port/a")
        waitText("加载失败，点击重试")
        click("加载失败，点击重试")
        waitText("加载失败，点击重试")
        command("recreate")
        await("Activity 重建") { element("地址栏") != null && info().getInt("instance") != original.getInt("instance") }
        for (k in listOf("choice","context","pid")) assertEquals(k,original.get(k),info().get(k))
    }

    @Test fun M02() {
        val pid = android.os.Process.myPid()
        val ids = mutableSetOf<String>()
        repeat(3) {
            start()
            val state = info()
            assertTrue(ids.add(state.getString("context")))
            assertEquals("",state.getString("url"))
            click("历史记录")
            waitText("当前环境还没有访问记录。")
            click("关闭")
            navigate("/a")
            at("/a","PAGE_A")
            destroy()
            assertEquals(pid, android.os.Process.myPid())
            assertFalse(File("/proc/${state.getInt("pid")}").exists())
        }
    }

    @Test fun M03() = storageTest()
    @Test fun M04() {
        val phone = ZoneId.systemDefault()
        val errors = mutableListOf<String>()
        for (key in listOf("invalid", "slow", "FR")) {
            home()
            Hooks.next = Bundle().apply { putString("endpoint", "$base/region?$key") }
            val started = SystemClock.elapsedRealtime()
            click("新建环境")
            val reason = if (key == "FR") UNSUPPORTED_REGION else "出口 IP 查询失败，请重试"
            await("无效或不支持的出口必须阻止创建", 33_000L) { element(reason) != null }
            if (key == "slow") assertTrue("出口查询过早超时", SystemClock.elapsedRealtime() - started >= 30_000L)
            assertNull(MainActivity.remote)
            click("关闭")
        }
        for (key in listOf("US","JP","same","HK","ID","PH")) {
            start("endpoint" to "$base/region?$key")
            val data = probe()
            val first = data.getJSONObject("first")
            val expected = when(key) {
                "US","same" -> "en-US"
                "JP" -> "ja-JP"
                "HK" -> "zh-HK"
                "ID" -> "id-ID"
                "PH" -> "fil-PH"
                else -> error(key)
            }
            val label = info().getString("region")
            for (actual in listOf(first.getString("language"),first.getJSONArray("languages").getString(0),
                data.getString("accept").substringBefore(',').substringBefore(';')))
                assertEquals(key, expected.lowercase(),actual.lowercase())
            val zone = when(key) {
                "US" -> "America/Los_Angeles"
                "JP" -> "Asia/Tokyo"
                "same","HK","ID","PH" -> ZoneId.systemDefault().id
                else -> error(key)
            }
            val target = ZoneId.of(zone)
            assertEquals("Android 系统时区不能改变", phone, ZoneId.systemDefault())
            assertTrue(label, label.contains(target.id))
            for (sample in listOf(first, data.getJSONObject("second"))) {
                val actual = ZoneId.of(sample.getString("zone"))
                if (actual.normalized() != target.normalized())
                    errors.add("$key Intl expected=$target actual=$actual")
                for ((month, field) in listOf(1 to "janOffset", 7 to "julOffset")) {
                    val instant = LocalDate.of(2026, month, 15).atTime(12, 0).toInstant(ZoneOffset.UTC)
                    val expectedOffset = -target.rules.getOffset(instant).totalSeconds / 60
                    val offset = sample.getInt(field)
                    if (offset != expectedOffset)
                        errors.add("$key $field expected=$expectedOffset actual=$offset")
                }
            }
            destroy()
        }
        assertTrue(errors.joinToString(), errors.isEmpty())
        val la = ZoneId.of("America/Los_Angeles")
        for ((month,offset) in listOf(1 to -8,7 to -7))
            assertEquals(offset*3600,LocalDate.of(2026,month,15).atStartOfDay(la).offset.totalSeconds)
    }

    @Test fun M05() {
        val colors = mutableListOf<Boolean>()
        val widths = mutableListOf<Double>()
        val body = mutableListOf<Double>()
        for ((index, scale) in listOf(.85f,1f,1.15f,1.3f).withIndex()) {
            val dark = index%2 == 0
            start("profile" to "720x1600_300","scale" to scale,"dark" to dark)
            val first = probe().getJSONObject("first")
            assertEquals("D01 at font scale $scale", 1.875, first.getDouble("dpr"), .01)
            colors.add(first.getBoolean("dark"))
            widths.add(first.getDouble("textWidth"))
            refresh()
            assertEquals(widths.last(),measurement().getJSONObject("first").getDouble("textWidth"),1.0)
            navigate("/body")
            body.add(report("/body").getDouble("width"))
            refresh()
            assertEquals(body.last(),report("/body").getDouble("width"),1.0)
            destroy()
        }
        record("dark=$colors probe=$widths body=$body")
        assertEquals(listOf(true,false,true,false), colors)
        assertTrue("probe=$widths body=$body", widths.zipWithNext().all { it.first < it.second } ||
            (widths.distinct().size == 1 && body.zipWithNext().all { it.first < it.second }))
    }
    @Test fun M06() = privacyTest()
    @Test fun M07() = mediaTest()
    @Test fun M08() = recoveryTest()

    private fun display(id: String) {
        val (width,height,dpi) = id.split("x","_").map(String::toInt)
        val density = dpi/160.0
        start("profile" to id, "scale" to 1f)
        val actualDpi = info().getInt("dpi")
        val first = probe()
        refresh()
        val second = measurement()
        click("测试链接")
        at("/b","PAGE_B")
        assertEquals(id,dpi,actualDpi)
        for (pair in listOf(first,second)) for (key in listOf("first","second")) {
            val sample = pair.getJSONObject(key)
            assertEquals(id,density,sample.getDouble("dpr"),.01)
            assertEquals(id,width/density,sample.getDouble("width"),1.0)
            assertEquals(id,height/density,sample.getDouble("height"),1.0)
            assertTrue("$id $sample",sample.getInt("innerWidth") > 0 && sample.getInt("innerHeight") > 0)
        }
    }
    @Test fun D01() = display("720x1600_300")
    @Test fun D02() = display("720x1600_320")
    @Test fun D03() = display("720x1612_320")
    @Test fun D04() = display("1080x2340_480")
    @Test fun D05() = display("1080x2400_420")
    @Test fun D06() = display("1080x2400_450")
    @Test fun D07() = display("1080x2400_480")
    @Test fun D08() = display("1080x2404_390")
    @Test fun D09() = display("1080x2408_450")
    @Test fun D10() = display("1080x2412_480")
    @Test fun D11() = display("1080x2424_420")
    @Test fun D12() = display("1080x2520_450")
}
