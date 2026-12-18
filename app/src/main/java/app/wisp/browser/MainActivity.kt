package app.wisp.browser

import android.app.*
import android.content.*
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import android.os.*
import android.view.*
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

val Context.marker get() = File(noBackupFilesDir, "pending")
fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
fun Activity.screen(keyboard: (Boolean) -> Unit = {}): LinearLayout {
    WindowCompat.setDecorFitsSystemWindows(window, false)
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
        status.setOnClickListener { preferences() }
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

    private fun preferences() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val enabled = MaterialSwitch(this).apply {
            text = "创建时查询出口地区"
            isChecked = query
            minHeight = dp(52)
        }
        panel.addView(enabled, -1, -2)
        val chips = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        val options = listOf(null) + languages.values
        val labels = listOf("自动", "英语（美）", "英语（英）", "日语", "德语", "法语")
        options.forEachIndexed { index, tag ->
            val choice = Chip(this).apply {
                id = View.generateViewId()
                text = labels[index]
                isCheckable = true
                this.tag = tag
            }
            chips.addView(choice)
            if (tag == manual) chips.check(choice.id)
        }
        panel.addView(chips)
        sheet("地区与语言", "查询时 ipwho.is 会看到出口 IP。关闭查询后，网页使用手机时区。语言可单独选择。",
            "确定", "取消", panel) { accepted ->
            if (accepted) {
                query = enabled.isChecked
                manual = chips.findViewById<Chip>(chips.checkedChipId).tag as String?
                defaults.edit().putBoolean("query", query).putString("manual", manual).apply()
                render()
            }
        }
    }

    private fun render() {
        create.isEnabled = !busy
        status.isEnabled = !busy
        findViewById<View>(R.id.defaults).isEnabled = !busy
        create.text = if (busy) "正在创建…" else "新建环境"
        val language = manual ?: if (query) "自动语言" else "系统语言"
        status.text = (if (query) "自动匹配地区" else "已关闭地区查询") + "  ·  $language"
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
