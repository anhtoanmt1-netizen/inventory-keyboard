package com.inventory.scannerkeyboard

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Thanh dock có đèn rọi cho MỘT khu vực nút (hàng trên, hàng dưới hoặc nhóm Công cụ).
 * Mỗi khu vực có bộ thông số dock riêng, lưu cùng [AreaStyle] nên tự đi theo bố cục, Xuất / Nhập và "Đặt lại".
 *
 * Dock chỉ là LỚP PHỦ: nền kính, đèn rọi, nhãn và màu biểu tượng. Các nút vẫn là những ImageView cũ với đúng thao tác cũ
 * (chạm, giữ lâu, giữ để lặp phím Xóa...), nên tắt dock ở một khu vực là khu vực đó trở lại đúng kiểu nút cũ.
 */
data class DockStyle(
    val enabled: Boolean = false,             // bật dock cho khu vực này (MẶC ĐỊNH TẮT: giữ kiểu nút cũ cho tới khi bật trong Tùy chọn nhà phát triển)
    val edge: Int = EDGE_TOP,                 // cạnh phát sáng: trên / dưới
    val shape: Int = SHAPE_ROUNDED,           // hình dạng thanh: viên thuốc / bo vừa / vuông
    val labels: Int = LABELS_ACTIVE,          // nhãn dưới biểu tượng: luôn hiện / chỉ nút đang sáng / ẩn
    val iconFx: Int = ICON_SOFT,              // hiệu ứng khi biểu tượng đổi trạng thái
    val lightFx: Int = LIGHT_FADE,            // đèn: tắt rồi sáng ở nút mới / một đèn trượt qua
    val motion: Int = MOTION_SPRING,          // đường cong của đèn trượt: nảy / êm / tức thì
    val durationMs: Int = 600,                // thời gian đèn mới sáng lên hoặc đèn trượt (150..1500)
    val beam: Boolean = true,                 // vệt sáng ở mép
    val cone: Boolean = true,                 // chùm sáng
    val floor: Boolean = true,                // quầng sáng ở đáy
    val intensity: Int = 100,                 // cường độ ánh sáng 0..100 (%)
    val accentAuto: Boolean = true,           // màu đèn theo màu nhấn của giao diện đang dùng
    val accent: Int = 0xFFFFB340.toInt(),     // màu đèn riêng (khi accentAuto = false)
    val touchGlow: Boolean = true,            // ánh sáng nhẹ đi theo ngón tay
    val touchLight: Boolean = true,           // nút vừa chạm sáng thoáng (kể cả nút hành động như Xóa, Enter)
    val glass: Int = 100                      // độ đậm của lớp kính 0..100 (%)
) {
    fun toJson(): JSONObject = JSONObject()
        .put("on", enabled).put("edge", edge).put("shape", shape).put("labels", labels)
        .put("iconFx", iconFx).put("lightFx", lightFx).put("motion", motion).put("dur", durationMs)
        .put("beam", beam).put("cone", cone).put("floor", floor).put("int", intensity)
        .put("accAuto", accentAuto).put("acc", accent)
        .put("glow", touchGlow).put("pulse", touchLight).put("glass", glass)

    companion object {
        const val EDGE_TOP = 0
        const val EDGE_BOTTOM = 1

        const val SHAPE_PILL = 0
        const val SHAPE_ROUNDED = 1
        const val SHAPE_SQUARE = 2

        const val LABELS_ALWAYS = 0
        const val LABELS_ACTIVE = 1
        const val LABELS_NONE = 2

        const val ICON_SOFT = 0
        const val ICON_LIFT = 1
        const val ICON_NONE = 2

        const val LIGHT_FADE = 0
        const val LIGHT_SLIDE = 1

        const val MOTION_SPRING = 0
        const val MOTION_SMOOTH = 1
        const val MOTION_INSTANT = 2

        /** Mặc định theo khu vực (0 hàng trên, 1 hàng dưới, 2 nhóm Công cụ): hàng dưới phát sáng từ cạnh dưới, hai nhóm còn lại từ cạnh trên. */
        fun forArea(area: Int) = DockStyle(edge = if (area == 1) EDGE_BOTTOM else EDGE_TOP)

        fun fromJson(o: JSONObject?, d: DockStyle): DockStyle {
            if (o == null) return d
            return DockStyle(
                enabled = o.optBoolean("on", d.enabled),
                edge = o.optInt("edge", d.edge).coerceIn(0, 1),
                shape = o.optInt("shape", d.shape).coerceIn(0, 2),
                labels = o.optInt("labels", d.labels).coerceIn(0, 2),
                iconFx = o.optInt("iconFx", d.iconFx).coerceIn(0, 2),
                lightFx = o.optInt("lightFx", d.lightFx).coerceIn(0, 1),
                motion = o.optInt("motion", d.motion).coerceIn(0, 2),
                durationMs = o.optInt("dur", d.durationMs).coerceIn(150, 1500),
                beam = o.optBoolean("beam", d.beam),
                cone = o.optBoolean("cone", d.cone),
                floor = o.optBoolean("floor", d.floor),
                intensity = o.optInt("int", d.intensity).coerceIn(0, 100),
                accentAuto = o.optBoolean("accAuto", d.accentAuto),
                accent = o.optInt("acc", d.accent),
                touchGlow = o.optBoolean("glow", d.touchGlow),
                touchLight = o.optBoolean("pulse", d.touchLight),
                glass = o.optInt("glass", d.glass).coerceIn(0, 100)
            )
        }
    }
}

/** Bộ màu của dock, suy ra từ giao diện đang dùng (màu phím, màu nhấn, màu chữ, màu biểu tượng) nên luôn hợp với giao diện. */
class DockColors(
    val accent: Int,       // màu đèn và màu biểu tượng đang sáng
    val fg: Int,           // màu chữ nhãn của nút đang sáng
    val muted: Int,        // màu biểu tượng và nhãn của nút chưa sáng
    val glassFill: Int,    // màu nền kính
    val glassBorder: Int,  // màu viền kính
    val highlight: Int,    // ánh sáng nhẹ ở mép trên của kính
    val hover: Int,        // ánh sáng đi theo ngón tay
    val ripple: Int        // màu gợn sóng khi chạm
)

object DockLook {
    private val OPAQUE = 0xFF000000.toInt()

    fun withA(c: Int, a: Float): Int =
        Color.argb((Color.alpha(c) * a.coerceIn(0f, 1f)).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun m(x: Int, y: Int): Int = (x + (y - x) * k).toInt()
        return Color.argb(m(Color.alpha(a), Color.alpha(b)), m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
    }

    fun isLight(c: Int): Boolean =
        (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f > 0.62f

    fun colors(st: PanelStyle, ds: DockStyle): DockColors {
        val light = isLight(st.keyColor or OPAQUE)
        val g = ds.glass / 100f
        val accent = (if (ds.accentAuto) st.accentColor else ds.accent) or OPAQUE
        val fill = withA(st.keyColor or OPAQUE, 0.62f * g)
        val border = if (st.borderDp > 0) withA(st.borderColor, g) else withA(if (light) 0x2E000000 else 0x30FFFFFF, g)
        val highlight = if (light) withA(0xFFFFFFFF.toInt(), 0.7f * g) else withA(0x2EFFFFFF, g)
        val hover = if (light) withA(0x16000000, 1f) else withA(0x1CFFFFFF, 1f)
        return DockColors(
            accent = accent,
            fg = st.textColor or OPAQUE,
            muted = withA(st.iconColor or OPAQUE, 0.74f),
            glassFill = fill,
            glassBorder = border,
            highlight = highlight,
            hover = hover,
            ripple = if (light) 0x22000000 else 0x22FFFFFF
        )
    }
}

/**
 * Các hàm vẽ dùng chung cho bàn phím thật ([DockDrawable]) và khung xem trước ([KbSimView], hướng dẫn nhanh),
 * nên hình dạng kính, đèn rọi và nhãn giống nhau tuyệt đối giữa xem trước và bàn phím thật.
 */
object DockPaint {
    private val tmpR = RectF()

    fun radiusFor(shape: Int, h: Float, d: Float): Float = when (shape) {
        DockStyle.SHAPE_PILL -> h / 2f
        DockStyle.SHAPE_SQUARE -> min(8f * d, h / 2f)
        else -> min(20f * d, h / 2f)
    }

    /** Bề rộng nguồn sáng (vệt sáng) và đáy chùm sáng theo bề rộng một nút. */
    fun beamWidth(itemW: Float, d: Float): Float = min(44f * d, itemW * 0.7f)
    fun coneWidth(itemW: Float, d: Float): Float = (itemW * 1.6f).coerceIn(72f * d, 140f * d)

    /** Nền kính: màu nền, ánh sáng nhẹ ở mép trên và viền mảnh. */
    fun glass(c: Canvas, p: Paint, r: RectF, radius: Float, col: DockColors, d: Float) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = col.glassFill
        c.drawRoundRect(r, radius, radius, p)
        val hh = min(r.height() * 0.55f, 26f * d)
        if (hh > 1f) {
            p.shader = LinearGradient(
                0f, r.top, 0f, r.top + hh,
                col.highlight, DockLook.withA(col.highlight, 0f), Shader.TileMode.CLAMP
            )
            c.drawRoundRect(r, radius, radius, p)
            p.shader = null
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, d)
        p.color = col.glassBorder
        val h = p.strokeWidth / 2f
        tmpR.set(r.left + h, r.top + h, r.right - h, r.bottom - h)
        c.drawRoundRect(tmpR, max(0f, radius - h), max(0f, radius - h), p)
        p.style = Paint.Style.FILL
    }

    /** Quầng sáng mềm hình elip (thay cho hiệu ứng nhòe, chạy tốt trên mọi đời máy). */
    fun softEllipse(c: Canvas, p: Paint, cx: Float, cy: Float, rx: Float, ry: Float, color: Int, alpha: Float) {
        if (rx <= 0.5f || ry <= 0.5f || alpha <= 0.004f) return
        c.save()
        c.translate(cx, cy)
        c.scale(1f, ry / rx)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            0f, 0f, rx,
            intArrayOf(DockLook.withA(color, alpha), DockLook.withA(color, 0f)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(0f, 0f, rx, p)
        p.shader = null
        c.restore()
    }

    /**
     * Một đèn rọi: vệt sáng ở mép, chùm sáng loe dần vào trong và quầng sáng ở đáy.
     * [cx] là tâm ngang của đèn, [bar] là thanh kính (đèn chiếu từ cạnh trên hoặc dưới của thanh vào trong),
     * [alpha] là độ sáng (0..1), [k] là mức bung của đèn (0 thu nhỏ, 1 bung đủ; dùng cho kiểu "tắt rồi sáng").
     * Cần clip về hình thanh kính trước khi gọi.
     */
    fun light(
        c: Canvas, p: Paint, tmp: Path, cx: Float, bar: RectF, bottom: Boolean, itemW: Float,
        color: Int, alpha: Float, k: Float, beam: Boolean, cone: Boolean, floor: Boolean, d: Float
    ) {
        if (alpha <= 0.004f || (!beam && !cone && !floor)) return
        val depth = bar.height()
        val bw = beamWidth(itemW, d)
        val cw = coneWidth(itemW, d)
        val kk = k.coerceIn(0f, 1f)
        val coneX = 0.55f + 0.45f * kk
        val coneY = 0.4f + 0.6f * kk
        val beamK = 0.3f + 0.7f * kk
        val floorK = 0.5f + 0.5f * kk
        c.save()
        c.translate(cx, if (bottom) bar.bottom else bar.top)
        if (bottom) c.scale(1f, -1f)          // lật để đèn luôn chiếu vào trong thanh
        p.style = Paint.Style.FILL
        if (cone) {
            val h = depth * coneY
            val topHalf = bw / 2f * coneX
            val botHalf = cw / 2f * coneX
            tmp.reset()
            tmp.moveTo(-topHalf, 0f)
            tmp.lineTo(topHalf, 0f)
            tmp.lineTo(botHalf, h)
            tmp.lineTo(-botHalf, h)
            tmp.close()
            p.shader = LinearGradient(
                0f, 0f, 0f, max(1f, h),
                intArrayOf(DockLook.withA(color, 0.46f * alpha), DockLook.withA(color, 0f)),
                floatArrayOf(0f, 0.94f), Shader.TileMode.CLAMP
            )
            c.drawPath(tmp, p)
            p.shader = null
        }
        if (floor) softEllipse(c, p, 0f, depth, 54f * d * floorK, 22f * d * floorK, color, 0.38f * alpha)
        if (beam) {
            val w = bw * beamK
            softEllipse(c, p, 0f, 1.5f * d, w / 2f + 14f * d, 11f * d, color, 0.6f * alpha)
            p.style = Paint.Style.FILL
            p.shader = null
            p.color = DockLook.withA(color, alpha)
            tmpR.set(-w / 2f, 0f, w / 2f, 3f * d)
            c.drawRoundRect(tmpR, 1.5f * d, 1.5f * d, p)
        }
        c.restore()
    }

    /** Nhãn một dòng căn giữa tại ([cx], [cy]); quá rộng thì thu nhỏ chữ rồi mới cắt bớt. */
    fun label(
        c: Canvas, p: Paint, text: String, cx: Float, cy: Float, size: Float, color: Int,
        tf: android.graphics.Typeface?, maxW: Float
    ) {
        if (text.isEmpty() || maxW <= 4f) return
        p.shader = null
        p.style = Paint.Style.FILL
        if (tf != null) p.typeface = tf
        p.textAlign = Paint.Align.CENTER
        p.color = color
        var sz = size
        p.textSize = sz
        var t = text
        if (p.measureText(t) > maxW) {
            sz = size * 0.8f
            p.textSize = sz
            if (p.measureText(t) > maxW) t = TextUtils.ellipsize(t, TextPaint(p), maxW, TextUtils.TruncateAt.END).toString()
        }
        val fm = p.fontMetrics
        c.drawText(t, cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }
}

private fun dockEaseOut(t: Float): Float { val u = 1f - t; return 1f - u * u * u }
private fun dockEaseInOut(t: Float): Float = t * t * (3f - 2f * t)

/**
 * Lớp dock có hoạt ảnh, đặt làm NỀN của một khu vực nút (nằm phía sau các nút nên không chặn cảm ứng, không đổi bố cục).
 *  - Kính + đèn rọi (vệt sáng, chùm sáng, quầng đáy) ở mọi nút đang bật / đang chọn (nút có isSelected = true).
 *  - Kiểu "tắt rồi sáng": đèn cũ tắt dần rồi đèn ở nút mới sáng lên và bung ra; kiểu "trượt": một đèn trượt sang nút mới.
 *  - Biểu tượng đổi màu từ xám sang màu nhấn, có quầng sáng; nhãn hiện dưới biểu tượng theo cài đặt.
 *  - Ánh sáng nhẹ đi theo ngón tay, nút vừa chạm sáng thoáng.
 * Khi không có gì đang chuyển động thì không lên lịch vẽ lại nên không tốn pin.
 */
class DockDrawable(private val host: View) : Drawable() {

    private class Item(val v: View) {
        var lit = 0f               // mức sáng hiện tại 0..1
        var from = 0f
        var to = 0f
        var t0 = 0L
        var dur = 0L
        var delay = 0L
        var want = false           // đích: sáng hay tắt
        var since = 0L             // lúc bắt đầu muốn sáng (chọn đèn chính cho kiểu trượt)
        var touching = false
        var label = ""
        var custom = false         // nút dùng ảnh PNG riêng: giữ nguyên ảnh, không đổi màu / không nhãn
    }

    private class Row(val items: List<Item>) {
        val bar = RectF()
        var hasBar = false
        var radius = 0f
        var x = Float.NaN          // kiểu trượt: tâm ngang hiện tại của đèn
        var a = 0f                 // kiểu trượt: độ sáng hiện tại
        var pos: Item? = null      // kiểu trượt: nút mà đèn đang nằm ở
        var mFrom = Float.NaN
        var mT0 = 0L
        var aFrom = 0f
        var aTo = 0f
        var aT0 = 0L
    }

    private val d = host.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmpR = RectF()
    private val clip = Path()
    private val tmpPath = Path()

    private var ds = DockStyle()
    private var panel = PanelStyle()
    private var cols = DockLook.colors(panel, ds)
    private var fillHost = false
    private var gapDp = 4
    private var animScale = 1f
    private var rows: List<Row> = emptyList()

    private var glowX = 0f
    private var glowY = 0f
    private var glowA = 0f
    private var glowTarget = 0f
    private var glowT = 0L

    private var running = false
    private val frame = Runnable { step() }

    // ------------------------------------------------------------------ cấu hình
    /** [fill] = true: thanh kính phủ kín cả khu vực (nhóm Công cụ). [rowGapDp] là khoảng cách giữa các hàng nút. */
    fun configure(style: DockStyle, panelStyle: PanelStyle, fill: Boolean, rowGapDp: Int) {
        ds = style
        panel = panelStyle
        cols = DockLook.colors(panelStyle, style)
        fillHost = fill
        gapDp = rowGapDp
        animScale = try {
            Settings.Global.getFloat(host.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Throwable) { 1f }
        invalidateSelf()
    }

    /** Đặt các hàng nút của khu vực (mỗi danh sách con là một hàng), nhãn từng nút và các nút dùng ảnh riêng. */
    fun setRows(groups: List<List<View>>, labels: Map<View, String>, custom: Set<View>) {
        host.removeCallbacks(frame)
        running = false
        rows = groups.filter { it.isNotEmpty() }.map { g ->
            Row(g.map { v ->
                val item = Item(v)
                item.label = labels[v] ?: ""
                item.custom = custom.contains(v)
                item.want = v.isSelected
                item.lit = if (item.want) 1f else 0f
                item.from = item.lit
                item.to = item.lit
                item
            })
        }
        for (row in rows) {
            val prim = primary(row)
            row.pos = prim
            row.a = if (prim != null) 1f else 0f
            row.aFrom = row.a
            row.aTo = row.a
        }
        for (row in rows) for (item in row.items) applyItem(item)
        invalidateSelf()
    }

    fun owns(v: View): Boolean {
        var p: View? = v
        while (p != null) {
            if (p === host) return true
            p = p.parent as? View
        }
        return false
    }

    fun release() {
        host.removeCallbacks(frame)
        running = false
        rows = emptyList()
    }

    // ------------------------------------------------------------------ trạng thái
    private fun instant(): Boolean = ds.motion == DockStyle.MOTION_INSTANT || animScale <= 0f
    private fun durMs(): Float = ds.durationMs * (if (animScale > 0f) animScale else 1f)

    private fun moveInterp(): Interpolator =
        if (ds.motion == DockStyle.MOTION_SPRING) OvershootInterpolator(1.4f) else DecelerateInterpolator(2f)

    private fun primary(row: Row): Item? = row.items.filter { it.want }.maxByOrNull { it.since }

    private fun findItem(v: View): Item? {
        for (row in rows) for (item in row.items) if (item.v === v) return item
        return null
    }

    private fun retarget(item: Item, now: Long) {
        val target = if (item.want) 1f else 0f
        item.from = item.lit
        item.to = target
        item.t0 = now
        if (instant()) { item.dur = 0L; item.delay = 0L; return }
        val din = durMs()
        if (target > item.from) {
            // nút vừa chạm (chưa được bật) sáng ngay; nút được bật thì đợi đèn cũ mờ bớt rồi mới sáng
            val quick = item.touching && !item.v.isSelected
            item.dur = (if (quick) din * 0.5f else din).toLong()
            item.delay = if (quick || ds.lightFx == DockStyle.LIGHT_SLIDE) 0L else (din * 0.35f).toLong()
        } else {
            item.dur = (din * 0.5f).toLong()
            item.delay = 0L
        }
    }

    /** Đọc lại trạng thái isSelected của các nút: nút nào đổi thì bắt đầu chuyển. Gọi sau mỗi lần cập nhật giao diện nút. */
    fun sync() {
        val now = SystemClock.uptimeMillis()
        var changed = false
        for (row in rows) for (item in row.items) {
            val w = item.v.isSelected || (ds.touchLight && item.touching)
            if (w != item.want) {
                item.want = w
                if (w) item.since = now
                retarget(item, now)
                changed = true
            }
        }
        if (changed) kick()
    }

    private fun syncIfNeeded() {
        for (row in rows) for (item in row.items) {
            if (item.v.isSelected != item.want && !item.touching) { sync(); return }
        }
    }

    // ------------------------------------------------------------------ chạm
    fun touch(v: View, x: Float, y: Float, down: Boolean) {
        val item = findItem(v) ?: return
        item.touching = down
        if (down) {
            if (ds.touchGlow) { setGlow(v, x, y); setGlowTarget(1f) }
        } else setGlowTarget(0f)
        sync()
        kick()
    }

    fun moveTouch(v: View, x: Float, y: Float) {
        if (ds.touchGlow && glowTarget > 0f) { setGlow(v, x, y); kick() }
    }

    private fun setGlow(v: View, x: Float, y: Float) {
        if (rectIn(v, tmpR)) { glowX = tmpR.left + x; glowY = tmpR.top + y }
    }

    private fun setGlowTarget(t: Float) {
        if (glowTarget != t) { glowTarget = t; glowT = SystemClock.uptimeMillis() }
    }

    // ------------------------------------------------------------------ hoạt ảnh
    private fun kick() {
        if (running) return
        running = true
        host.postOnAnimation(frame)
    }

    private fun step() {
        running = false
        val busy = advance(SystemClock.uptimeMillis())
        invalidateSelf()
        if (busy && host.isAttachedToWindow) kick()
    }

    private fun stepItem(item: Item, now: Long): Boolean {
        val total = item.delay + item.dur
        val el = now - item.t0
        if (item.dur <= 0L || el >= total) { item.lit = item.to; return false }
        val t = ((el - item.delay).toFloat() / item.dur.toFloat()).coerceIn(0f, 1f)
        val e = if (item.to > item.from) dockEaseOut(t) else dockEaseInOut(t)
        item.lit = item.from + (item.to - item.from) * e
        return true
    }

    private fun stepSlide(row: Row, now: Long): Boolean {
        var busy = false
        val prim = primary(row)
        if (prim != null && prim !== row.pos) { row.mFrom = row.x; row.pos = prim; row.mT0 = now }
        val wantA = if (prim != null) 1f else 0f
        if (wantA != row.aTo) { row.aFrom = row.a; row.aTo = wantA; row.aT0 = now }
        val inst = instant()
        val pos = row.pos
        if (pos != null && rectIn(pos.v, tmpR)) {
            val tx = tmpR.centerX()
            if (inst || row.mFrom.isNaN()) {
                row.x = tx
                row.mFrom = tx
            } else {
                val t = ((now - row.mT0).toFloat() / max(1f, durMs())).coerceIn(0f, 1f)
                row.x = row.mFrom + (tx - row.mFrom) * moveInterp().getInterpolation(t)
                if (t < 1f) busy = true
            }
        }
        val rising = row.aTo > row.aFrom
        val ad = if (inst) 1f else max(1f, durMs() * (if (rising) 0.6f else 0.5f))
        val ta = ((now - row.aT0).toFloat() / ad).coerceIn(0f, 1f)
        row.a = row.aFrom + (row.aTo - row.aFrom) * (if (rising) dockEaseOut(ta) else dockEaseInOut(ta))
        if (ta < 1f) busy = true
        return busy
    }

    private fun advance(now: Long): Boolean {
        var busy = false
        val slide = ds.lightFx == DockStyle.LIGHT_SLIDE
        for (row in rows) {
            for (item in row.items) {
                if (item.lit != item.to || now < item.t0 + item.delay + item.dur) {
                    if (stepItem(item, now)) busy = true
                    applyItem(item)
                }
            }
            if (slide && stepSlide(row, now)) busy = true
        }
        if (glowA != glowTarget) {
            val dt = (now - glowT).coerceAtLeast(0L)
            glowT = now
            val rate = dt / (if (glowTarget > glowA) 120f else 280f)
            glowA = if (glowTarget > glowA) min(glowTarget, glowA + rate) else max(glowTarget, glowA - rate)
            if (glowA != glowTarget) busy = true
        }
        return busy
    }

    // ------------------------------------------------------------------ áp màu / vị trí lên nút
    private fun labelPx(): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8.5f * panel.fontScale / 100f, host.resources.displayMetrics)

    private fun labelShift(): Float = (labelPx() + 2f * d) / 2f

    private fun labelProgress(on: Float): Float = when (ds.labels) {
        DockStyle.LABELS_ALWAYS -> 1f
        DockStyle.LABELS_ACTIVE -> on
        else -> 0f
    }

    /** Biểu tượng chuyển từ màu xám sang màu nhấn theo mức sáng; có nhãn thì biểu tượng nhích lên nhường chỗ cho nhãn. */
    private fun applyItem(item: Item) {
        if (item.custom) return
        val v = item.v
        val on = item.lit
        val fx = ds.iconFx
        val eff = if (fx == DockStyle.ICON_NONE) (if (on > 0.5f) 1f else 0f) else on
        val color = DockLook.mix(cols.muted, cols.accent, eff)
        if (v is ImageView) {
            v.imageTintList = ColorStateList.valueOf(color)
            var ty = -d * eff - labelShift() * labelProgress(on)
            if (fx == DockStyle.ICON_LIFT) ty -= 4f * d * sin(PI * on).toFloat()
            v.translationY = ty
        } else if (v is TextView) {
            v.setTextColor(color)
        }
    }

    // ------------------------------------------------------------------ vị trí nút trong hệ tọa độ của khu vực
    /** Vị trí nút [v] trong hệ tọa độ của khu vực (tính cả dịch ngang của hàng và cuộn ngang); không tính độ nhích riêng của nút. */
    private fun rectIn(v: View, out: RectF): Boolean {
        if (v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0 || !v.isAttachedToWindow) return false
        var x = 0f
        var y = 0f
        var n: View = v
        var first = true
        while (true) {
            x += n.left
            y += n.top
            if (!first) { x += n.translationX; y += n.translationY }
            first = false
            val par = n.parent as? View ?: return false
            x -= par.scrollX
            y -= par.scrollY
            if (par === host) break
            n = par
        }
        out.set(x, y, x + v.width, y + v.height)
        return true
    }

    private fun layoutBars() {
        val b = bounds
        val padH = 5f * d
        val gapV = max(0f, min(3f, gapDp / 2f - 0.5f)) * d
        for (row in rows) {
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var bt = -Float.MAX_VALUE
            var any = false
            for (item in row.items) if (rectIn(item.v, tmpR)) {
                any = true
                l = min(l, tmpR.left)
                t = min(t, tmpR.top)
                r = max(r, tmpR.right)
                bt = max(bt, tmpR.bottom)
            }
            row.hasBar = any
            if (!any) continue
            if (fillHost) {
                row.bar.set(b.left + 0.5f * d, b.top + 0.5f * d, b.right - 0.5f * d, b.bottom - 0.5f * d)
            } else {
                row.bar.set(
                    max(b.left + d, l - padH), max(b.top.toFloat(), t - gapV),
                    min(b.right - d, r + padH), min(b.bottom.toFloat(), bt + gapV)
                )
            }
            row.radius = DockPaint.radiusFor(ds.shape, row.bar.height(), d)
        }
    }

    // ------------------------------------------------------------------ vẽ
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty || rows.isEmpty()) return
        syncIfNeeded()
        layoutBars()

        clip.reset()
        var filled = false
        for (row in rows) {
            if (!row.hasBar) continue
            if (fillHost) { if (filled) continue; filled = true }
            DockPaint.glass(canvas, paint, row.bar, row.radius, cols, d)
            clip.addRoundRect(row.bar, row.radius, row.radius, Path.Direction.CW)
        }
        if (!filled && rows.none { it.hasBar }) return

        canvas.save()
        canvas.clipPath(clip)
        drawGlow(canvas)
        for (row in rows) if (row.hasBar) drawLights(canvas, row)
        canvas.restore()

        for (row in rows) if (row.hasBar) drawDecor(canvas, row)
    }

    private fun drawGlow(canvas: Canvas) {
        if (!ds.touchGlow || glowA <= 0.01f) return
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            glowX, glowY, 90f * d,
            intArrayOf(DockLook.withA(cols.hover, glowA), DockLook.withA(cols.hover, 0f)),
            floatArrayOf(0f, 0.75f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), paint)
        paint.shader = null
    }

    private fun drawLights(canvas: Canvas, row: Row) {
        val inten = ds.intensity / 100f
        if (inten <= 0f) return
        val bottom = ds.edge == DockStyle.EDGE_BOTTOM
        if (ds.lightFx == DockStyle.LIGHT_SLIDE) {
            val pos = row.pos ?: return
            if (row.a <= 0.004f || !rectIn(pos.v, tmpR)) return
            val cx = if (row.x.isNaN()) tmpR.centerX() else row.x
            DockPaint.light(
                canvas, paint, tmpPath, cx, row.bar, bottom, tmpR.width(),
                cols.accent, row.a * inten, 1f, ds.beam, ds.cone, ds.floor, d
            )
        } else {
            for (item in row.items) {
                if (item.lit <= 0.004f || !rectIn(item.v, tmpR)) continue
                DockPaint.light(
                    canvas, paint, tmpPath, tmpR.centerX(), row.bar, bottom, tmpR.width(),
                    cols.accent, item.lit * inten, item.lit, ds.beam, ds.cone, ds.floor, d
                )
            }
        }
    }

    /** Quầng sáng sau biểu tượng đang sáng và nhãn dưới biểu tượng. */
    private fun drawDecor(canvas: Canvas, row: Row) {
        val inten = ds.intensity / 100f
        for (item in row.items) {
            if (item.custom || item.v !is ImageView) continue
            if (!rectIn(item.v, tmpR)) continue
            val icon = max(min(tmpR.width(), tmpR.height()) * 0.52f, 12f * d)
            if (item.lit > 0.02f && inten > 0f) {
                val cy = tmpR.centerY() + item.v.translationY
                DockPaint.softEllipse(canvas, paint, tmpR.centerX(), cy, icon * 0.95f, icon * 0.95f, cols.accent, 0.3f * item.lit * inten)
            }
            val lp = labelProgress(item.lit)
            if (lp > 0.02f && item.label.isNotEmpty()) {
                val color = DockLook.withA(DockLook.mix(cols.muted, cols.fg, item.lit), lp)
                DockPaint.label(
                    canvas, paint, item.label, tmpR.centerX(), tmpR.centerY() + (icon + 2f * d) / 2f,
                    labelPx(), color, ThemeRender.typeface(host.context, panel), tmpR.width() - 4f * d
                )
            }
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
