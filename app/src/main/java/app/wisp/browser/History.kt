package app.wisp.browser

import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged

/** History belongs to this environment. The search query stays in this sheet. */
fun BrowserActivity.showHistory(visit: (String) -> Unit) {
    val entries = Browser.history.entries.toList().asReversed()
    if (entries.isEmpty()) {
        sheet("历史记录", "当前环境还没有访问记录。", "关闭") {}
        return
    }
    val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val query = EditText(this).apply {
        hint = "查找标题或网址"
        setSingleLine()
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    val list = ListView(this).apply { isNestedScrollingEnabled = true; isSaveEnabled = false }
    var shown = entries
    val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
            val item = getItem(position)
            val row = recycled ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
            val title = row.findViewById<TextView>(android.R.id.text1)
            val url = row.findViewById<TextView>(android.R.id.text2)
            for (line in listOf(title,url)) {
                line.setSingleLine()
                line.ellipsize = TextUtils.TruncateAt.END
            }
            title.text = item.value.ifBlank { android.net.Uri.parse(item.key).host }
            url.text = item.key
            title.setTextColor(getColor(R.color.ink))
            url.setTextColor(getColor(R.color.muted))
            return row
        }
    }
    list.adapter = adapter
    panel.addView(list, -1, minOf(dp(72) * entries.size, resources.displayMetrics.heightPixels / 3))
    val empty = TextView(this).apply { text = "没有匹配的记录"; visibility = View.GONE }
    panel.addView(empty)
    panel.addView(query, -1, dp(50))
    query.doAfterTextChanged {
        val term = it.toString().trim()
        shown = entries.filter { entry -> entry.key.contains(term, true) || entry.value.contains(term, true) }
        adapter.notifyDataSetChanged()
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }
    val dialog = sheet("历史记录", "销毁环境后自动清除", "清空记录", "关闭", panel, true) {
        if (it && !Browser.locked) {
            sheet("清空历史记录？", "同时清空前进和后退记录。", "确认清空", "取消", destructive = true) { clear ->
                if (clear && !Browser.locked) {
                    Browser.history.clear()
                    Browser.state = null
                    Browser.session.purgeHistory()
                    onCanGoBack(Browser.session, false)
                    onCanGoForward(Browser.session, false)
                    Browser.session.flushSessionState()
                }
            }
        }
    }
    list.setOnItemClickListener { _, _, index, _ ->
        dialog.dismiss()
        visit(shown[index].key)
    }
}
