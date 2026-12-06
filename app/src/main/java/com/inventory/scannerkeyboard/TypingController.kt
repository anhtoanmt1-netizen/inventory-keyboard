package com.inventory.scannerkeyboard

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputConnection
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Bảng GÕ PHÍM: dựng các hàng phím, gõ chữ / ký hiệu, Telex tiếng Việt, Shift / CAPS, phím Xóa, Enter và phím Space
 * (vuốt ngang để dịch con trỏ).
 *
 * Được tách nguyên văn từ ScannerKeyboardService. Bộ dựng phím ([TypePanelBuilder]) và Telex ([TelexEngine]) vẫn là
 * các lớp riêng; controller chỉ nối chúng với ô đang nhập. Hiệu ứng chạm, âm thanh, rung, chiều cao và việc nhập
 * từ khóa tìm kiếm Clipboard vẫn do service đảm nhiệm và được gọi lại qua [Host].
 */
class TypingController(
    private val svc: InputMethodService,
    private val host: Host
) {
    /** Trạng thái và thao tác của service mà controller cần. */
    interface Host {
        fun inputConnection(): InputConnection?
        /** Gửi một phím hệ thống (Enter, Xóa, mũi tên trái / phải). */
        fun sendKey(code: Int)
        fun panelType(): LinearLayout
        fun styleKb(): PanelStyle
        fun spaceStyle(): SpaceStyle
        fun rowHeightPx(): Int
        // --- Đang nhập từ khóa tìm kiếm Clipboard bằng chính bàn phím này ---
        fun searching(): Boolean
        fun searchAppend(s: String)
        fun searchBackspace()
        fun endSearch()
        // --- Giao diện dùng chung ---
        fun updateHeightBar()
        fun pressEffect(v: View, sound: Boolean)
        fun bindRepeat(v: View, sound: Boolean, action: () -> Unit)
        fun touchDown(v: View, e: MotionEvent)
        fun touchUp(v: View)
        fun keyClick()
        fun keyHaptic()
    }

    private var layer = 0       // 0 chữ, 1 ký hiệu, 2 ký hiệu phụ
    private var shift = 0       // 0 thường, 1 hoa một lần, 2 CAPS LOCK
    private val letterKeys = ArrayList<Pair<TextView, Char>>()
    private var shiftKey: ImageView? = null
    private var spaceView: TextView? = null

    /** Các phím đang có trên bảng gõ, để áp font / màu chữ và hiệu ứng chạm. */
    val keyViews = ArrayList<View>()

    // --- Gõ tiếng Việt (Telex) ---
    private val telex = TelexEngine()
    private var vn = true                 // mặc định tiếng Việt mỗi khi bàn phím được tạo
    private var lastComposeAt = 0L

    private fun dp(v: Int) = (v * svc.resources.displayMetrics.density).toInt()

    /** Sang ô nhập khác hoặc bàn phím ẩn: bỏ từ đang gõ dở. */
    fun resetTelex() { telex.reset() }

    /** Người dùng chạm sang chỗ khác trong ô nhập → kết thúc từ đang gõ dở. */
    fun onSelectionChanged(newSelStart: Int, newSelEnd: Int, candidatesEnd: Int) {
        if (!telex.isEmpty && SystemClock.elapsedRealtime() - lastComposeAt > 150 &&
            (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        ) {
            telex.reset()
            host.inputConnection()?.finishComposingText()
        }
    }

    /** Nền phía sau các phím + font / màu chữ của bảng Bàn phím. */
    fun applyText() {
        val styleKb = host.styleKb()
        val spaceStyle = host.spaceStyle()
        for (k in keyViews) if (k is TextView) {
            if (k === spaceView) SpaceRender.styleLabel(k, styleKb, spaceStyle, vn) else ThemeRender.styleText(k, styleKb)
        }
    }

    /** Thao tác thật của từng loại phím trên bảng Gõ phím (bản xem trước không có phần này). */
    private val keyBinder = object : KeyBinder {
        override fun onChar(v: View, c: Char, letter: Boolean) { v.setOnClickListener { typeChar(c, letter) }; host.pressEffect(v, true) }
        override fun onLayer(v: View, target: Int) { v.setOnClickListener { layer = target; build() }; host.pressEffect(v, true) }
        override fun onShift(v: View) { v.setOnClickListener { toggleShift() }; host.pressEffect(v, true) }
        override fun onVn(v: View) { v.setOnClickListener { finishComposing(); vn = !vn; build() }; host.pressEffect(v, true) }
        override fun onSymbol(v: View, s: String) { v.setOnClickListener { type(s) }; host.pressEffect(v, true) }
        override fun onEnter(v: View) {
            v.setOnClickListener {
                if (host.searching()) host.endSearch() else { finishComposing(); host.sendKey(KeyEvent.KEYCODE_ENTER) }
            }
            host.pressEffect(v, true)
        }
        override fun onDelete(v: View) { host.bindRepeat(v, true) { handleDelete() } }
        override fun onSpace(v: View) { bindSpace(v) }
    }

    /** Dựng (hoặc dựng lại) các hàng phím theo bảng, ngôn ngữ và Shift hiện tại. */
    fun build() {
        val b = TypePanelBuilder(svc, host.styleKb(), host.spaceStyle(), host.rowHeightPx(), vn, layer, shift, keyBinder)
        b.build(host.panelType())
        keyViews.clear(); keyViews.addAll(b.keyViews)
        letterKeys.clear(); letterKeys.addAll(b.letterKeys)
        shiftKey = b.shiftKey
        spaceView = b.spaceView
        applyText()
        refreshShift()
        host.updateHeightBar()
    }

    private fun typeChar(c: Char, letter: Boolean) {
        val ch = if (letter && shift > 0) c.uppercaseChar() else c
        if (vn && letter && !host.searching()) telexKey(ch) else type(ch.toString())
        if (letter && shift == 1) { shift = 0; refreshShift() }
    }

    private fun telexKey(ch: Char) {
        val ic = host.inputConnection() ?: return
        telex.push(ch)
        ic.setComposingText(telex.text(), 1)
        lastComposeAt = SystemClock.elapsedRealtime()
    }

    /** Chèn văn bản thường (kết thúc từ Telex đang gõ dở trước). */
    private fun type(s: String) {
        if (host.searching()) { host.searchAppend(s); return }
        finishComposing()
        host.inputConnection()?.commitText(s, 1)
    }

    /** Chốt từ đang gõ dở (giữ nguyên chữ đã hiện). */
    fun finishComposing() {
        if (!telex.isEmpty) {
            telex.reset()
            host.inputConnection()?.finishComposingText()
        }
    }

    /** Xóa: nếu đang gõ dở một từ Telex thì bỏ phím cuối của từ đó, ngược lại xóa ký tự như bình thường. */
    fun handleDelete() {
        if (host.searching()) { host.searchBackspace(); return }
        if (!telex.isEmpty) {
            telex.backspace()
            host.inputConnection()?.setComposingText(if (telex.isEmpty) "" else telex.text(), 1)
            lastComposeAt = SystemClock.elapsedRealtime()
        } else {
            host.sendKey(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun toggleShift() {
        shift = when (shift) { 0 -> 1; 1 -> 2; else -> 0 }
        refreshShift()
    }

    /** Dịch con trỏ sang trái / phải một ký tự (kết thúc chữ Telex đang gõ dở trước). */
    private fun moveCursor(dir: Int) {
        finishComposing()
        host.sendKey(if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
        if (host.spaceStyle().swipeHaptic) host.keyHaptic()
    }

    private fun bindSpace(v: View) {
        val slop = ViewConfiguration.get(svc).scaledTouchSlop
        var downX = 0f
        var lastX = 0f
        var swiping = false
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    lastX = e.x
                    swiping = false
                    host.keyClick()
                    host.keyHaptic()
                    view.isPressed = true
                    view.drawableHotspotChanged(e.x, e.y)
                    host.touchDown(view, e)
                }
                MotionEvent.ACTION_MOVE -> {
                    val sp = host.spaceStyle()
                    if (sp.swipe && !host.searching()) {
                        if (!swiping && abs(e.x - downX) > slop * 1.5f) { swiping = true; lastX = downX }
                        if (swiping) {
                            val step = dp(sp.swipeStep.coerceIn(6, 40)).toFloat()
                            while (e.x - lastX >= step) { moveCursor(1); lastX += step }
                            while (lastX - e.x >= step) { moveCursor(-1); lastX -= step }
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    host.touchUp(view)
                    val inside = e.x >= 0f && e.x <= view.width && e.y >= 0f && e.y <= view.height
                    if (!swiping && inside) type(" ")
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    host.touchUp(view)
                }
            }
            true
        }
    }

    private fun refreshShift() {
        letterKeys.forEach { (tv, c) -> tv.text = if (shift > 0) c.uppercaseChar().toString() else c.toString() }
        shiftKey?.apply {
            setImageResource(if (shift == 2) R.drawable.ic_shift_lock else R.drawable.ic_shift)
            isSelected = shift > 0
        }
    }
}
