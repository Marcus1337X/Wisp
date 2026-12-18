package app.wisp.browser

import android.app.*
import android.content.*
import android.os.*
import android.view.*
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import kotlin.concurrent.thread

val Context.marker get() = File(noBackupFilesDir, "pending")
fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
fun Activity.screen(keyboard: (Boolean) -> Unit = {}): LinearLayout {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val light = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) !=
        android.content.res.Configuration.UI_MODE_NIGHT_YES
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = light
        isAppearanceLightNavigationBars = light
    }
    val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    ViewCompat.setOnApplyWindowInsetsListener(layout) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
        v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        keyboard(insets.isVisible(WindowInsetsCompat.Type.ime()))
        insets
    }
    setContentView(layout)
    return layout
}

class MainActivity : Activity() {
    private lateinit var create: Button
    private lateinit var status: Button
    private val defaults by lazy { getSharedPreferences("preferences", MODE_PRIVATE) }
    private fun options() = Option.entries.filter { defaults.getBoolean(it.name, false) }.toSet()
    private var query = true
    private var manual: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen()
        root.gravity = Gravity.CENTER_HORIZONTAL
        val width = minOf(resources.displayMetrics.widthPixels, dp(480))
        root.addView(layoutInflater.inflate(R.layout.start, root, false), LinearLayout.LayoutParams(-1,0,1f))
        root.addView(layoutInflater.inflate(R.layout.home_actions, root, false), width, -2)
        create = findViewById(R.id.create)
        create.setOnClickListener { launch() }
        status = findViewById(R.id.region)
        status.setOnClickListener {
            startActivityForResult(Intent(this, EnvironmentActivity::class.java), MANAGE_ENVIRONMENT)
        }
        query = defaults.getBoolean("query", true)
        manual = defaults.getString("manual", null)
        findViewById<View>(R.id.defaults).setOnClickListener {
            settingsSheet(options(), false) { selected ->
                val edit = defaults.edit()
                for (option in Option.entries) edit.putBoolean(option.name, option in selected)
                edit.apply()
            }
        }
        owner = this
        render()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == MANAGE_ENVIRONMENT) {
            query = defaults.getBoolean("query", true)
            manual = defaults.getString("manual", null)
            render()
            if (resultCode == RESULT_OK) launch()
        }
    }

    private fun render() {
        create.isEnabled = !busy
        status.isEnabled = !busy
        findViewById<View>(R.id.defaults).isEnabled = !busy
        create.text = if (busy) "正在创建…" else "新建环境"
        status.text = "环境管理"
        findViewById<TextView>(R.id.disclosure).text =
            if (query) "查询地区时，ipwho.is 会看到出口 IP" else "网页将使用手机时区"
        findViewById<TextView>(R.id.pending).visibility =
            if (!busy && marker.exists()) View.VISIBLE else View.GONE
    }

    private fun launch() {
        if (busy) return
        busy = true
        render()
        val data = Hooks.options()
        for (option in options()) data.putBoolean(option.name, true)
        val endpoint = data.getString("endpoint") ?: REGION_ENDPOINT
        val oneClick = defaults.getBoolean("oneClick", false)
        val lookup = query && !data.getBoolean("offline")
        thread {
            val result = if (lookup) lookupRegion(endpoint) else null
            val language = if (oneClick && result != null) oneClickLanguages[result.country] else manual
            if (oneClick && result != null && language == null) {
                runOnUiThread {
                    busy = false
                    owner?.apply {
                        render()
                        sheet("出口地区已变更", UNSUPPORTED_REGION, "环境管理", "取消") {
                            if (it) status.performClick()
                        }
                    }
                }
                return@thread
            }
            data.putString("country", result?.country)
            data.putString("zone", result?.zone)
            data.putStringArray("languages", locales(result, data.getString("language") ?: language))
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
