package com.inventory.scannerkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Màn hình "Hiệu ứng thanh dock": riêng biệt, ngang hàng với "Tùy chỉnh nút Scan" và "Tùy chỉnh giao diện".
 * Ba nhóm (Hàng trên, Hàng dưới, Nhóm Công cụ) có ba bộ tùy chỉnh dock độc lập; mỗi nhóm có nút LƯU VÀ ÁP DỤNG riêng
 * (chỉ ghi phần dock của nhóm đó, không đụng bố cục, kích thước, ảnh nút hay giao diện). Xem trước mô phỏng cập nhật ngay
 * khi chỉnh; chỉ khi bấm LƯU VÀ ÁP DỤNG thì bàn phím thật mới nhận.
 */
class DockActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var work: ScanLayout     // bản đang chỉnh (xem trước)
    private lateinit var saved: ScanLayout    // bản đã lưu (đang áp dụng cho bàn phím)
    private lateinit var baseStyle: PanelStyle
    private lateinit var sim: KbSimView
    private lateinit var scroll: StableScrollView
    private lateinit var areaBox: LinearLayout
    private var tab = 0

    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()
    private fun col(id: Int) = ContextCompat.getColor(this, id)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        baseStyle = ThemeStore.load(this).current()?.scan ?: PanelStyle()
        saved = ScanLayout.fromJson(prefs.scanLayoutJson)
        work = saved
        setContentView(buildUi())
        rebuildAreaBox()
        refreshPreview()
    }

    // ------------------------------------------------------------------ giao diện
    private fun buildUi(): View {
        val sv = StableScrollView(this).apply { setBackgroundColor(col(R.color.bg)); isFillViewport = true }
        scroll = sv
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
        sv.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(TextView(this).apply {
            text = "Hiệu ứng thanh dock"; textSize = 20f; setTextColor(col(R.color.text)); setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Nền kính và đèn rọi cho Hàng trên, Hàng dưới và Nhóm Công cụ. Mỗi nhóm có bộ tùy chỉnh riêng và nút LƯU VÀ ÁP DỤNG riêng. Chức năng các nút không đổi; tắt dock thì nhóm đó trở lại kiểu nút cũ."
            textSize = 12f; setTextColor(col(R.color.muted)); setPadding(0, dp(4), 0, dp(8))
        })

        val g = card(root, "TÙY CHỈNH THEO NHÓM")
        chips(g, listOf("HÀNG TRÊN", "HÀNG DƯỚI", "NHÓM CÔNG CỤ"), { tab }) { tab = it; rebuildAreaBox() }
        areaBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        g.addView(areaBox)

        root.addView(button("LƯU VÀ ÁP DỤNG CẢ BA NHÓM", false) { saveAll() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(16) })
        Fonts.apply(root)

        // Xem trước ghim phía trên, cố định chiều cao
        val pinned = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(col(R.color.bg)); setPadding(0, dp(6), 0, dp(6)) }
        pinned.addView(TextView(this).apply {
            text = "XEM TRƯỚC (mô phỏng, chưa áp dụng cho bàn phím cho tới khi bấm LƯU)"; textSize = 11f; setTextColor(col(R.color.accent))
            setTypeface(null, Typeface.BOLD); setPadding(dp(16), 0, dp(16), dp(4))
        })
        sim = KbSimView(this)
        pinned.addView(sim, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, KbSimView.previewFrameHeight(this)))

        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(col(R.color.bg)) }
        outer.addView(pinned, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        outer.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return outer
    }

    private fun card(parent: LinearLayout, title: String): LinearLayout {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.bg_card); setPadding(dp(16), dp(16), dp(16), dp(16)) }
        c.addView(TextView(this).apply {
            text = title; textSize = 12f; setTextColor(col(R.color.accent)); setTypeface(null, Typeface.BOLD); letterSpacing = 0.08f
        })
        parent.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        return c
    }

    private fun label(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text; textSize = 14f; setTextColor(col(R.color.text)); setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
    }

    private fun hint(parent: LinearLayout, t: String) = parent.addView(TextView(this).apply {
        text = t; textSize = 11f; setTextColor(col(R.color.muted)); setPadding(0, dp(10), 0, 0)
    })

    private fun button(text: String, primary: Boolean, click: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 14f; gravity = Gravity.CENTER; setTextColor(android.graphics.Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        setBackgroundResource(if (primary) R.drawable.bg_btn_primary else R.drawable.bg_btn_secondary)
        isClickable = true; setOnClickListener { click() }
    }

    private fun chips(parent: LinearLayout, names: List<String>, current: () -> Int, onPick: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
        val views = ArrayList<TextView>()
        names.forEachIndexed { i, n ->
            val t = TextView(this).apply {
                text = n; textSize = if (names.size >= 5) 11f else 12f; gravity = Gravity.CENTER; setTextColor(col(R.color.text))
                maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_toggle); isClickable = true; isSelected = i == current()
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener { views.forEachIndexed { k, v -> v.isSelected = k == i }; onPick(i) }
            }
            views.add(t)
            row.addView(t, LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        parent.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun seekRow(parent: LinearLayout, title: String, min: Int, max: Int, current: () -> Int, unit: String, onChange: (Int) -> Unit) {
        val tv = TextView(this).apply { textSize = 14f; setTextColor(col(R.color.text)); setTypeface(null, Typeface.BOLD) }
        fun show(v: Int) { tv.text = "$title: $v$unit" }
        show(current())
        parent.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        val sr = SeekRow(this, min, max, current()) { v -> show(v); onChange(v) }
        parent.addView(sr.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
    }

    private fun switchRow(parent: LinearLayout, title: String, desc: String, get: () -> Boolean, set: (Boolean) -> Unit) {
        parent.addView(UiKit.switchRow(this, title, desc, get, set),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    // ------------------------------------------------------------------ dữ liệu
    private fun dock(a: Int) = work.styleOf(a).dock

    private fun isDirty(a: Int) = work.styleOf(a).dock != saved.styleOf(a).dock

    private fun edit(a: Int, f: (DockStyle) -> DockStyle) {
        work = work.withStyle(a, work.styleOf(a).copy(dock = f(work.styleOf(a).dock)))
        refreshPreview()
        refreshState()
    }

    private lateinit var tvState: TextView

    private fun refreshState() {
        if (!::tvState.isInitialized) return
        val dirty = isDirty(tab)
        tvState.text = if (dirty) "● Có thay đổi chưa lưu ở ${ScanLayout.AREA_NAMES[tab]}" else "✓ Đã lưu và đang áp dụng cho bàn phím"
        tvState.setTextColor(col(if (dirty) R.color.accent else R.color.muted))
    }

    private fun refreshPreview() { sim.showScan(work, baseStyle, null, true) }

    /** Ghi riêng phần dock của một nhóm: đọc lại bố cục mới nhất rồi chỉ thay dock, nên không ảnh hưởng bố cục, kích thước, ảnh nút. */
    private fun save(a: Int) {
        val fresh = ScanLayout.fromJson(prefs.scanLayoutJson)
        val out = fresh.withStyle(a, fresh.styleOf(a).copy(dock = work.styleOf(a).dock))
        prefs.scanLayoutJson = out.toJson()
        saved = saved.withStyle(a, saved.styleOf(a).copy(dock = work.styleOf(a).dock))
    }

    private fun saveOne(a: Int) {
        save(a)
        refreshState()
        Toast.makeText(this, "Đã lưu và áp dụng dock cho ${ScanLayout.AREA_NAMES[a]}.", Toast.LENGTH_SHORT).show()
    }

    private fun saveAll() {
        for (a in 0..2) if (isDirty(a)) save(a)
        refreshState()
        Toast.makeText(this, "Đã lưu và áp dụng dock cho cả ba nhóm.", Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------------ tùy chỉnh của một nhóm
    private fun rebuildAreaBox() {
        scroll.keepScroll {
            areaBox.removeAllViews()
            buildArea(areaBox, tab)
            Fonts.apply(areaBox)
        }
    }

    private fun rebuildLater() { areaBox.post { rebuildAreaBox() } }

    private fun buildArea(g: LinearLayout, a: Int) {
        g.addView(TextView(this).apply {
            text = when (a) {
                ScanLayout.AREA_TOP -> "Hàng nút phía trên: hiện ở mọi chế độ (Quét, Gõ phím, Clipboard)."
                ScanLayout.AREA_BOTTOM -> "Hàng nút phía dưới: nằm dưới khung camera ở bảng Quét."
                else -> "Nhóm Công cụ: bảng nổi phía trên bàn phím, mở khi bấm nút Công cụ."
            }
            textSize = 12f; setTextColor(col(R.color.accent)); setPadding(0, dp(10), 0, 0)
        })
        tvState = TextView(this).apply { textSize = 12f; setTypeface(null, Typeface.BOLD); setPadding(0, dp(6), 0, 0) }
        g.addView(tvState)
        refreshState()

        switchRow(g, "Bật thanh dock cho nhóm này", "Nền kính, đèn rọi sáng ở nút đang bật hoặc đang chọn. Tắt thì nhóm này dùng lại kiểu nút cũ.", { dock(a).enabled }) { on ->
            edit(a) { it.copy(enabled = on) }
            rebuildLater()
        }
        if (dock(a).enabled) {
            label(g, "HÌNH DẠNG VÀ NHÃN")
            hint(g, "Hình dạng thanh")
            chips(g, listOf("Viên thuốc", "Bo vừa", "Vuông"), { dock(a).shape }) { i -> edit(a) { it.copy(shape = i) } }
            hint(g, "Cạnh phát sáng")
            chips(g, listOf("Trên", "Dưới"), { dock(a).edge }) { i -> edit(a) { it.copy(edge = i) } }
            hint(g, "Nhãn dưới biểu tượng")
            chips(g, listOf("Luôn hiện", "Nút đang sáng", "Ẩn"), { dock(a).labels }) { i -> edit(a) { it.copy(labels = i) } }
            seekRow(g, "Độ đậm lớp kính", 0, 100, { dock(a).glass }, "%") { v -> edit(a) { it.copy(glass = v) } }

            label(g, "HIỆU ỨNG CHUYỂN ĐỘNG")
            hint(g, "Hiệu ứng ánh sáng")
            chips(g, listOf("Tắt rồi sáng", "Trượt"), { dock(a).lightFx }) { i -> edit(a) { it.copy(lightFx = i) } }
            hint(g, "Hiệu ứng đổi biểu tượng")
            chips(g, listOf("Mờ nhẹ", "Trượt lên", "Không"), { dock(a).iconFx }) { i -> edit(a) { it.copy(iconFx = i) } }
            hint(g, "Đường cong của đèn (kiểu Trượt); Tức thì tắt mọi chuyển động")
            chips(g, listOf("Nảy", "Êm", "Tức thì"), { dock(a).motion }) { i -> edit(a) { it.copy(motion = i) } }
            seekRow(g, "Thời gian đèn chuyển", 150, 1500, { dock(a).durationMs }, " ms") { v -> edit(a) { it.copy(durationMs = v) } }

            label(g, "THÀNH PHẦN ÁNH SÁNG")
            switchRow(g, "Vệt sáng", "Vạch sáng mảnh ở mép thanh.", { dock(a).beam }) { on -> edit(a) { it.copy(beam = on) } }
            switchRow(g, "Chùm sáng", "Chùm sáng loe dần vào trong thanh.", { dock(a).cone }) { on -> edit(a) { it.copy(cone = on) } }
            switchRow(g, "Quầng sàn", "Quầng sáng mềm ở đáy chùm sáng.", { dock(a).floor }) { on -> edit(a) { it.copy(floor = on) } }
            seekRow(g, "Cường độ ánh sáng", 0, 100, { dock(a).intensity }, "%") { v -> edit(a) { it.copy(intensity = v) } }
            switchRow(g, "Màu đèn theo giao diện", "Dùng màu nhấn của giao diện đang dùng. Tắt để chọn màu riêng cho nhóm này.", { dock(a).accentAuto }) { on ->
                edit(a) { it.copy(accentAuto = on) }
                rebuildLater()
            }
            if (!dock(a).accentAuto) {
                g.addView(UiKit.colorRow(this, "Màu đèn riêng", false, { dock(a).accent }) { c -> edit(a) { it.copy(accent = c) } },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
            }

            label(g, "KHI CHẠM")
            switchRow(g, "Sáng theo ngón tay", "Ánh sáng nhẹ đi theo ngón tay khi chạm vào thanh.", { dock(a).touchGlow }) { on -> edit(a) { it.copy(touchGlow = on) } }
            switchRow(g, "Nút vừa chạm sáng thoáng", "Cả nút hành động (Xóa, Enter, Cài đặt...) cũng sáng thoáng khi chạm.", { dock(a).touchLight }) { on -> edit(a) { it.copy(touchLight = on) } }
        }

        g.addView(button("LƯU VÀ ÁP DỤNG ${ScanLayout.AREA_NAMES[a].uppercase()}", true) { saveOne(a) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(18) })
        g.addView(button("HỦY THAY ĐỔI CHƯA LƯU", false) {
            work = work.withStyle(a, work.styleOf(a).copy(dock = saved.styleOf(a).dock))
            refreshPreview()
            rebuildAreaBox()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)).apply { topMargin = dp(8) })
        g.addView(button("ĐẶT LẠI DOCK NHÓM NÀY VỀ MẶC ĐỊNH", false) {
            edit(a) { DockStyle.forArea(a) }
            rebuildAreaBox()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)).apply { topMargin = dp(8) })
    }

    // ------------------------------------------------------------------ thoát
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if ((0..2).none { isDirty(it) }) { super.onBackPressed(); return }
        AlertDialog.Builder(this)
            .setTitle("Lưu thay đổi dock?")
            .setMessage("Có thay đổi dock chưa lưu. Bấm LƯU để áp dụng cho bàn phím, hoặc BỎ để thoát mà không đổi gì.")
            .setNegativeButton("Bỏ") { _, _ -> finish() }
            .setNeutralButton("Ở lại", null)
            .setPositiveButton("Lưu") { _, _ -> saveAll(); finish() }
            .show()
    }
}
