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
    private lateinit var search: EditText
    private val defaults by lazy { getSharedPreferences("preferences", MODE_PRIVATE) }
    var resumed = false
        private set
    private var selectingForSearch = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen { keyboard ->
            val shortcuts = findViewById<View>(R.id.home_shortcuts)
            shortcuts.visibility = if (keyboard) View.GONE else View.VISIBLE
        }
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setBackgroundColor(getColor(R.color.bar))
        root.addView(layoutInflater.inflate(R.layout.start, root, false), LinearLayout.LayoutParams(-1,0,1f))
        root.addView(layoutInflater.inflate(R.layout.home_status, root, false))
        root.addView(layoutInflater.inflate(R.layout.home_actions, root, false))
        search = findViewById(R.id.home_query)
        fun submit() {
            val text = search.text.toString().trim()
            if (text.isEmpty()) {
                search.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(search, 0)
                return
            }
            val selected = Environments.selected
            if (selected == null) manage(true) else Environments.activate(selected, text)
        }
        search.setOnEditorActionListener { _, action, key ->
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_SEARCH ||
                key?.keyCode == KeyEvent.KEYCODE_ENTER) {
                if (key == null || key.action == KeyEvent.ACTION_DOWN) submit()
                true
            } else false
        }
        findViewById<View>(R.id.home_go).setOnClickListener { submit() }
        findViewById<View>(R.id.create).setOnClickListener { Environments.create(this, true) }
        findViewById<View>(R.id.region).setOnClickListener { manage(false) }
        findViewById<View>(R.id.defaults).setOnClickListener {
            val current = Option.entries.filter { defaults.getBoolean(it.name, false) }.toSet()
            settingsSheet(current) { selected ->
                val edit = defaults.edit()
                for (option in Option.entries) edit.putBoolean(option.name, option in selected)
                edit.apply()
                protect()
            }
        }
        Environments.home = this
        render()
    }

    private fun protect() {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (defaults.getBoolean(Option.SECURE.name, false)) window.addFlags(flag) else window.clearFlags(flag)
    }

    private fun manage(forSearch: Boolean) {
        selectingForSearch = forSearch
        startActivityForResult(Intent(this, EnvironmentActivity::class.java), 20)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 20) return
        val query = if (selectingForSearch) search.text.toString().trim().ifBlank { null } else null
        selectingForSearch = false
        if (resultCode != RESULT_OK) return
        val number = data?.getIntExtra("number", 0) ?: return
        Environments.entries.firstOrNull { it.number == number }?.let { Environments.activate(it, query) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        protect()
        render()
        Environments.present()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    fun render() {
        val current = Environments.selected
        for (id in listOf(R.id.create, R.id.region, R.id.defaults, R.id.home_go, R.id.home_query)) {
            val control = findViewById<View>(id)
            control.isEnabled = !Environments.busy
        }
        val notice = findViewById<TextView>(R.id.disclosure)
        val pending = findViewById<View>(R.id.pending)
        notice.text = Environments.busyText ?: current?.let { "环境 ${it.label}  ·  ${it.region.country}" }
            ?: "新建时 ipwho.is 会看到出口 IP"
        pending.visibility = if (!Environments.busy && remote == null && marker.exists()) View.VISIBLE else View.GONE
    }

    fun openBrowser(env: Environment, submitted: Boolean) {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        if (submitted) search.text.clear()
        search.clearFocus()
        startActivity(Intent(this, BrowserActivity::class.java).putExtras(env.options))
    }

    override fun onDestroy() {
        if (Environments.home === this) Environments.home = null
        super.onDestroy()
    }

    companion object {
        val remote get() = Environments.remote
    }
}
