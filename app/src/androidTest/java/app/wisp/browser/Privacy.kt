package app.wisp.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest

/** M06 uses actual page URL, canvas output and GeckoView runtime/session settings. */
fun Acceptance.privacyTest() {
    val suffix = System.nanoTime().toString()
    var firstCanvas = ""
    start("strip" to false)
    try {
        val baseline = base.replace("127.0.0.1", "localhost") + "/link?gv_track=track-$suffix&business=keep-$suffix"
        navigate(baseline)
        click("跨站访问")
        waitText("PRIVACY_OK")
        val unstripped = report("/privacy-report")
        val baselineUrl = requests.getValue("/privacy.html")
        assertTrue("M06 strip disabled must preserve gv_track, actual=$baselineUrl", baselineUrl.contains("gv_track=track-$suffix"))
        assertTrue("M06 business query must survive, actual=$baselineUrl", baselineUrl.contains("business=keep-$suffix"))
        val settings = info()
        assertTrue("M06 private session must be enabled, actual=$settings", settings.optBoolean("private"))
        assertTrue("M06 tracking protection must be enabled, actual=$settings", settings.optBoolean("tracking"))
        assertTrue("M06 strict protection must be enabled, actual=$settings", settings.optBoolean("strict"))
        assertTrue("M06 isolated private cookies must be enabled, actual=$settings", settings.optBoolean("isolated"))
        val blocked = settings.optInt("blocked")
        record(if (blocked > 0) "M06 观察到列表阻断 events=$blocked" else "M06 未观察到列表阻断")
        val canvas1 = unstripped.getString("canvas")
        val canvas2 = unstripped.getString("canvasAgain")
        assertTrue("M06 canvas output must be a nonempty data URL", canvas1.startsWith("data:image/png;base64,"))
        assertTrue("M06 repeated canvas output must be nonempty", canvas2.startsWith("data:image/png;base64,"))
        firstCanvas = canvas1
        record("M06 canvas same-page equal=${canvas1 == canvas2}")

        val port = base.substringAfterLast(':').substringBefore('/')
        val local = "http://localhost:$port"
        navigate("$local/privacy-cookie.html?mode=write")
        waitText("COOKIE_REPORT_OK")
        val firstParty = report("/privacy-report")
        assertTrue("M06 first-party Secure cookie must be accepted by localhost, report=$firstParty", firstParty.optString("cookie").contains("wisp_m06="))
        navigate("http://127.0.0.1:$port/cookie-top?third=localhost&mode=write")
        waitText("COOKIE_FRAME_OK")
        val isolatedWrite = report("/privacy-report")
        assertTrue("M06 partitioned third-party cookie must write under top-level 127.0.0.1, report=$isolatedWrite", isolatedWrite.optString("cookie").contains("wisp_m06="))
        navigate("http://127.0.0.1:$port/cookie-top?third=localhost&mode=read")
        waitText("COOKIE_FRAME_OK")
        val isolatedRead = report("/privacy-report")
        assertTrue("M06 cookie must read back under its original top-level site, report=$isolatedRead", isolatedRead.optString("cookie").contains("wisp_m06="))
        navigate("http://127.0.0.2:$port/cookie-top?third=localhost&mode=read")
        waitText("COOKIE_FRAME_OK")
        val otherTop = report("/privacy-report")
        assertFalse("M06 third-party cookie must not cross top-level site partitions, report=$otherTop", otherTop.optString("cookie").contains("wisp_m06="))
        record("M06 cookie partition same-site-top=${isolatedRead.optString("cookie").contains("wisp_m06=")} other-top=${otherTop.optString("cookie").contains("wisp_m06=")}")
    } finally { destroy() }

    start("strip" to true)
    try {
        navigate(base.replace("127.0.0.1", "localhost") + "/link?gv_track=track-$suffix&business=keep-$suffix")
        click("跨站访问")
        waitText("PRIVACY_OK")
        val stripped = report("/privacy-report")
        val actual = requests.getValue("/privacy.html")
        assertFalse("M06 strip enabled must remove gv_track, actual=$actual", actual.contains("gv_track="))
        assertTrue("M06 strip enabled must retain business, actual=$actual", actual.contains("business=keep-$suffix"))
        val canvas = stripped.getString("canvas")
        assertTrue("M06 second environment canvas must be valid", canvas.startsWith("data:image/png;base64,"))
        record("M06 canvas cross-environment equal=${canvas == firstCanvas}")
    } finally { destroy() }
}

fun privacyRoute(request: RecordedRequest): MockResponse? {
    val path = request.path?.substringBefore('?') ?: return null
    return when {
        request.method == "POST" && path == "/privacy-report" -> MockResponse().setResponseCode(204)
        path == "/privacy.html" -> MockResponse().setHeader("Cache-Control", "no-store")
            .setHeader("Content-Type", "text/html; charset=utf-8")
            .setBody(privacyFixture())
        path == "/privacy-cookie.html" -> cookiePage()
        path == "/privacy-cookie-frame.html" -> cookieFramePage()
        path == "/cookie-top" -> cookieTopPage()
        else -> null
    }
}

private fun cookiePage() = MockResponse().setHeader("Cache-Control", "no-store")
    .setHeader("Content-Type", "text/html; charset=utf-8")
    .setBody("""<!doctype html><meta charset=utf-8><script>
        if(new URLSearchParams(location.search).get('mode')==='write') document.cookie='wisp_m06=partition-probe; SameSite=None; Secure; Path=/';
        const data={cookie:document.cookie,host:location.host};
        fetch('/privacy-report',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)})
          .then(r=>document.title=r.ok?'COOKIE_REPORT_OK':'COOKIE_REPORT_FAILED');
        </script>""")

private fun cookieTopPage() = MockResponse().setHeader("Cache-Control", "no-store")
    .setHeader("Content-Type", "text/html; charset=utf-8")
    .setBody("""<!doctype html><meta charset=utf-8><iframe id=f></iframe><pre id=o></pre><script>
        const q=new URLSearchParams(location.search), f=document.querySelector('#f');
        addEventListener('message',e=>{if(e.data==='COOKIE_FRAME_OK'){document.querySelector('#o').textContent=e.data;document.title=e.data}});
        f.src='http://'+q.get('third')+':'+location.port+'/privacy-cookie-frame.html?mode='+q.get('mode');
        </script>""")

private fun cookieFramePage() = MockResponse().setHeader("Cache-Control", "no-store")
    .setHeader("Content-Type", "text/html; charset=utf-8")
    .setBody("""<!doctype html><meta charset=utf-8><script>
        if(new URLSearchParams(location.search).get('mode')==='write') document.cookie='wisp_m06=partition-probe; SameSite=None; Secure; Path=/';
        const data={cookie:document.cookie,host:location.host};
        fetch('/privacy-report',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)})
          .then(r=>{parent.postMessage('COOKIE_FRAME_OK','*');document.title=r.ok?'COOKIE_REPORT_OK':'COOKIE_REPORT_FAILED'});
        </script>""")

private fun privacyFixture(): String =
    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
        .open("privacy.html").bufferedReader().use { it.readText() }
