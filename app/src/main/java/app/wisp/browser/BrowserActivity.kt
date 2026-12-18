package app.wisp.browser

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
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
    private lateinit var previous: Button
    private lateinit var next: Button
    private val permissions = Permissions(this)
    private var bound = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = screen()
        address = EditText(this).apply {
            hint = "输入网址"
            contentDescription = "地址栏"
            setSingleLine()
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setSelectAllOnFocus(true)
            setPadding(dp(16),0,dp(16),0)
            setOnEditorActionListener { _, action, key ->
                if (action == EditorInfo.IME_ACTION_GO || key?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (key == null || key.action == KeyEvent.ACTION_DOWN) visit(text.toString().trim())
                    true
                } else false
            }
        }
        root.addView(address, -1, dp(54))
        notice = Button(this).apply { visibility = View.GONE }
        root.addView(notice, -1, -2)
        view = GeckoView(this).apply { isSaveEnabled = false }
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        toolbar = LinearLayout(this)
        root.addView(toolbar, -1, dp(58))
        fun tool(label: String, action: () -> Unit): Button {
            val button = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label
                setTextColor(if (label == "销毁") Color.rgb(165,54,45) else teal)
                setPadding(0,0,0,0)
                setOnClickListener { if (!Browser.locked) action() }
            }
            toolbar.addView(button, LinearLayout.LayoutParams(0,-1,1f))
            return button
        }
        previous = tool("后退") { Browser.session.goBack() }
        next = tool("前进") { Browser.session.goForward() }
        tool("刷新") { Browser.session.reload() }
        tool("信息") { details() }
        tool("销毁") { confirm() }
        Browser.attach(this)
        if (Browser.choice.profile == null) Toast.makeText(this,"显示配置损坏，使用系统显示设置",Toast.LENGTH_LONG).show()
        onBackInvoked()
    }

    private fun onBackInvoked() {
        if (android.os.Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { back() }
    }
    @Deprecated("API 28–32")
    override fun onBackPressed() = back()
    private fun back() {
        if (!Browser.locked) {
            if (Browser.back) Browser.session.goBack() else confirm()
        }
    }

    private fun confirm() {
        AlertDialog.Builder(this).setTitle("销毁当前环境？").setMessage("网页将关闭，网站数据将被清理。")
            .setNegativeButton("取消", null).setPositiveButton("确认销毁") { _, _ -> Browser.destroy() }.show()
    }

    fun regionText(): String {
        val zone = intent.getStringExtra("zone")
        val system = ZoneId.systemDefault().id
        val country = intent.getStringExtra("country") ?: "地区查询回退"
        val sync = when {
            zone == null -> "系统时区"
            ZoneId.of(zone).normalized() == ZoneId.systemDefault().normalized() -> "时区一致"
            else -> "时区未同步"
        }
        return "$country · ${intent.getStringArrayExtra("languages")!!.joinToString()}\n$sync · $system" +
            if (zone != null) "\n出口时区 $zone" else ""
    }

    private fun details() {
        val c = Browser.choice
        val mode = if (c.dark) "深色" else "浅色"
        val text = regionText() + "\n\n${c.profile?.id ?: "系统显示"} · $mode · ${c.scale}×\n\n无痕浏览 · 严格跟踪保护\n网站仍可通过账号、网络和设备关联访问。"
        AlertDialog.Builder(this).setTitle("环境信息").setMessage(text)
            .setPositiveButton("关闭", null).setNeutralButton("日期与时间") { _, _ ->
                startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
            }.show()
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
            session.navigationDelegate = this
            session.contentDelegate = this
            session.permissionDelegate = permissions
            view.setSession(session)
            bound = true
            address.setText(Browser.url)
            previous.isEnabled = Browser.back
            next.isEnabled = Browser.forward
        }
    }

    private fun web(url: String): Boolean {
        val uri = android.net.Uri.parse(url)
        return uri.scheme in listOf("http","https") && !uri.host.isNullOrBlank() && uri.userInfo == null &&
            url.none { it.isWhitespace() || it == '\\' }
    }

    private fun visit(input: String) {
        if (Browser.locked) return
        val url = if ("://" in input) input else "https://$input"
        val valid = try {
            val uri = URI(url)
            web(url) && uri.port <= 65535 && (uri.host != null || ':' !in uri.rawAuthority)
        } catch (_: URISyntaxException) { false }
        if (!valid) {
            address.error = "请输入有效的 HTTP 或 HTTPS 网址"
            return
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken,0)
        view.requestFocus()
        notice.visibility = View.GONE
        Browser.session.loadUri(url)
    }

    override fun onLoadRequest(s: GeckoSession, request: NavigationDelegate.LoadRequest) =
        GeckoResult.fromValue(if (!Browser.locked && web(request.uri)) AllowOrDeny.ALLOW else AllowOrDeny.DENY)

    override fun onLocationChange(s: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, gesture: Boolean) {
        if (url != null && web(url)) {
            Browser.url = url
            address.setText(url)
        }
    }
    override fun onTitleChange(s: GeckoSession, title: String?) { Browser.title = title.orEmpty() }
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
