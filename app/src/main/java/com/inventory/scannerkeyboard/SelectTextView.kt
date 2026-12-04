package com.inventory.scannerkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Ô chữ chỉ-đọc cho phép chọn đoạn tùy ý, tự vẽ vùng chọn và HAI MỐC kéo được ngay trong khung nhìn.
 *
 * Lý do tự làm: bảng xem Clipboard là cửa sổ phụ của chính bàn phím (bộ gõ), nơi hai mốc và thanh công cụ chọn chữ của
 * hệ thống thường không hiện. Ở đây mọi thứ nằm trong chính view nên chạy giống nhau trên mọi máy.
 *
 * Cách dùng: giữ vào chữ để chọn một từ (kéo tiếp ngay để mở rộng), kéo mốc trái / phải để chỉnh, chạm ra chỗ khác để bỏ chọn.
 * Cuộn bình thường khi vuốt nhanh; kéo mốc sát mép trên / dưới thì tự cuộn.
 */
class SelectTextView(ctx: Context, accent: Int) : TextView(ctx) {
    var selStart = -1
        private set
    var selEnd = -1
        private set

    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val hlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (accent and 0x00FFFFFF) or 0x55000000; style = Paint.Style.FILL }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; style = Paint.Style.FILL }
    private val path = Path()

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    private var mode = NONE
    private var fixed = 0          // đầu cố định khi đang kéo một mốc
    private var anchorS = 0        // từ được chọn lúc giữ (khi vừa giữ rồi kéo tiếp)
    private var anchorE = 0

    private val longPress = Runnable { startSelection() }
    private val autoScroll = object : Runnable {
        override fun run() {
            if (mode == NONE) return
            val sv = parent as? ScrollView ?: return
            val vy = lastY - sv.scrollY
            val edge = 28 * d
            val step = (7 * d).toInt()
            val dy = if (vy < edge) -step else if (vy > sv.height - edge) step else 0
            if (dy != 0) {
                sv.scrollBy(0, dy)
                lastY += dy
                applyDrag(lastX, lastY)
                postOnAnimation(this)
            }
        }
    }

    val hasSelection: Boolean get() = selEnd > selStart && selStart >= 0

    fun selectedText(): String? = if (hasSelection) text.toString().substring(selStart.coerceAtLeast(0), selEnd.coerceAtMost(text.length)) else null

    fun selectAll() {
        if (text.isEmpty()) return
        selStart = 0; selEnd = text.length
        invalidate()
    }

    fun clearSelection() {
        selStart = -1; selEnd = -1
        invalidate()
    }

    private fun offsetAt(x: Float, y: Float) = getOffsetForPosition(x, y).coerceIn(0, text.length)

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun startSelection() {
        val t = text.toString()
        if (t.isEmpty()) return
        val off = offsetAt(downX, downY)
        var s: Int
        var e: Int
        if ((off < t.length && isWordChar(t[off])) || (off > 0 && isWordChar(t[off - 1]))) {
            s = off.coerceAtMost(t.length); e = s
            while (s > 0 && isWordChar(t[s - 1])) s--
            while (e < t.length && isWordChar(t[e])) e++
        } else {
            s = off.coerceAtMost(t.length - 1).coerceAtLeast(0); e = (s + 1).coerceAtMost(t.length)
        }
        anchorS = s; anchorE = e
        selStart = s; selEnd = e
        mode = CREATE
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private var lastTick = 0L

    /** Rung rất nhẹ mỗi khi mép vùng chọn đi qua một ký tự mới (theo công tắc và cường độ rung trong cài đặt). */
    private fun tickChar() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTick < 28L) return      // kéo rất nhanh thì giãn nhịp để không bị ù
        lastTick = now
        Haptics.tickIfEnabled(context)
    }

    private fun applyDrag(x: Float, y: Float) {
        val os = selStart
        val oe = selEnd
        when (mode) {
            CREATE -> {
                val off = offsetAt(x, y)
                selStart = minOf(anchorS, off); selEnd = maxOf(anchorE, off)
            }
            HANDLE -> {
                // Ngón tay nằm dưới dòng chữ (trên mốc) nên trừ bớt để trỏ đúng dòng đang chọn
                val off = offsetAt(x, y - 14 * d)
                if (off != fixed) { selStart = minOf(fixed, off); selEnd = maxOf(fixed, off) }
            }
        }
        if (selStart != os || selEnd != oe) tickChar()      // vùng chọn vừa thêm / bớt ký tự
        invalidate()
    }

    /** Toạ độ tâm mốc của vị trí ký tự [off] (ngay dưới dòng chữ). */
    private fun handleX(off: Int): Float = (layout?.getPrimaryHorizontal(off) ?: 0f) + paddingLeft
    private fun handleY(off: Int): Float {
        val l = layout ?: return 0f
        return l.getLineBottom(l.getLineForOffset(off)) + paddingTop + 9 * d
    }

    private fun hitHandle(x: Float, y: Float): Int {
        if (!hasSelection || layout == null) return NONE
        val r = 26 * d
        val ds = hypot(x - handleX(selStart), y - handleY(selStart))
        val de = hypot(x - handleX(selEnd), y - handleY(selEnd))
        return when {
            ds <= r && ds <= de -> 1
            de <= r -> 2
            else -> NONE
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; moved = false
                val h = hitHandle(e.x, e.y)
                if (h != NONE) {
                    fixed = if (h == 1) selEnd else selStart
                    mode = HANDLE
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                mode = NONE
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                lastX = e.x; lastY = e.y
                if (mode == NONE) {
                    if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) { moved = true; removeCallbacks(longPress) }
                    return true   // để ScrollView tự nhận cử chỉ cuộn
                }
                moved = true
                parent?.requestDisallowInterceptTouchEvent(true)
                applyDrag(e.x, e.y)
                removeCallbacks(autoScroll); post(autoScroll)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                removeCallbacks(autoScroll)
                // Chạm nhẹ (không giữ, không kéo) ra vùng khác = bỏ chọn
                if (e.actionMasked == MotionEvent.ACTION_UP && mode == NONE && !moved && hasSelection) clearSelection()
                mode = NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun onDraw(c: Canvas) {
        val l = layout
        if (l != null && hasSelection) {
            path.reset()
            l.getSelectionPath(selStart, selEnd, path)
            c.save(); c.translate(paddingLeft.toFloat(), paddingTop.toFloat()); c.drawPath(path, hlPaint); c.restore()
        }
        super.onDraw(c)
        if (l != null && hasSelection) {
            for (off in intArrayOf(selStart, selEnd)) {
                val x = handleX(off)
                val y = handleY(off)
                c.drawRect(x - 1.5f * d, y - 9 * d, x + 1.5f * d, y - 2 * d, handlePaint)   // cuống mốc
                c.drawCircle(x, y, 7 * d, handlePaint)
            }
        }
    }

    private companion object {
        const val NONE = 0
        const val CREATE = 3
        const val HANDLE = 4
    }
}
