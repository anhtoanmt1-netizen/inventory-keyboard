package com.inventory.scannerkeyboard

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Chiều cao của ba bảng (Scan, Bàn phím, Clipboard): thanh kéo trên cùng, hiển thị px, nhấn đúp để nhập chính xác,
 * khóa riêng từng bảng và chiều cao mặc định khi cài mới.
 *
 * Được tách nguyên văn từ ScannerKeyboardService. Controller đọc trạng thái hiện tại (bảng đang hiện, các khung nhìn)
 * qua [Host]; cách lưu và giới hạn của từng bảng giữ nguyên.
 */
class HeightController(
    private val svc: InputMethodService,
    private val prefs: Prefs,
    private val host: Host
) {
    /** Trạng thái và thao tác của service mà controller cần. */
    interface Host {
        /** 0 = QUÉT, 1 = GÕ PHÍM, 2 = CLIPBOARD. */
        fun mode(): Int
        /** Bàn phím gõ đang được dùng (chế độ GÕ PHÍM hoặc đang nhập từ khóa tìm kiếm). */
        fun typing(): Boolean
        fun root(): View?
        fun cameraBox(): View
        fun panelType(): LinearLayout
        fun clipPanel(): ClipPanel?
        fun rowHeightPx(): Int
        fun autoRowScale(): Float
        fun showHint(text: String)
        fun keyHaptic()
    }

    companion object {
        const val KEY_ROW_MIN = 36
        const val KEY_ROW_MAX = 72
        const val CLIP_MIN = 120
        const val CLIP_MAX = 420

        /** Chiều cao mặc định (tổng, px) của cả 3 bảng: cài mới thì mỗi bảng được đặt về đúng mức này một lần khi hiện lần đầu. */
        private const val DEFAULT_TOTAL_PX = 1250
    }

    private lateinit var tvHeightPx: TextView        // giá trị chiều cao (px) cạnh thanh kéo; nhấn đúp để nhập
    private lateinit var btnHeightLock: ImageView    // khóa chiều cao của bảng đang hiện (Scan / Bàn phím riêng)
    private var heightKeypad: HeightKeypad? = null
    private var lastPxTap = 0L
    private var defaultHeightBusy = false

    private fun dp(v: Int) = (v * svc.resources.displayMetrics.density).toInt()

    /** Gắn vào khung nhìn bàn phím: tìm các điều khiển rồi gắn thao tác (gọi trong onCreateInputView). */
    fun attach(v: View) {
        tvHeightPx = v.findViewById(R.id.tvHeightPx)
        btnHeightLock = v.findViewById(R.id.btnHeightLock)
        setupDragHandle(v.findViewById(R.id.dragHandle))
        setupHeightControls()
    }

    /** Đóng bàn phím số nhập chiều cao (khi bàn phím ẩn hoặc service bị hủy). */
    fun dismiss() { heightKeypad?.dismiss() }

    /**
     * Thanh kéo trên cùng: kéo lên = cao hơn, kéo xuống = thấp hơn.
     * Chế độ QUÉT chỉnh chiều cao khung camera; chế độ GÕ PHÍM chỉnh chiều cao hàng phím.
     */
    private fun setupDragHandle(handle: View) {
        var startY = 0f
        var startCam = 0
        var startRow = 0
        var startClip = 0
        var locked = false
        var lastTickPx = 0      // chiều cao (px) ở lần rung gần nhất khi kéo
        handle.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                locked = isHeightLocked()
                if (locked) host.showHint("Chiều cao đang bị khóa. Chạm biểu tượng khóa bên phải để mở.")
            }
            if (locked) return@setOnTouchListener true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    startY = e.rawY
                    startCam = host.cameraBox().height
                    startRow = host.rowHeightPx()
                    startClip = host.clipPanel()?.listHeight ?: dp(230)
                    lastTickPx = adjustablePx()
                    if (host.mode() == 0) host.showHint("Kéo lên để tăng, kéo xuống để giảm chiều cao khung quét.")
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = startY - e.rawY
                    val panelType = host.panelType()
                    when {
                        host.mode() == 0 -> {
                            val cameraBox = host.cameraBox()
                            cameraBox.layoutParams.height = (startCam + dy).toInt().coerceIn(dp(120), dp(420))
                            cameraBox.requestLayout()
                        }
                        host.typing() -> {
                            // 5 hàng phím: chia đều độ chênh cho từng hàng
                            val h = (startRow + dy / 5f).toInt().coerceIn(dp(KEY_ROW_MIN), dp(KEY_ROW_MAX))
                            for (i in 0 until panelType.childCount) panelType.getChildAt(i).layoutParams.height = h
                            panelType.requestLayout()
                        }
                        else -> host.clipPanel()?.setListHeight((startClip + dy).toInt().coerceIn(dp(CLIP_MIN), dp(CLIP_MAX)))
                    }
                    updateBar()
                    // Rung nhẹ mỗi khi giá trị đổi thêm ~3dp (không rung dồn từng px)
                    val now = adjustablePx()
                    if (kotlin.math.abs(now - lastTickPx) >= dp(3)) { lastTickPx = now; SeekAssist.tick(svc) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val density = svc.resources.displayMetrics.density
                    val panelType = host.panelType()
                    when {
                        host.mode() == 0 -> prefs.cameraHeightDp = (host.cameraBox().height / density).toInt().coerceIn(120, 420)
                        host.typing() -> if (panelType.childCount > 0) {
                            val px = panelType.getChildAt(0).layoutParams.height
                            prefs.keyRowDp = (px / density / host.autoRowScale()).toInt().coerceIn(KEY_ROW_MIN, KEY_ROW_MAX)
                        }
                        else -> host.clipPanel()?.let { prefs.clipHeightDp = (it.listHeight / density).toInt().coerceIn(CLIP_MIN, CLIP_MAX) }
                    }
                }
            }
            true
        }
    }

    // ----- Hiển thị px / nhập chính xác / khóa chiều cao (riêng từng bảng: Scan, Bàn phím, Clipboard) -----
    /** 0 = Scan, 1 = Bàn phím, 2 = Clipboard. */
    private fun heightKind(): Int = if (host.mode() == 0) 0 else if (host.typing()) 1 else 2

    private fun heightName(): String = when (heightKind()) { 0 -> "bảng Scan"; 1 -> "bảng Bàn phím"; else -> "bảng Clipboard" }

    private fun isHeightLocked(): Boolean = when (heightKind()) {
        0 -> prefs.lockScanHeight
        1 -> prefs.lockKbHeight
        else -> prefs.lockClipHeight
    }

    /**
     * Phần chiều cao mà thanh kéo thực sự điều chỉnh (px): khung camera (Scan), tổng các hàng phím (Bàn phím) hoặc vùng
     * danh sách (Clipboard). Các phần còn lại của bàn phím (thanh kéo, hàng nút, dòng Created by...) là phần cố định.
     */
    private fun adjustablePx(): Int = when (heightKind()) {
        0 -> host.cameraBox().let { cb -> cb.layoutParams.height.let { if (it > 0) it else cb.height } }
        1 -> {
            val panelType = host.panelType()
            val n = panelType.childCount
            if (n == 0) 0 else (0 until n).fold(0) { acc, i -> acc + (panelType.getChildAt(i).layoutParams.height.takeIf { h -> h > 0 } ?: host.rowHeightPx()) }
        }
        else -> host.clipPanel()?.listHeight ?: 0
    }

    /** Khoảng điều chỉnh được của [adjustablePx] (px). */
    private fun adjustableRange(): IntRange = when (heightKind()) {
        0 -> dp(120)..dp(420)
        1 -> { val n = host.panelType().childCount.coerceAtLeast(1); n * dp(KEY_ROW_MIN)..n * dp(KEY_ROW_MAX) }
        else -> dp(CLIP_MIN)..dp(CLIP_MAX)
    }

    /** Phần cố định (px) = tổng chiều cao thực tế của bàn phím trừ phần điều chỉnh được. */
    private fun fixedOverheadPx(): Int = ((host.root()?.height ?: 0) - adjustablePx()).coerceAtLeast(0)

    /**
     * Giá trị px hiển thị / nhập: TỔNG chiều cao thực tế của bàn phím, từ mép dưới cùng đến mép trên cùng, đo trực tiếp
     * từ khung nhìn. Nhờ vậy cùng một con số thì cả ba bảng (Scan, Bàn phím, Clipboard) cao đúng bằng nhau.
     */
    private fun curPanelHeightPx(): Int = (host.root()?.height ?: 0).let { if (it > 0) it else adjustablePx() }

    /** Thông báo ngắn: bảng Scan có dòng gợi ý riêng, hai bảng kia dùng Toast. */
    private fun heightMsg(msg: String) {
        if (heightKind() == 0) host.showHint(msg) else Toast.makeText(svc, msg, Toast.LENGTH_SHORT).show()
    }

    fun updateBar() {
        if (!::tvHeightPx.isInitialized) return
        tvHeightPx.visibility = View.VISIBLE
        btnHeightLock.visibility = View.VISIBLE
        tvHeightPx.text = "${curPanelHeightPx()} px"
        val locked = isHeightLocked()
        btnHeightLock.setImageResource(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
        btnHeightLock.setColorFilter(ContextCompat.getColor(svc, if (locked) R.color.accent else R.color.muted))
        tvHeightPx.alpha = if (locked) 0.7f else 1f
    }

    private fun setupHeightControls() {
        btnHeightLock.setOnClickListener {
            when (heightKind()) {
                0 -> prefs.lockScanHeight = !prefs.lockScanHeight
                1 -> prefs.lockKbHeight = !prefs.lockKbHeight
                else -> prefs.lockClipHeight = !prefs.lockClipHeight
            }
            host.keyHaptic()
            updateBar()
            heightMsg(if (isHeightLocked()) "Đã khóa chiều cao ${heightName()}." else "Đã mở khóa chiều cao ${heightName()}.")
        }
        // Nhấn đúp vào giá trị px để nhập chiều cao mong muốn
        tvHeightPx.setOnClickListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastPxTap <= 320L) { lastPxTap = 0L; openHeightInput() } else lastPxTap = now
        }
    }

    /** Cài mới: mỗi bảng được đặt về chiều cao mặc định một lần khi hiện lần đầu. */
    fun applyDefaultOnce() {
        if (defaultHeightBusy || (host.root()?.height ?: 0) <= 0) return
        val kind = heightKind()
        if (!prefs.heightUnset(kind)) return
        if (adjustablePx() <= 0) return
        defaultHeightBusy = true
        try { applyHeightPx(DEFAULT_TOTAL_PX) } finally { defaultHeightBusy = false }
    }

    private fun openHeightInput() {
        if (isHeightLocked()) {
            heightMsg("Chiều cao đang bị khóa. Mở khóa rồi nhập lại.")
            return
        }
        val kp = heightKeypad ?: HeightKeypad(svc).also { heightKeypad = it }
        val over = fixedOverheadPx()
        val r = adjustableRange()
        kp.show("Chiều cao ${heightName()} (tổng)", over + r.first, over + r.last, curPanelHeightPx()) { applyHeightPx(it) }
    }

    /** Đặt TỔNG chiều cao bàn phím theo giá trị px đã nhập: trừ phần cố định rồi giao phần còn lại cho bảng đang hiện. */
    private fun applyHeightPx(totalPx: Int) {
        val density = svc.resources.displayMetrics.density
        val r = adjustableRange()
        val adj = (totalPx - fixedOverheadPx()).coerceIn(r.first, r.last)
        when (heightKind()) {
            0 -> {
                val cameraBox = host.cameraBox()
                cameraBox.layoutParams.height = adj
                cameraBox.requestLayout()
                prefs.cameraHeightDp = (adj / density).toInt().coerceIn(120, 420)
            }
            1 -> {
                val panelType = host.panelType()
                val n = panelType.childCount
                if (n > 0) {
                    // Chia đều cho các hàng; phần dư rải thêm 1px cho các hàng đầu để tổng đúng từng px
                    val base = adj / n
                    val rem = adj % n
                    for (i in 0 until n) panelType.getChildAt(i).layoutParams.height = base + if (i < rem) 1 else 0
                    panelType.requestLayout()
                    prefs.keyRowDp = (base / density / host.autoRowScale()).toInt().coerceIn(KEY_ROW_MIN, KEY_ROW_MAX)
                }
            }
            else -> {
                host.clipPanel()?.setListHeight(adj)
                prefs.clipHeightDp = (adj / density).toInt().coerceIn(CLIP_MIN, CLIP_MAX)
            }
        }
        SeekAssist.tick(svc)
        updateBar()
    }
}
