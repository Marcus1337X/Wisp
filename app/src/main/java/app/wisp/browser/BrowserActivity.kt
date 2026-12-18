package app.wisp.browser

import android.app.*
import android.content.Intent
import android.content.ClipboardManager
import android.os.Bundle
import androidx.core.widget.doAfterTextChanged
import android.view.*
import android.view.inputmethod.*
import android.widget.*
import org.mozilla.geckoview.*
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import java.net.URI
import java.net.URISyntaxException
import java.time.ZoneId

class BrowserActivity : Activity(), NavigationDelegate, GeckoSession.ContentDelegate {
    lateinit var view: GeckoView
    private lateinit var address: EditText
    private lateinit var toolbar: LinearLayout
    private lateinit var notice: Button
    private lateinit var previous: ImageButton
    private lateinit var next: ImageButton
    private lateinit var landing: View
    private lateinit var controls: View
    private lateinit var progress: ProgressBar
    private val permissions = Permissions(this)
    private var bound = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen { visible ->
            controls.visibility = if (visible) View.GONE else View.VISIBLE
        }
        root.setBackgroundColor(getColor(R.color.bar))
        val content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        view = GeckoView(this).apply { isSaveEnabled = false }
        content.addView(view, -1, -1)
        landing = layoutInflater.inflate(R.layout.start, content, false)
        landing.isFocusableInTouchMode = true
        content.addView(landing)
        landing.requestFocus()
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
        }
        root.addView(progress, -1, dp(3))
        notice = Button(this).apply { visibility = View.GONE }
        root.addView(notice, -1, -2)
        toolbar = layoutInflater.inflate(R.layout.browser_bar, root, false) as LinearLayout
        root.addView(toolbar)
        controls = findViewById(R.id.controls)
        address = findViewById(R.id.address)
        val settings = findViewById<ImageButton>(R.id.settings)
        settings.setOnClickListener { settingsSheet(Browser.preferences, true, Browser::configure) }
        findViewById<View>(R.id.history).setOnClickListener { showHistory(::visit) }
        address.setOnEditorActionListener { _, action, key ->
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_SEARCH || key?.keyCode == KeyEvent.KEYCODE_ENTER) {
                if (key == null || key.action == KeyEvent.ACTION_DOWN) submitAddress()
                true
            } else false
        }
        val edit = findViewById<ImageButton>(R.id.edit_action)
        val go = findViewById<ImageButton>(R.id.go)
        fun updateEditor() {
            findViewById<View>(R.id.refresh).visibility = if (address.hasFocus()) View.GONE else View.VISIBLE
            val clear = address.hasFocus() && address.text.isNotEmpty()
            edit.contentDescription = if (clear) "清空输入" else "粘贴"
            edit.setImageResource(if (clear) R.drawable.ic_close else R.drawable.ic_content_paste)
            go.visibility = if (address.hasFocus()) View.VISIBLE else View.GONE
        }
        address.setOnFocusChangeListener { _, _ -> updateEditor() }
        address.doAfterTextChanged { updateEditor() }
        edit.setOnClickListener {
            if (address.hasFocus() && address.text.isNotEmpty()) {
                address.text.clear()
            } else {
                val clip = getSystemService(ClipboardManager::class.java).primaryClip
                val text = clip?.getItemAt(0)?.text
                if (!text.isNullOrBlank()) {
                    address.requestFocus()
                    address.setText(text.toString().trim())
                    address.setSelection(address.length())
                } else Toast.makeText(this,"剪贴板中没有文字",Toast.LENGTH_SHORT).show()
            }
        }
        go.setOnClickListener { submitAddress() }
        previous = findViewById(R.id.previous)
        next = findViewById(R.id.next)
        previous.setOnClickListener { Browser.session.goBack() }
        next.setOnClickListener { Browser.session.goForward() }
        findViewById<View>(R.id.refresh).setOnClickListener {
            if (Browser.url.isBlank()) {
                address.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(address, 0)
            } else Browser.session.reload()
        }
        findViewById<View>(R.id.details).setOnClickListener { details() }
        Browser.attach(this)
        updateScreenProtection()
        if (Browser.choice.profile == null) Toast.makeText(this,"显示配置损坏，使用系统显示设置",Toast.LENGTH_LONG).show()
        onBackInvoked()
    }

    fun updateScreenProtection() {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (Option.SECURE in Browser.preferences) window.addFlags(flag) else window.clearFlags(flag)
    }

    private fun onBackInvoked() {
        if (android.os.Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { back() }
    }
    @Deprecated("API 28–32")
    override fun onBackPressed() = back()
    private fun back() {
        if (!Browser.locked) {
            if (address.hasFocus()) {
                address.setText(Browser.url)
                if (landing.visibility == View.VISIBLE) landing.requestFocus() else view.requestFocus()
            } else if (Browser.back) Browser.session.goBack() else confirm()
        }
    }

    private fun confirm() {
        sheet("销毁当前环境？", "历史记录和网站数据将被清除。",
            "确认销毁", "取消", destructive = true) { if (it) Browser.destroy() }
    }

    fun regionText(): String {
        val zone = intent.getStringExtra("zone")
        val system = ZoneId.systemDefault().id
        val country = intent.getStringExtra("country") ?: "地区查询回退"
        val language = intent.getStringArrayExtra("languages")!!.joinToString()
        val source = if (zone == null) "系统" else "出口"
        return "$country · $language\n网页时区（跟随$source）\n${zone ?: system}\n手机时区 · $system"
    }

    private fun details() {
        val c = Browser.choice
        val mode = if (c.dark) "深色" else "浅色"
        val display = c.profile?.let { "${it.width} × ${it.height} · ${it.dpi} DPI" } ?: "系统显示"
        val text = regionText() + "\n\n$display\n网页主题 · $mode  /  字号 ${c.scale}×\n当前历史 · ${Browser.history.size} 条"
        startActivityForResult(Intent(this, EnvironmentActivity::class.java)
            .putExtra("current", text).putExtra("secure", Option.SECURE in Browser.preferences), MANAGE_ENVIRONMENT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == MANAGE_ENVIRONMENT && !Browser.locked) when (resultCode) {
            RESULT_OK -> confirm()
            EDIT_CURRENT -> settingsSheet(Browser.preferences, true, Browser::configure)
        }
    }

    fun render() {
        val active = !Browser.locked
        address.isEnabled = active
        toolbar.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) {
            notice.visibility = View.VISIBLE
            notice.text = if (Browser.error) "清理失败，点击重试" else "正在清理…"
            notice.isEnabled = Browser.error
            notice.contentDescription = if (Browser.error) "清理失败，点击重试" else null
            notice.setOnClickListener { if (Browser.error) Browser.clear() }
        } else if (!bound) {
            notice.visibility = View.GONE
            val session = Browser.session
            session.progressDelegate = object : GeckoSession.ProgressDelegate {
                override fun onProgressChange(session: GeckoSession, value: Int) {
                    progress.progress = value
                    progress.visibility = if (value in 1..99) View.VISIBLE else View.GONE
                }
                override fun onPageStop(session: GeckoSession, success: Boolean) {
                    progress.visibility = View.GONE
                }
            }
            session.navigationDelegate = this
            session.contentDelegate = this
            session.permissionDelegate = permissions
            view.setSession(session)
            bound = true
            address.setText(Browser.url)
            if (Browser.url.isNotEmpty()) landing.visibility = View.GONE
            onCanGoBack(session, Browser.back)
            onCanGoForward(session, Browser.forward)
            openPending()
        }
    }

    private fun web(url: String): Boolean {
        val uri = android.net.Uri.parse(url)
        return uri.scheme in listOf("http","https") && !uri.host.isNullOrBlank() && uri.userInfo == null &&
            url.none { it.isWhitespace() || it == '\\' }
    }

    fun openPending() {
        if (!bound || Browser.locked) return
        val input = Browser.pendingInput ?: return
        Browser.pendingInput = null
        address.setText(input)
        submitAddress()
    }

    private fun submitAddress() {
        val text = address.text.toString().trim()
        if (text.isNotEmpty()) visit(addressTarget(text))
    }

    private fun visit(url: String) {
        if (Browser.locked) return
        val valid = try {
            val uri = URI(url)
            web(url) && uri.port <= 65535 && (uri.host != null || ':' !in uri.rawAuthority)
        } catch (_: URISyntaxException) { false }
        if (!valid) {
            address.error = "请输入有效的 HTTP 或 HTTPS 网址"
            return
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken,0)
        landing.visibility = View.GONE
        view.requestFocus()
        notice.visibility = View.GONE
        Browser.session.loadUri(url)
    }

    override fun onLoadRequest(s: GeckoSession, request: NavigationDelegate.LoadRequest) =
        GeckoResult.fromValue(if (!Browser.locked && web(request.uri)) AllowOrDeny.ALLOW else AllowOrDeny.DENY)

    override fun onLocationChange(s: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, gesture: Boolean) {
        if (url != null && web(url)) {
            landing.visibility = View.GONE
            if (!Browser.locked) {
                val title = Browser.history.remove(url)
                Browser.history[url] = title.orEmpty()
            }
            Browser.url = url
            address.setText(url)
        }
    }
    override fun onTitleChange(s: GeckoSession, title: String?) {
        Browser.title = title.orEmpty()
        if (Browser.url in Browser.history && !title.isNullOrBlank()) Browser.history[Browser.url] = title
    }
    override fun onCanGoBack(s: GeckoSession, value: Boolean) { Browser.back = value; previous.isEnabled = value; previous.alpha = if (value) 1f else .35f }
    override fun onCanGoForward(s: GeckoSession, value: Boolean) { Browser.forward = value; next.isEnabled = value; next.alpha = if (value) 1f else .35f }
    override fun onLoadError(s: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
        if (!Browser.locked && uri != null) {
            notice.text = "加载失败，点击重试"
            notice.visibility = View.VISIBLE
            notice.isEnabled = true
            notice.setOnClickListener { visit(uri) }
        }
        return null
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,names,results)
        permissions.result(results)
    }

    override fun onDestroy() {
        if (Browser.activity === this) {
            if (Browser.open) view.releaseSession()
            Browser.activity = null
        }
        super.onDestroy()
    }
}
