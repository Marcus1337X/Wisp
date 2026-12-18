package app.wisp.browser

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

val Context.marker get() = File(noBackupFilesDir, "pending")
fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
val teal = Color.rgb(16,85,78)
fun Activity.screen(): LinearLayout {
    val layout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setOnApplyWindowInsetsListener { v, i ->
            v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop,
                i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
    }
    setContentView(layout)
    return layout
}

class MainActivity : Activity() {
    private lateinit var create: Button
    private lateinit var status: Button
    private var query = true
    private var manual: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen()
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(Color.rgb(244,248,245))
        root.addView(ImageView(this).apply { setImageResource(R.drawable.wisp) }, dp(82), dp(82))
        root.addView(TextView(this).apply {
            text = "Wisp"
            textSize = 36f
            setTextColor(teal)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(42))
        })
        create = Button(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(teal); cornerRadius = dp(28).toFloat() }
            setOnClickListener { launch() }
        }
        root.addView(create, dp(250), dp(56))
        status = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            textSize = 14f
            setTextColor(teal)
            isAllCaps = false
            setOnClickListener { preferences() }
        }
        root.addView(status, -1, dp(84))
        owner = this
        render()
    }

    private fun preferences() {
        val options = listOf("自动选择语言") + languages.values
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val enabled = CheckBox(this).apply { text = "创建时向 ipwho.is 查询地区"; isChecked = query }
        val list = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(options.indexOf(manual).coerceAtLeast(0))
        }
        panel.addView(enabled)
        panel.addView(list)
        AlertDialog.Builder(this).setTitle("地区与语言").setView(panel)
            .setNegativeButton("取消", null).setPositiveButton("确定") { _, _ ->
                query = enabled.isChecked
                manual = options.getOrNull(list.selectedItemPosition)?.takeUnless { it == options.first() }
                render()
            }.show()
    }

    private fun render() {
        create.isEnabled = !busy
        status.isEnabled = !busy
        create.text = if (busy) "正在创建…" else "新建环境"
        val note = if (marker.exists()) "上次清理未完成，创建时重试\n" else ""
        status.text = note + (manual ?: "自动语言") +
            if (query) " · 地区设置 ›\n查询时 ipwho.is 会看到出口 IP" else " · 已关闭地区查询 ›"
    }

    private fun launch() {
        if (busy) return
        busy = true
        render()
        val data = Hooks.options()
        val endpoint = data.getString("endpoint") ?: "https://ipwho.is/?fields=success,country_code,timezone"
        val lookup = query && !data.getBoolean("offline")
        thread {
            val task = FutureTask { region(endpoint) }
            val result = if (lookup) {
                thread { task.run() }
                try { task.get(5, TimeUnit.SECONDS) }
                catch (_: TimeoutException) { task.cancel(true); null }
            } else null
            data.putString("country", result?.country)
            data.putString("zone", result?.zone)
            data.putStringArray("languages", locales(result, data.getString("language") ?: manual))
            runOnUiThread {
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                        if (remote != null) return
                        remote = Messenger(binder)
                        owner?.startActivity(Intent(owner, BrowserActivity::class.java).putExtras(data))
                    }
                    override fun onServiceDisconnected(name: ComponentName) {
                        applicationContext.unbindService(this)
                        remote = null
                        busy = false
                        owner?.render()
                    }
                }
                applicationContext.bindService(Intent(this, BrowserService::class.java), connection, BIND_AUTO_CREATE)
            }
        }
    }

    override fun onDestroy() {
        if (owner == this) owner = null
        super.onDestroy()
    }

    companion object {
        private var owner: MainActivity? = null
        private var busy = false
        var remote: Messenger? = null
            private set
    }
}

class BrowserService : Service() {
    override fun onBind(intent: Intent) = Messenger(Handler(mainLooper) {
        Hooks.receive(it)
        true
    }).binder
}
