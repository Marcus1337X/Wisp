package app.wisp.browser

import android.app.*
import android.content.*
import android.os.*
import android.view.*
import android.widget.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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

private const val OPEN_INPUT = 1

class MainActivity : Activity() {
    private lateinit var search: EditText
    private lateinit var create: Button
    private lateinit var status: Button
    private val defaults by lazy { getSharedPreferences("preferences", MODE_PRIVATE) }
    private fun options() = Option.entries.filter { defaults.getBoolean(it.name, false) }.toSet()
    private var query = true
    private var manual: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen { keyboard ->
            findViewById<View>(R.id.home_shortcuts).visibility = if (keyboard) View.GONE else View.VISIBLE
        }
        root.gravity = Gravity.CENTER_HORIZONTAL
        val width = minOf(resources.displayMetrics.widthPixels, dp(480))
        root.addView(layoutInflater.inflate(R.layout.start, root, false), LinearLayout.LayoutParams(-1,0,1f))
        root.addView(layoutInflater.inflate(R.layout.home_actions, root, false), width, -2)
        search = findViewById(R.id.home_query)
        fun submit() {
            val text = search.text.toString().trim()
            if (text.isNotEmpty()) launch(text) else {
                search.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(search, 0)
            }
        }
        search.setOnEditorActionListener { _, action, key ->
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_SEARCH ||
                key?.keyCode == KeyEvent.KEYCODE_ENTER) {
                if (key == null || key.action == KeyEvent.ACTION_DOWN) submit()
                true
            } else false
        }
        findViewById<View>(R.id.home_go).setOnClickListener { submit() }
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
        search.isEnabled = !busy
        findViewById<View>(R.id.home_go).isEnabled = !busy
        findViewById<TextView>(R.id.disclosure).apply {
            visibility = if (query || busy) View.VISIBLE else View.GONE
            text = if (busy) "正在创建…" else "地区查询会向 ipwho.is 显示出口 IP"
        }
        findViewById<TextView>(R.id.pending).visibility =
            if (!busy && marker.exists()) View.VISIBLE else View.GONE
    }

    private fun launch(input: String? = null) {
        if (busy) return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        search.text.clear()
        search.clearFocus()
        busy = true
        render()
        val data = Hooks.options()
        data.putString("input", input)
        for (option in options()) data.putBoolean(option.name, true)
        val endpoint = data.getString("endpoint") ?: REGION_ENDPOINT
        val oneClick = defaults.getBoolean("oneClick", false)
        val lookup = query && !data.getBoolean("offline")
        thread {
            val result = if (lookup) lookupRegion(endpoint) else null
            if (oneClick && (result == null || result.country !in oneClickLanguages)) {
                val message = if (result == null) "未能确认出口地区，请检查网络后重试。" else UNSUPPORTED_REGION
                runOnUiThread {
                    busy = false
                    owner?.apply {
                        render()
                        sheet("无法匹配出口语言", message, "环境管理", "取消") {
                            if (it) status.performClick()
                        }
                    }
                }
                return@thread
            }
            data.putString("country", result?.country)
            data.putString("zone", result?.zone)
            data.putStringArray("languages", locales(result, data.getString("language") ?: manual))
            runOnUiThread {
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                        if (remote != null) return
                        remote = Messenger(binder)
                        // Pass the query once through Binder, never in an Activity intent.
                        val text = data.getString("input")
                        data.remove("input")
                        if (text != null) remote!!.send(Message.obtain().apply {
                            what = OPEN_INPUT
                            this.data = Bundle().apply { putString("text", text) }
                        })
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
        if (it.what == OPEN_INPUT) {
            Browser.pendingInput = it.data.getString("text")
            Browser.activity?.openPending()
        } else Hooks.receive(it)
        true
    }).binder
}
