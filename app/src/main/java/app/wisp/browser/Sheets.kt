package app.wisp.browser

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton

/** Bottom-aligned decisions share the same order, including when the sheet is dismissed. */
fun Activity.sheet(
    heading: String, message: String, accept: String,
    cancel: String? = null, content: View? = null, destructive: Boolean = false,
    decide: (Boolean) -> Unit
): BottomSheetDialog {
    val dialog = BottomSheetDialog(this)
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(24), dp(24), dp(20))
    }
    body.addView(TextView(this).apply {
        text = heading
        textSize = 23f
        setTextColor(getColor(R.color.ink))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    })
    body.addView(TextView(this).apply {
        text = message
        textSize = 15f
        setTextColor(getColor(R.color.muted))
        setLineSpacing(dp(4).toFloat(), 1f)
        setPadding(0, dp(12), 0, dp(12))
    })
    if (content != null) body.addView(content, -1, -2)
    val actions = LinearLayout(this).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, 0)
    }
    var agreed = false
    if (cancel != null) actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = cancel
        setTextColor(getColor(R.color.pine))
        setOnClickListener { dialog.dismiss() }
    }, LinearLayout.LayoutParams(0, dp(52), 1f))
    actions.addView(MaterialButton(this).apply {
        text = accept
        if (destructive) {
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.danger))
            setTextColor(getColor(R.color.mist))
        }
        setOnClickListener { agreed = true; dialog.dismiss() }
    }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { if (cancel != null) marginStart = dp(12) })
    body.addView(actions, -1, -2)
    dialog.setContentView(NestedScrollView(this).apply { addView(body) })
    dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    dialog.behavior.skipCollapsed = true
    dialog.setOnDismissListener { decide(agreed) }
    dialog.show()
    return dialog
}
