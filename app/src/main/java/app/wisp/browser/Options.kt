package app.wisp.browser

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSessionSettings

enum class Option(val group: String, val label: String) {
    HTTPS("隐私", "仅 HTTPS 模式"),
    BLOCK_COOKIES("隐私", "阻止第三方 Cookie"),
    SECURE("隐私", "禁止截屏和任务预览"),
    DESKTOP("网页", "桌面版网站"),
    ZOOM("网页", "允许强制缩放"),
    NO_JS("网页", "禁用 JavaScript"),
    PAUSE("网页", "切到后台时暂停媒体"),
    LOCATION("权限", "拒绝定位请求"),
    CAMERA("权限", "拒绝相机请求"),
    MIC("权限", "拒绝麦克风请求")
}

fun Set<Option>.cookies() = if (Option.BLOCK_COOKIES in this)
    ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY else COOKIES

fun Set<Option>.https() = if (Option.HTTPS in this)
    GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE else GeckoRuntimeSettings.ALLOW_ALL

fun GeckoSessionSettings.applyOptions(options: Set<Option>) {
    val desktop = Option.DESKTOP in options
    userAgentMode = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
    viewportMode = if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
    allowJavascript = Option.NO_JS !in options
    suspendMediaWhenInactive = Option.PAUSE in options
}

fun Activity.settingsSheet(initial: Set<Option>, temporary: Boolean, save: (Set<Option>) -> Unit) {
    val selection = initial.toMutableSet()
    val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val tabs = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
    val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    panel.addView(tabs)
    panel.addView(rows)
    for (group in Option.entries.map { it.group }.distinct()) {
        tabs.addView(Chip(this).apply {
            id = View.generateViewId()
            text = group
            isCheckable = true
            isCheckedIconVisible = false
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    rows.removeAllViews()
                    for (option in Option.entries.filter { it.group == group }) {
                        rows.addView(MaterialSwitch(this@settingsSheet).apply {
                            text = option.label
                            minHeight = dp(50)
                            isChecked = option in selection
                            setOnCheckedChangeListener { _, active ->
                                if (active) selection.add(option) else selection.remove(option)
                            }
                        }, -1, -2)
                    }
                }
            }
        })
    }
    tabs.check(tabs.getChildAt(if (temporary) 1 else 0).id)
    sheet(if (temporary) "当前环境设置" else "浏览设置",
        if (temporary) "仅当前环境有效" else "新建环境的默认设置",
        "应用", "取消", panel) { if (it && initial != selection) save(selection) }
}
