package app.wisp.browser

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale
import kotlin.concurrent.thread

const val MANAGE_ENVIRONMENT = 20
const val EDIT_CURRENT = Activity.RESULT_FIRST_USER

class EnvironmentActivity : Activity() {
    private val active get() = intent.hasExtra("current")
    private val defaults by lazy { getSharedPreferences("preferences", MODE_PRIVATE) }
    private lateinit var summary: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (active && MainActivity.remote == null) return finish()
        if (intent.getBooleanExtra("secure", false)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val root = screen()
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(20))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(getColor(color))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        body.addView(label("环境管理", 30f, R.color.ink))
        val card = MaterialCardView(this).apply {
            radius = dp(26).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(getColor(R.color.mint))
        }
        body.addView(card, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(24) })
        val status = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22),dp(22),dp(22),dp(22))
        }
        card.addView(status)
        status.addView(label(when {
            active -> "无痕环境使用中"
            marker.exists() -> "上次清理未完成"
            else -> "尚未创建环境"
        }, 20f, R.color.on_mint).apply {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_verified_user,0,0,0)
            compoundDrawableTintList = textColors
            compoundDrawablePadding = dp(10)
        })
        summary = label("", 15f, R.color.on_mint)
        summary.setPadding(0,dp(16),0,0)
        status.addView(summary)
        updateSummary()
        body.addView(label("隐私与数据", 18f, R.color.ink).apply { setPadding(0,dp(28),0,dp(10)) })
        body.addView(label("严格跟踪保护始终开启。历史记录只在当前环境内可见。销毁后会关闭页面并清理网站数据。", 15f, R.color.muted))
        val hint = if (active) "更换网络后，重新创建环境即可更新网页时区。"
            else "一键配置会启用自动语言和时区。ipwho.is 会看到出口 IP，应用不保存 IP。新建时会重新查询，以当时的网络为准。"
        body.addView(label(hint, 15f, R.color.muted).apply {
            setPadding(0, dp(12), 0, 0)
        })
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22),0,dp(22),dp(20))
        }
        root.addView(actions, -1, -2)
        fun action(title: String, primary: Boolean = false, click: (() -> Unit)? = null): MaterialButton {
            val button = if (primary) MaterialButton(this) else
                MaterialButton(this, null, com.google.android.material.R.attr.materialButtonTonalStyle)
            button.text = title
            if (click != null) button.setOnClickListener { click() }
            actions.addView(button, -1, dp(56))
            return button
        }
        if (active) {
            action("日期与时间设置") { startActivity(Intent(Settings.ACTION_DATE_SETTINGS)) }
            action("当前环境设置") { setResult(EDIT_CURRENT); finish() }
            action("销毁当前环境") { setResult(RESULT_OK); finish() }
            action("返回浏览", true) { finish() }
        } else {
            val manual = action("地区与语言") { preferences() }
            val auto = action("按出口 IP 一键配置")
            val create = action("新建环境", true) { setResult(RESULT_OK); finish() }
            auto.setOnClickListener {
                val controls = listOf(manual, auto, create)
                controls.forEach { it.isEnabled = false }
                auto.text = "正在识别出口地区…"
                scroll.scrollTo(0, 0)
                updateSummary()
                thread {
                    val result = lookupRegion()
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        controls.forEach { it.isEnabled = true }
                        auto.text = "按出口 IP 一键配置"
                        if (result == null) {
                            summary.append("\n\n查询失败，已保留原设置。请检查网络后重试。")
                        } else if (result.country !in oneClickLanguages) {
                            summary.text = UNSUPPORTED_REGION
                        } else {
                            defaults.edit().putBoolean("query", true).putBoolean("oneClick", true)
                                .remove("manual").apply()
                            val country = Locale("", result.country).getDisplayCountry(Locale.SIMPLIFIED_CHINESE)
                            val language = oneClickLanguages.getValue(result.country)
                            val recovery = if (marker.exists()) "新建时将先重试清理。\n" else ""
                            summary.text = "${recovery}已启用自动配置 · $country (${result.country})\n网页语言 · $language\n网页时区 · ${result.zone}\n显示、主题和字号 · 每次随机"
                        }
                    }
                }
            }
            action("返回首页") { finish() }
        }
    }

    private fun updateSummary() {
        val query = defaults.getBoolean("query", true)
        val language = if (defaults.getBoolean("oneClick", false)) "按出口 IP 一键配置"
            else defaults.getString("manual", null) ?: if (query) "自动匹配" else "跟随系统"
        val zone = if (query) "跟随出口地区" else "跟随手机"
        val recovery = if (marker.exists()) "新建时将先重试清理。\n" else ""
        summary.text = intent.getStringExtra("current") ?:
            "${recovery}网页语言 · $language\n网页时区 · $zone\n显示、主题和字号 · 每次随机"
    }

    private fun preferences() {
        val query = defaults.getBoolean("query", true)
        val manual = defaults.getString("manual", null)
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
        sheet("地区与语言", "查询时 ipwho.is 会看到出口 IP。保存后退出一键配置。关闭查询后，网页使用手机时区。",
            "确定", "取消", panel) { accepted ->
            if (accepted) {
                val selected = chips.findViewById<Chip>(chips.checkedChipId).tag as String?
                defaults.edit().putBoolean("query", enabled.isChecked).putString("manual", selected)
                    .remove("oneClick").apply()
                updateSummary()
            }
        }
    }

}
