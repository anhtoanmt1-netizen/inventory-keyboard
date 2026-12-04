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
 * Hộp xác nhận nhỏ nổi giữa màn hình, là cửa sổ phụ của chính bàn phím (cùng cách dựng với [HeightKeypad]):
 * không cướp tiêu điểm nhập liệu và chạy được trong bộ gõ, nơi hộp thoại hệ thống thường không hiện.
 * Chạm ra ngoài hoặc bấm Hủy để đóng mà không làm gì.
 */
class ConfirmDialog(private val svc: InputMethodService) {
    private var dialog: Dialog? = null
    private val d = svc.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private fun col(id: Int) = ContextCompat.getColor(svc, id)

    fun dismiss() {
        try { dialog?.dismiss() } catch (_: Throwable) { }
        dialog = null
    }

    fun show(title: String, message: String, okText: String, cancelText: String = "Hủy", onOk: () -> Unit) {
        dismiss()
        try { build(title, message, okText, cancelText, onOk) } catch (_: Throwable) { dialog = null }
    }

    private fun build(title: String, message: String, okText: String, cancelText: String, onOk: () -> Unit) {
        val dm = svc.resources.displayMetrics
        val cardW = min((dm.widthPixels * 0.86f).toInt(), dp(320))
        val dlg = Dialog(svc)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val card = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(col(R.color.surface)); cornerRadius = dp(14).toFloat(); setStroke(dp(1), col(R.color.stroke))
            }
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.addView(TextView(svc).apply {
            text = title; textSize = 15f; setTextColor(col(R.color.accent)); setTypeface(null, Typeface.BOLD)
        })
        card.addView(TextView(svc).apply {
            text = message; textSize = 13f; setTextColor(col(R.color.text)); setLineSpacing(dp(2).toFloat(), 1f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        fun btn(label: String, primary: Boolean, click: () -> Unit) = TextView(svc).apply {
            text = label; textSize = 14f; gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else col(R.color.text)); setTypeface(null, Typeface.BOLD)
            setBackgroundResource(if (primary) R.drawable.bg_btn_primary else R.drawable.bg_toggle)
            isClickable = true
            setOnClickListener { Haptics.tickIfEnabled(svc); click() }
        }
        val row = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btn(cancelText, false) { dismiss() }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(0, 0, dp(4), 0) })
        row.addView(btn(okText, true) { dismiss(); onOk() }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(4), 0, 0, 0) })
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })

        dlg.setContentView(card, ViewGroup.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT))
        val w = dlg.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val attrs = w.attributes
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
