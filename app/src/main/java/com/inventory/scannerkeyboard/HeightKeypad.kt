package com.inventory.scannerkeyboard

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlin.math.min

/**
 * Bàn phím số nhỏ nổi giữa màn hình để nhập chính xác chiều cao (px). Bàn phím này CHÍNH LÀ bộ gõ đang chạy nên
 * không thể dùng ô nhập chữ thông thường (sẽ tự gọi lại chính nó); các phím số được dựng riêng ở đây.
 */
class HeightKeypad(private val svc: InputMethodService) {
    private var dialog: Dialog? = null
    private val d = svc.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private fun col(id: Int) = ContextCompat.getColor(svc, id)

    fun dismiss() {
        try { dialog?.dismiss() } catch (_: Throwable) { }
        dialog = null
    }

    /** Hiện bảng nhập; [onOk] nhận giá trị đã giới hạn trong khoảng [min]..[max]. */
    fun show(title: String, min: Int, max: Int, current: Int, onOk: (Int) -> Unit) {
        dismiss()
        try { build(title, min, max, current, onOk) } catch (_: Throwable) { dialog = null }
    }

    private fun build(title: String, min: Int, max: Int, current: Int, onOk: (Int) -> Unit) {
        val dm = svc.resources.displayMetrics
        val cardW = min((dm.widthPixels * 0.72f).toInt(), dp(300))
        val dlg = Dialog(svc)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        var text = current.toString()
        var fresh = true          // chữ số đầu tiên thay hẳn giá trị cũ
        val display = TextView(svc).apply {
            textSize = 24f; gravity = Gravity.CENTER; setTextColor(col(R.color.text)); setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_toggle); setPadding(dp(10), dp(8), dp(10), dp(8)); setSingleLine()
        }
        val note = TextView(svc).apply { textSize = 11f; setTextColor(col(R.color.muted)); gravity = Gravity.CENTER }
        fun refresh() {
            display.text = "$text px"
            val v = text.toIntOrNull()
            val bad = v == null || v < min || v > max
            note.text = if (bad && v != null) "Sẽ được đưa về khoảng $min – $max px" else "Từ $min đến $max px"
            note.setTextColor(if (bad && v != null) 0xFFFF8A80.toInt() else col(R.color.muted))
        }
        refresh()

        val card = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(col(R.color.surface)); cornerRadius = dp(18).toFloat(); setStroke(dp(1), col(R.color.stroke))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        card.addView(TextView(svc).apply {
            this.text = title; textSize = 14f; setTextColor(col(R.color.accent)); setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(display, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        card.addView(note, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })

        fun key(label: String, primary: Boolean = false, click: () -> Unit) = TextView(svc).apply {
            this.text = label; textSize = 18f; gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else col(R.color.text)); setTypeface(null, Typeface.BOLD)
            setBackgroundResource(if (primary) R.drawable.bg_btn_primary else R.drawable.bg_toggle)
            isClickable = true
            setOnClickListener { Haptics.tickIfEnabled(svc); click() }
        }
        fun digit(c: Char) {
            if (fresh) { text = ""; fresh = false }
            if (text.length < 4) text += c
            refresh()
        }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
        for (r in rows) {
            val line = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in r) {
                val v = when (k) {
                    "⌫" -> key("⌫") { fresh = false; text = text.dropLast(1); refresh() }
                    "OK" -> key("OK", true) {
                        val n = text.toIntOrNull()
                        dismiss()
                        if (n != null) onOk(n.coerceIn(min, max))
                    }
                    else -> key(k) { digit(k[0]) }
                }
                line.addView(v, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            card.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }

        dlg.setContentView(card, ViewGroup.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT))
        val w = dlg.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val attrs = w.attributes
        // Cửa sổ con của bàn phím: không cướp tiêu điểm nhập liệu, nằm giữa màn hình. Chạm ra ngoài để đóng.
        attrs.token = svc.window?.window?.decorView?.windowToken
        attrs.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
        attrs.width = cardW
        attrs.height = ViewGroup.LayoutParams.WRAP_CONTENT
        attrs.gravity = Gravity.CENTER
        attrs.dimAmount = 0.5f
        attrs.flags = attrs.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        w.attributes = attrs
        dlg.setCanceledOnTouchOutside(true)
        dlg.setOnDismissListener { if (dialog === dlg) dialog = null }
        dialog = dlg
        dlg.show()
    }
}
