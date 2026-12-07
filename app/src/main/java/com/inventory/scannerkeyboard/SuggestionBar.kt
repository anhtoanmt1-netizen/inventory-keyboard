package com.inventory.scannerkeyboard

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Thanh gợi ý 3 ô phía trên bảng Gõ phím. Chiều cao cố định (không nhảy khi nội dung đổi); ô trống vẫn giữ chỗ.
 * Thứ tự ô do [SuggestionEngine.arrange] quyết định: giữa là gợi ý khả năng cao nhất.
 */
class SuggestionBar(ctx: Context, private val onPick: (Int) -> Unit) {
    val view = LinearLayout(ctx)
    private val slots = ArrayList<TextView>()
    private val dividers = ArrayList<View>()
    private var shown: List<String> = listOf("", "", "")
    private val density = ctx.resources.displayMetrics.density

    private fun dp(v: Int) = (v * density).toInt()

    init {
        view.orientation = LinearLayout.HORIZONTAL
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPadding(dp(2), 0, dp(2), 0)
        for (i in 0 until 3) {
            if (i > 0) {
                val d = View(ctx)
                view.addView(d, LinearLayout.LayoutParams(dp(1), dp(22)))
                dividers.add(d)
            }
            val tv = TextView(ctx)
            tv.gravity = Gravity.CENTER
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.textSize = 16f
            tv.setPadding(dp(6), 0, dp(6), 0)
            tv.isClickable = false
            tv.setOnClickListener { onPick(i) }
            view.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            slots.add(tv)
        }
    }

    /** Chỉ cập nhật khi nội dung thật sự đổi (tránh vẽ lại không cần thiết). */
    fun show(texts: List<String>) {
        val t = listOf(texts.getOrElse(0) { "" }, texts.getOrElse(1) { "" }, texts.getOrElse(2) { "" })
        if (t == shown) return
        shown = t
        for (i in 0 until 3) {
            slots[i].text = t[i]
            slots[i].isClickable = t[i].isNotEmpty()
        }
    }

    fun style(st: PanelStyle) {
        for (tv in slots) {
            ThemeRender.styleText(tv, st)
            tv.textSize = 16f * st.fontScale / 100f
        }
        for (d in dividers) d.setBackgroundColor((st.textColor and 0x00FFFFFF) or 0x33000000)
    }

    fun setVisible(visible: Boolean) {
        view.visibility = if (visible) View.VISIBLE else View.GONE
    }
}
