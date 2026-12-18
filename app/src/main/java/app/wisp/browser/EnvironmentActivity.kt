package app.wisp.browser

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.*
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlin.math.abs

class EnvironmentActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var create: MaterialButton
    private var exposed: EnvironmentRow? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (getSharedPreferences("preferences", MODE_PRIVATE).getBoolean(Option.SECURE.name, false))
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val root = screen()
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), 0)
        }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        create = MaterialButton(this).apply {
            text = "新建环境"
            setIconResource(R.drawable.ic_add)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            setOnClickListener { Environments.create(this@EnvironmentActivity, false) }
        }
        root.addView(create, LinearLayout.LayoutParams(-1, dp(60)).apply { setMargins(dp(16), dp(8), dp(16), dp(16)) })
        Environments.manager = this
        render()
    }

    fun render() {
        exposed = null
        list.removeAllViews()
        val enabled = !Environments.busy
        create.isEnabled = enabled
        create.text = Environments.busyText ?: "新建环境"
        for (entry in Environments.entries) {
            val row = EnvironmentRow(this, entry, enabled) { current ->
                if (exposed !== current) exposed?.close()
                exposed = current
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }
    }

    fun select(entry: Environment) {
        setResult(RESULT_OK, Intent().putExtra("number", entry.number))
        finish()
    }

    fun properties(entry: Environment) {
        val profile = requireNotNull(entry.choice.profile)
        val theme = if (entry.choice.dark) "深色" else "浅色"
        val info = listOf(
            "出口  ${entry.region.country}  ${entry.region.ip}",
            "语言  ${oneClickLanguages.getValue(entry.region.country)}",
            "时区  ${entry.region.zone}",
            "显示  ${profile.width} × ${profile.height}  ·  ${profile.dpi} DPI",
            "网页  $theme  ·  字号 ${entry.choice.scale}×"
        )
        sheet("环境 ${entry.label}", info.joinToString("\n"), "关闭") {}
    }

    override fun onPause() {
        exposed?.close()
        super.onPause()
    }

    override fun onDestroy() {
        if (Environments.manager === this) Environments.manager = null
        super.onDestroy()
    }
}

/** Horizontal drag reveals the action. Drag distance never commits a deletion. */
private class EnvironmentRow(
    private val host: EnvironmentActivity,
    private val entry: Environment,
    private val interactive: Boolean,
    private val expose: (EnvironmentRow) -> Unit
) : FrameLayout(host) {
    private val distance = host.dp(84)
    private val threshold = ViewConfiguration.get(host).scaledTouchSlop
    private val card = MaterialCardView(host)
    private val trash = LinearLayout(host)
    private val fill = android.graphics.drawable.ClipDrawable(
        host.getDrawable(R.drawable.ic_delete_outline)!!.mutate().apply { setTint(host.getColor(R.color.danger)) },
        Gravity.BOTTOM, android.graphics.drawable.ClipDrawable.VERTICAL)
    private var startX = 0f
    private var startY = 0f
    private var offset = 0f
    private var dragging = false
    private var committed = false

    init {
        val selected = Environments.selected === entry
        trash.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = INVISIBLE
            contentDescription = "删除环境 ${entry.label}"
            val base = host.getDrawable(R.drawable.ic_delete_outline)!!.mutate()
            base.setTint(host.getColor(R.color.muted))
            addView(ImageView(host).apply {
                setImageDrawable(android.graphics.drawable.LayerDrawable(arrayOf(base, fill)))
            }, host.dp(28), host.dp(28))
            addView(label("删除", 13f, R.color.danger))
            setOnClickListener {
                if (committed || Environments.busy) return@setOnClickListener
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (fill.level == 0) {
                    fill.level = 5000
                    contentDescription = "确认删除环境 ${entry.label}"
                } else {
                    committed = true
                    fill.level = 10000
                    postDelayed({ if (isAttachedToWindow) Environments.delete(entry) }, 160)
                }
            }
        }
        addView(trash, LayoutParams(distance, -1, Gravity.RIGHT))
        card.apply {
            radius = host.dp(20).toFloat()
            cardElevation = 0f
            strokeWidth = if (selected) host.dp(1) else 0
            strokeColor = host.getColor(R.color.pine)
            setCardBackgroundColor(host.getColor(if (selected) R.color.mint else R.color.bar))
            setOnClickListener {
                if (translationX != 0f) close() else if (interactive && !Environments.busy) host.select(entry)
            }
            isEnabled = interactive
        }
        val body = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(host.dp(18),host.dp(4),host.dp(6),host.dp(16))
        }
        val top = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(label(entry.label, 22f, R.color.ink).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(ImageButton(host, null, 0, R.style.Tool).apply {
            setImageResource(R.drawable.ic_info)
            contentDescription = "查看环境 ${entry.label} 属性"
            isEnabled = interactive
            setOnClickListener { close(); host.properties(entry) }
        }, host.dp(48), host.dp(48))
        body.addView(top)
        val bottom = LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0,0,host.dp(12),0)
        }
        bottom.addView(label(entry.region.country, 15f, R.color.pine).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0,0,host.dp(12),0)
        })
        bottom.addView(label(entry.region.ip, 15f, R.color.ink), LinearLayout.LayoutParams(0,-2,1f))
        body.addView(bottom)
        card.addView(body)
        addView(card, LayoutParams(-1,-2))
    }

    private fun label(value: String, size: Float, color: Int) = TextView(host).apply {
        text = value
        textSize = size
        setTextColor(host.getColor(color))
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || committed) return committed
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                expose(this)
                card.animate().cancel()
                startX = event.x
                startY = event.y
                offset = card.translationX
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - startX
                if (abs(dx) > threshold && abs(dx) > abs(event.y - startY) && (dx < 0 || offset < 0)) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    trash.visibility = VISIBLE
                    dragging = true
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return committed
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> card.translationX =
                (offset + event.x - startX).coerceIn(-distance.toFloat(), 0f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                if (event.actionMasked == MotionEvent.ACTION_UP && card.translationX < -distance * .4f)
                    card.animate().translationX(-distance.toFloat()).setDuration(140).start()
                else close()
            }
        }
        return true
    }

    fun close() {
        if (committed) return
        card.animate().cancel()
        fill.level = 0
        trash.contentDescription = "删除环境 ${entry.label}"
        card.animate().translationX(0f).setDuration(140).withEndAction { trash.visibility = INVISIBLE }.start()
    }
}
