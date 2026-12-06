package com.inventory.scannerkeyboard

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * Nhóm Công cụ: bảng nổi phía trên bàn phím (PopupWindow, có phương án dự phòng chèn ngay trong bàn phím),
 * hoạt ảnh mở / thu, danh sách nút công cụ và dải chọn nhanh âm thanh.
 *
 * Được tách nguyên văn từ ScannerKeyboardService. Bố cục nút, kiểu giao diện và dock vẫn do service giữ,
 * controller đọc lại qua [Host].
 */
class ToolsController(
    private val svc: InputMethodService,
    private val prefs: Prefs,
    private val host: Host
) {
    /** Trạng thái và thao tác của service mà controller cần. */
    interface Host {
        fun root(): View?
        /** Hàng nút trên: chỗ chèn bảng Công cụ khi phải dùng phương án dự phòng. */
        fun topArea(): View
        /** Các nút đã dựng theo bố cục hiện tại (khóa → nút). */
        fun buttons(): Map<String, ImageView>
        fun layout(): ScanLayout
        fun scanStyle(): PanelStyle
        fun dockTools(): DockDrawable?
        fun dockLabels(): Map<View, String>
        fun dockCustom(): Set<View>
        fun say(text: String)
        fun updateUi()
        fun keyClick()
    }

    private val handler = Handler(Looper.getMainLooper())

    lateinit var box: FrameLayout       // nhóm Công cụ: bảng nổi phía trên bàn phím (PopupWindow)
        private set
    private lateinit var row: LinearLayout
    private var popup: PopupWindow? = null
    private var popupFailed = false     // máy không hiển thị đúng cửa sổ nổi: dùng phương án dự phòng
    private var isInline = false          // phương án dự phòng: hiện ngay trong bàn phím nếu máy không cho cửa sổ nổi
    private var toolsMode = 0           // 0 danh sách công cụ, 1 chọn nhanh âm thanh
    private var flyoutOpen = false

    /** Nút trong nhóm Công cụ theo bố cục hiện tại (service cập nhật mỗi lần dựng lại nút). */
    var toolViews: List<View> = emptyList()
    var toolKeys: List<String> = emptyList()

    val isOpen: Boolean get() = flyoutOpen
    val isBuilt: Boolean get() = ::box.isInitialized

    private fun dp(v: Int) = (v * svc.resources.displayMetrics.density).toInt()

    /** Dựng khung nhóm Công cụ bằng code (nổi phía trên bàn phím nên không nằm trong layout XML). */
    fun build() {
        val (b, r) = ScanButtons.newToolsBox(svc)
        box = b
        row = r
    }

    /** Dọn khi service bị hủy. */
    fun release() {
        handler.removeCallbacksAndMessages(null)
        if (::box.isInitialized) hidePanel()
    }

    /** Đóng ngay (không hoạt ảnh) nếu đang mở: dùng khi bố cục nút sắp được dựng lại. */
    fun resetIfOpen() {
        if (flyoutOpen) { flyoutOpen = false; toolsMode = 0; box.animate().cancel(); hidePanel() }
    }

    /** Đóng ngay (không hoạt ảnh) khi bàn phím ẩn. */
    fun dismissAll() {
        if (::box.isInitialized) { flyoutOpen = false; toolsMode = 0; box.animate().cancel(); hidePanel() }
    }

    /** Nút đang nằm trong nhóm Công cụ: dùng xong thì nhóm tự thu lại. */
    fun afterToolUse(key: String) {
        if (key in toolKeys) closeFlyoutSoon()
    }

    // ----- Nhóm Công cụ: danh sách nút, hoặc dải chọn nhanh âm thanh -----
    fun render() {
        if (!::row.isInitialized) return
        row.removeAllViews()
        if (toolsMode == 1) { renderSoundPicker(); dockChips(); return }
        ScanButtons.fillTools(svc, row, host.layout(), host.buttons())
        host.dockTools()?.setRows(ScanButtons.rowsOf(host.layout(), ScanLayout.AREA_TOOLS, host.buttons()), host.dockLabels(), host.dockCustom())
        if (toolViews.isEmpty()) {
            row.addView(TextView(svc).apply {
                text = "Nhóm Công cụ đang trống. Thêm nút trong Tùy chỉnh nút Scan."
                textSize = 12f
                setTextColor(ContextCompat.getColor(svc, R.color.muted))
                setPadding(dp(8), dp(10), dp(8), dp(10))
            })
        }
    }

    fun openSoundPicker() {
        if (flyoutOpen) { toolsMode = 1; refreshPanel() } else openFlyout(1)
    }

    /** Dải chọn nhanh âm thanh khi dock bật: các ô trong suốt, ô đang dùng sáng đèn như các nút khác. */
    private fun dockChips() {
        val dk = host.dockTools() ?: return
        val chips = ArrayList<View>()
        for (i in 0 until row.childCount) chips.add(row.getChildAt(i))
        for (c in chips) c.background = ScanButtons.dockItemBg(svc, host.scanStyle())
        dk.setRows(listOf(chips), emptyMap(), emptySet())
    }

    /** Dải chọn nhanh âm thanh: nút quay lại và 8 kiểu âm thanh đánh số, chạm để chọn và nghe thử ngay. */
    private fun renderSoundPicker() {
        fun chip(label: String, on: Boolean, click: () -> Unit): TextView = TextView(svc).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(svc, R.color.text))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_toggle)
            isSelected = on
            isClickable = true
            setOnClickListener { click() }
        }
        val lp = { LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(3), 0, dp(3), 0) } }
        row.addView(chip("‹", false) { toolsMode = 0; refreshPanel() }, lp())
        for (i in KeySound.NAMES.indices) {
            row.addView(chip("${i + 1}", prefs.keySoundType == i && prefs.keySound) {
                prefs.keySound = true
                prefs.keySoundType = i
                host.keyClick()
                host.say("Âm thanh phím: ${KeySound.NAMES[i]}")
                host.updateUi()
                refreshPanel()
            }, lp())
        }
    }

    // ----- Danh sách công cụ mở / thu có hoạt ảnh -----
    fun toggleFlyout() { if (flyoutOpen) closeFlyout() else openFlyout() }

    /**
     * Hiện nhóm Công cụ nổi ngay phía trên bàn phím, canh giữa theo nút Công cụ. Bảng nằm ngoài khung bàn phím
     * (cửa sổ nổi) nên không làm tăng chiều cao mặc định của bàn phím; nhỏ gọn một hàng để ít che nội dung nhập.
     */
    private fun showPanel() {
        hidePanel()
        val dm = svc.resources.displayMetrics
        box.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels - dp(16), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = box.measuredWidth
        val h = box.measuredHeight
        box.pivotX = w / 2f
        box.pivotY = h.toFloat()
        if (popupFailed) { showInline(); return }
        try {
            val r = host.root() ?: throw IllegalStateException("no root")
            // Tọa độ của cửa sổ con tính theo cửa sổ bàn phím (không phải theo màn hình), nên nằm phía trên là giá trị âm.
            val rw = IntArray(2)
            r.getLocationInWindow(rw)
            var cx = r.width / 2
            val tb = host.buttons()["tools"]
            if (tb != null && tb.isAttachedToWindow) {
                val tw = IntArray(2)
                tb.getLocationInWindow(tw)
                cx = tw[0] + tb.width / 2
            }
            // Vị trí theo bộ thông số riêng của nhóm Công cụ (cùng hàm với bản xem trước)
            val lay = host.layout()
            val x = ScanButtons.toolsPanelX(lay.toolsStyle, svc.resources.displayMetrics.density, cx, w, r.width)
            val y = rw[1] - h - dp(lay.toolsStyle.padBottomDp)
            val pw = PopupWindow(box, w, h, false)
            pw.isClippingEnabled = false     // cho phép nằm ngoài khung bàn phím
            pw.isTouchable = true
            pw.isFocusable = false           // không cướp tiêu điểm nhập liệu
            pw.isOutsideTouchable = false
            pw.animationStyle = 0
            pw.showAtLocation(r, Gravity.START or Gravity.TOP, x, y)
            popup = pw
            box.postDelayed({ verifyPanel() }, 160L)   // chờ cửa sổ nổi dựng xong rồi mới kiểm tra
        } catch (_: Throwable) {
            popupFailed = true
            showInline()
        }
    }

    /** Kiểm tra bảng nổi có thật sự hiện trong màn hình; nếu không (một số máy) thì chuyển sang phương án dự phòng. */
    private fun verifyPanel() {
        if (!flyoutOpen || isInline || popup == null) return
        val loc = IntArray(2)
        box.getLocationOnScreen(loc)
        val dm = svc.resources.displayMetrics
        val bad = !box.isAttachedToWindow || box.width == 0 || loc[1] < 0 ||
            loc[1] + box.height > dm.heightPixels || loc[0] + box.width <= 0 || loc[0] >= dm.widthPixels
        if (bad) {
            popupFailed = true
            try { popup?.dismiss() } catch (_: Throwable) { }
            popup = null
            showInline()
        }
    }

    /**
     * Phương án dự phòng khi máy không cho phép cửa sổ nổi: chèn ngay TRÊN hàng trên (giống vị trí của bảng nổi),
     * canh theo nút Công cụ bằng cùng hàm vị trí với bảng nổi và bản xem trước.
     */
    private fun showInline() {
        val r = host.root() as? ViewGroup ?: return
        (box.parent as? ViewGroup)?.removeView(box)
        val dm = svc.resources.displayMetrics
        var cx = r.width / 2
        val tb = host.buttons()["tools"]
        if (tb != null && tb.isAttachedToWindow) {
            val rl = IntArray(2); val tl = IntArray(2)
            r.getLocationInWindow(rl); tb.getLocationInWindow(tl)
            cx = tl[0] - rl[0] + tb.width / 2
        }
        val w = box.measuredWidth.coerceAtLeast(1)
        val x = ScanButtons.toolsPanelX(host.layout().toolsStyle, dm.density, cx, w, if (r.width > 0) r.width else dm.widthPixels)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(x, dp(2), dp(8), dp(4)); gravity = Gravity.START
        }
        r.addView(box, r.indexOfChild(host.topArea()).coerceAtLeast(0), lp)
        isInline = true
    }

    private fun hidePanel() {
        try { popup?.dismiss() } catch (_: Throwable) { }
        popup = null
        isInline = false
        (box.parent as? ViewGroup)?.removeView(box)
    }

    /** Vẽ lại nội dung bảng Công cụ đang mở (đổi sang dải chọn âm thanh và ngược lại) rồi canh lại kích thước. */
    private fun refreshPanel() {
        render()
        if (flyoutOpen) showPanel()
    }

    private fun openFlyout(startMode: Int = 0) {
        toolsMode = startMode
        flyoutOpen = true
        render()
        showPanel()
        box.animate().cancel()
        box.alpha = 0f
        box.translationY = dp(8).toFloat()      // trồi lên từ phía nút Công cụ
        box.scaleX = 0.92f
        box.scaleY = 0.92f
        box.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(190).setInterpolator(DecelerateInterpolator()).start()
        val items: List<View> = if (toolsMode == 1) (0 until row.childCount).map { row.getChildAt(it) } else toolViews
        items.forEachIndexed { i, item ->
            item.alpha = 0f
            item.animate().alpha(1f).setStartDelay(35L * i).setDuration(160).start()
        }
        host.updateUi()
    }

    fun closeFlyout() {
        if (!flyoutOpen) return
        flyoutOpen = false
        box.animate().cancel()
        box.animate().alpha(0f).translationY(dp(6).toFloat()).scaleX(0.94f).scaleY(0.94f)
            .setDuration(140).withEndAction { if (!flyoutOpen) { hidePanel(); toolsMode = 0 } }.start()
        host.updateUi()
    }

    private fun closeFlyoutSoon() { handler.postDelayed({ closeFlyout() }, 260) }
}
