package com.inventory.scannerkeyboard

import android.content.BroadcastReceiver
import android.content.SharedPreferences
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.PopupWindow
import android.widget.Toast
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlin.math.abs

/**
 * Keyboard Scan - SPX: bàn phím Android có camera quét mã ngay trong bàn phím.
 *  - Chế độ QUÉT: camera quét liên tục, mã được chèn vào ô đang chọn rồi gửi Enter.
 *  - Chế độ GÕ PHÍM: bàn phím đầy đủ chữ / số / ký hiệu.
 */
class ScannerKeyboardService : InputMethodService(), LifecycleOwner {

    // CameraX cần LifecycleOwner, InputMethodService không có sẵn nên tự tạo.
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private lateinit var prefs: Prefs
    private var root: View? = null

    private lateinit var previewView: PreviewView
    private lateinit var overlay: ScanOverlayView
    private lateinit var cameraBox: View
    private lateinit var tvStatus: TextView
    private lateinit var tvHint: TextView
    private lateinit var panelClipHost: FrameLayout
    private lateinit var searchBar: View
    private lateinit var tvSearch: TextView
    private lateinit var panelScan: View
    private lateinit var panelType: LinearLayout
    private lateinit var btnArea: LinearLayout       // hàng nút dưới (bảng Scan)
    private lateinit var topArea: LinearLayout       // hàng nút trên (hiện ở mọi chế độ)
    private lateinit var toolsBox: FrameLayout       // nhóm Công cụ: bảng nổi phía trên bàn phím (PopupWindow)
    private lateinit var toolsRow: LinearLayout
    private var toolsPopup: PopupWindow? = null
    private var toolsPopupFailed = false            // máy không hiển thị đúng cửa sổ nổi: dùng phương án dự phòng
    private lateinit var gapBelowCamera: View        // khoảng trống giữa khung camera và hàng dưới
    private var toolsInline = false                  // phương án dự phòng: hiện ngay trong bàn phím nếu máy không cho cửa sổ nổi
    private var curLay: ScanLayout = ScanLayout()    // bố cục nút đang dùng (mỗi khu vực có bộ thông số riêng)
    private lateinit var creditView: CreditView
    private var creditRaw = "\u0000"
    private var btnMap: Map<String, ImageView> = emptyMap()
    private var customKeys: Set<String> = emptySet()   // nút đang dùng ảnh PNG riêng (không đổi biểu tượng theo trạng thái)
    private var toolKeys: List<String> = emptyList()   // nút trong nhóm Công cụ theo bố cục hiện tại
    private var toolsMode = 0                          // 0 danh sách công cụ, 1 chọn nhanh âm thanh
    private var spaceStyle = SpaceStyle()
    private var spaceView: TextView? = null
    private var layoutSig = ""

    // ---- Giao diện tùy chỉnh (xem KbTheme.kt / ThemeRender.kt) ----
    private var themeRaw = "\u0000"            // chuỗi giao diện đã nạp; đổi là biết cần dựng lại
    private var styleScan = PanelStyle()
    private var styleKb = PanelStyle()
    private val keyViews = ArrayList<View>()    // các phím đang có trên bảng gõ, để áp font / màu chữ
    private var statusColor0 = 0
    private var hintColor0 = 0
    private var scanTextCaptured = false
    private var fxKb: FxDrawable? = null        // hiệu ứng chạm + ánh sáng trên bảng gõ
    private var fxScan: FxDrawable? = null      // hiệu ứng chạm + ánh sáng trên hàng nút Scan
    private var fxTop: FxDrawable? = null       // hiệu ứng chạm + ánh sáng trên hàng nút trên
    private var fxTools: FxDrawable? = null     // hiệu ứng chạm + ánh sáng trên nhóm Công cụ
    private var scanButtonViews: List<View> = emptyList()   // nút ở hàng dưới
    private var topViews: List<View> = emptyList()          // nút ở hàng trên
    private var toolViews: List<View> = emptyList()         // nút trong nhóm Công cụ
    private var dockTop: DockDrawable? = null               // thanh dock đèn rọi của hàng trên (null = dock tắt)
    private var dockBottom: DockDrawable? = null            // ... của hàng dưới
    private var dockTools: DockDrawable? = null             // ... của nhóm Công cụ
    private var dockLabels: Map<View, String> = emptyMap()
    private var dockCustom: Set<View> = emptySet()

    private val handler = Handler(Looper.getMainLooper())

    // Các controller tách riêng (dựng ở onCreate): quét mã + camera, Clipboard, chiều cao các bảng
    private lateinit var scanCtl: ScanController
    private lateinit var clipCtl: ClipController
    private lateinit var heightCtl: HeightController

    private var windowVisible = false
    private var flyoutOpen = false

    private var mode = 1        // 0 = QUÉT, 1 = GÕ PHÍM, 2 = CLIPBOARD (mỗi lần bàn phím hiện ra luôn bắt đầu ở GÕ PHÍM, không nhớ bảng đã dùng lần trước)
    private var searchActive = false   // đang gõ từ khóa tìm kiếm Clipboard bằng bàn phím
    private var searchText = ""
    private var layer = 0       // 0 chữ, 1 ký hiệu, 2 ký hiệu phụ
    private var shift = 0       // 0 thường, 1 hoa một lần, 2 CAPS LOCK
    private val letterKeys = ArrayList<Pair<TextView, Char>>()
    private var shiftKey: ImageView? = null

    // --- Gõ tiếng Việt (Telex) và âm thanh phím ---
    private val telex = TelexEngine()
    private var vn = true                 // mặc định tiếng Việt mỗi khi bàn phím được tạo
    private var lastComposeAt = 0L
    private var soundHolder: KeySound? = null
    private fun sounds(): KeySound? {
        if (soundHolder == null) soundHolder = try { KeySound(this) } catch (_: Throwable) { null }
        return soundHolder
    }
    private fun keyClick() {
        if (prefs.keySound) sounds()?.play(prefs.keySoundType, prefs.keySoundVolume)
    }
    /** Rung nhẹ khi chạm / gõ phím, có công tắc và cường độ riêng trong cài đặt. */
    private fun keyHaptic() {
        if (prefs.keyHaptic) Haptics.tick(this, prefs.keyHapticStrength)
    }

    private var repeatAction: (() -> Unit)? = null
    private var repeatStart = 0L
    private var repeatCount = 0
    private val repeatRunnable = object : Runnable {
        override fun run() {
            repeatAction?.invoke()
            repeatCount++
            // Tốc độ tăng dần theo thời gian giữ: khoảng 120 ms mỗi lần lúc đầu, nhanh dần tới khoảng 28 ms sau ~2 giây.
            val t = ((SystemClock.uptimeMillis() - repeatStart) / 2200f).coerceIn(0f, 1f)
            val interval = (120f - 92f * t).toLong()
            // Rung nhẹ cho từng ký tự bị xóa; khi xóa rất nhanh thì cách một nhịp mới rung để không bị ù.
            if (interval >= 55L || repeatCount % 2 == 0) keyHaptic()
            handler.postDelayed(this, interval)
        }
    }
    private val hideHint = Runnable {
        if (::tvHint.isInitialized) tvHint.animate().alpha(0f).setDuration(180).withEndAction { tvHint.visibility = View.GONE }.start()
    }

    /** Màn hình tắt → tắt camera ngay; mở khóa → bật lại nếu bàn phím vẫn đang hiện. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { scanCtl.stopCamera(); resetModePending = true; applyDefaultMode() }
                Intent.ACTION_USER_PRESENT ->
                    if (windowVisible && mode == 0 && prefs.autoStart && root != null) scanCtl.startCamera()
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.CREATED
        prefs = Prefs(this)
        scanCtl = ScanController(this, prefs, this, registry, scanHost)
        clipCtl = ClipController(this, clipHost)
        heightCtl = HeightController(this, prefs, heightHost)
        getSharedPreferences(Prefs.NAME, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        getSharedPreferences(ThemeStore.NAME, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        vn = true
        clipCtl.register()
        try {
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
            ContextCompat.registerReceiver(this, screenReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (_: Throwable) { }
    }

    // =====================================================================
    //  CLIPBOARD
    // =====================================================================
    private var clipPanel: ClipPanel? = null

    /** Nạp kiểu chữ và hiệu ứng dòng "Created by" nếu đã thay đổi trong Tùy chọn cho nhà phát triển. */
    private fun refreshCredit() {
        if (!::creditView.isInitialized) return
        val raw = prefs.creditJson
        if (raw != creditRaw) {
            creditRaw = raw
            creditView.setStyle(CreditStyle.fromJson(raw))
        }
    }

    // ----- Tìm kiếm Clipboard: dùng chính bàn phím gõ để nhập từ khóa -----
    private fun startSearch() {
        searchActive = true
        searchText = clipPanel?.query ?: ""
        finishComposing()
        panelClipHost.visibility = View.GONE
        panelType.visibility = View.VISIBLE
        searchBar.visibility = View.VISIBLE
        updateSearchBar()
        heightCtl.updateBar()
    }

    private fun endSearch() {
        if (!searchActive) return
        searchActive = false
        searchBar.visibility = View.GONE
        panelType.visibility = View.GONE
        panelClipHost.visibility = View.VISIBLE
        clipPanel?.setQuery(searchText)
        heightCtl.updateBar()
    }

    private fun updateSearchBar() {
        tvSearch.hint = "Nhập từ khóa tìm kiếm…"
        tvSearch.text = searchText
    }

    /** Bàn phím gõ đang được dùng (chế độ GÕ PHÍM hoặc đang nhập từ khóa tìm kiếm). */
    private fun typing() = mode == 1 || searchActive

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        telex.reset() // sang ô nhập khác: bỏ từ đang gõ dở
        // Chuyển sang ứng dụng khác = đã rời ứng dụng cũ: lần hiện này vào bảng GÕ PHÍM. Cùng ứng dụng (quét liên tục) thì giữ nguyên bảng.
        val pkg = info?.packageName
        if (pkg != null) {
            if (lastPkg != null && lastPkg != pkg) {
                resetModePending = true
                if (windowVisible) { applyDefaultMode(); resetModePending = false }
            }
            lastPkg = pkg
        }
    }

    /** Người dùng chạm sang chỗ khác trong ô nhập → kết thúc từ đang gõ dở. */
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!telex.isEmpty && SystemClock.elapsedRealtime() - lastComposeAt > 150 &&
            (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        ) {
            telex.reset()
            currentInputConnection?.finishComposingText()
        }
    }

    // =====================================================================
    //  GIAO DIỆN
    // =====================================================================
    override fun onCreateInputView(): View {
        val v = layoutInflater.inflate(R.layout.keyboard_view, null)
        root = v
        loadTheme()
        previewView = v.findViewById(R.id.previewView)
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        overlay = v.findViewById(R.id.overlay)
        cameraBox = v.findViewById(R.id.cameraBox)
        tvStatus = v.findViewById(R.id.tvStatus)
        tvHint = v.findViewById(R.id.tvHint)
        panelClipHost = v.findViewById(R.id.panelClip)
        searchBar = v.findViewById(R.id.searchBar)
        tvSearch = v.findViewById(R.id.tvSearch)
        panelScan = v.findViewById(R.id.panelScan)
        panelType = v.findViewById(R.id.panelType)
        btnArea = v.findViewById(R.id.btnArea)
        topArea = v.findViewById(R.id.topArea)
        buildToolsBox()
        gapBelowCamera = v.findViewById(R.id.gapBelowCamera)
        creditView = v.findViewById(R.id.creditView)

        cameraBox.layoutParams.height = dp(prefs.cameraHeightDp.coerceIn(120, 420))

        // --- Hàng trên, hàng dưới và nhóm Công cụ: dựng theo bố cục người dùng chọn ---
        rebuildScanButtons()

        heightCtl.attach(v)
        // Chiều cao thực tế của bàn phím đổi (kéo, nhập, đổi chế độ...) thì số px hiển thị đổi theo đúng giá trị đo được
        v.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) heightCtl.updateBar()
            heightCtl.applyDefaultOnce()
        }
        buildTypePanel()
        v.findViewById<View>(R.id.btnSearchDone).setOnClickListener { endSearch() }
        clipPanel?.release()
        clipPanel = ClipPanel(this, clipCtl.store, object : ClipPanel.Callbacks {
            override fun onPaste(item: ClipItem) = clipCtl.pasteClip(item)
            override fun onPasteAll(items: List<ClipItem>) = clipCtl.pasteClips(items)
            override fun onSearch() = startSearch()
            override fun onSearchCleared() { searchText = "" }
            override fun onView(item: ClipItem) = clipCtl.showClipViewer(item)
        }).also {
            it.setListHeight(dp(prefs.clipHeightDp.coerceIn(HeightController.CLIP_MIN, HeightController.CLIP_MAX)))
            panelClipHost.removeAllViews()
            panelClipHost.addView(it.view)
        }
        Fonts.apply(v)
        fxKb?.detach(); fxScan?.detach(); fxTop?.detach(); fxTools?.detach()
        fxKb = FxDrawable(panelType) { keyViews }.also { it.attach() }
        fxScan = FxDrawable(btnArea) { scanButtonViews }.also { it.attach() }
        fxTop = FxDrawable(topArea) { topViews }.also { it.attach() }
        fxTools = FxDrawable(toolsBox) { toolViews }.also { it.attach() }
        applyKbTheme()   // sau Fonts.apply để font theo giao diện không bị ghi đè
        applyScanTheme()
        refreshCredit()
        applyScreenFlags()
        setMode(mode)
        updateUi()
        return v
    }

    /**
     * Dựng lại toàn bộ các nút (hàng trên, hàng dưới, nhóm Công cụ) theo bố cục người dùng đã lưu
     * (khu vực, thứ tự, kích thước, căn lề, ảnh PNG riêng) rồi gắn lại thao tác cho từng nút.
     */
    private fun rebuildScanButtons() {
        val json = prefs.scanLayoutJson
        val lay = ScanLayout.fromJson(json)
        curLay = lay
        val asm = ScanButtons.assemble(this, lay, styleScan)
        val m = asm.buttons
        btnMap = m
        customKeys = asm.custom
        bindButtons(m)
        topArea.removeAllViews()
        topArea.addView(asm.top)
        btnArea.removeAllViews()
        btnArea.addView(asm.bottom)
        topViews = asm.topViews
        scanButtonViews = asm.bottomViews
        toolViews = asm.toolViews
        toolKeys = lay.tools
        // Khoảng cách phía trên / dưới của từng khu vực (mỗi khu vực có bộ thông số riêng)
        ScanButtons.applyAreaPads(this, lay, topArea, btnArea, gapBelowCamera)
        applyFxStyles()
        applyDocks(lay)
        renderTools()
        layoutSig = json
        updateUi()
    }

    /**
     * Dựng lớp dock (kính + đèn rọi + nhãn) cho từng khu vực theo cấu hình dock RIÊNG của khu vực đó.
     * Khu vực tắt dock thì không có lớp phủ và giữ đúng kiểu nút cũ.
     */
    private fun applyDocks(lay: ScanLayout) {
        val labels = HashMap<View, String>()
        for ((k, v) in btnMap) labels[v] = ScanLayout.SHORT_LABELS[k] ?: (ScanLayout.LABELS[k] ?: k)
        val custom = HashSet<View>()
        for (k in customKeys) btnMap[k]?.let { custom.add(it) }
        dockLabels = labels
        dockCustom = custom
        dockTop = setupDock(dockTop, topArea, lay, ScanLayout.AREA_TOP)
        dockBottom = setupDock(dockBottom, btnArea, lay, ScanLayout.AREA_BOTTOM)
        dockTools = setupDock(dockTools, toolsBox, lay, ScanLayout.AREA_TOOLS)
    }

    private fun setupDock(old: DockDrawable?, host: View, lay: ScanLayout, area: Int): DockDrawable? {
        old?.release()
        val st = lay.styleOf(area)
        if (!st.dock.enabled) {
            if (area == ScanLayout.AREA_TOOLS) host.setBackgroundResource(R.drawable.bg_flyout) else host.background = null
            return null
        }
        val dk = DockDrawable(host)
        dk.configure(st.dock, styleScan, area == ScanLayout.AREA_TOOLS, st.rowGapDp)
        dk.setRows(ScanButtons.rowsOf(lay, area, btnMap), dockLabels, dockCustom)
        host.background = dk
        return dk
    }

    private fun dockOf(v: View): DockDrawable? = when {
        dockTop?.owns(v) == true -> dockTop
        dockBottom?.owns(v) == true -> dockBottom
        dockTools?.owns(v) == true -> dockTools
        else -> null
    }

    /** Kiểu của các nút Scan: theo giao diện, riêng bo góc có thể do người dùng chọn trong Tùy chỉnh nút Scan. */
    private fun applyFxStyles() {
        fxTop?.style = ScanButtons.btnStyle(styleScan, curLay, ScanLayout.AREA_TOP)
        fxScan?.style = ScanButtons.btnStyle(styleScan, curLay, ScanLayout.AREA_BOTTOM)
        fxTools?.style = ScanButtons.btnStyle(styleScan, curLay, ScanLayout.AREA_TOOLS)
    }

    /** Nút đang nằm trong nhóm Công cụ: dùng xong thì nhóm tự thu lại. */
    private fun afterToolUse(key: String) {
        if (key in toolKeys) closeFlyoutSoon()
    }

    private fun bindButtons(m: Map<String, ImageView>) {
        fun hint(k: String) = ScanLayout.HINTS[k] ?: ""
        bind(m.getValue("tools"), hint("tools")) { toggleFlyout() }
        bind(m.getValue("scan"), hint("scan")) { setMode(0) }
        bind(m.getValue("type"), hint("type")) { setMode(1) }
        bind(m.getValue("clip"), hint("clip")) { setMode(2) }
        bind(m.getValue("settings"), hint("settings")) { confirmOpenSettings() }
        bind(m.getValue("switch"), hint("switch")) { showPicker() }
        bind(m.getValue("hide"), hint("hide")) { requestHideSelf(0) }
        bind(m.getValue("cam"), hint("cam")) {
            if (scanCtl.isScanning) scanCtl.stopCamera() else scanCtl.startCamera(); afterToolUse("cam")
        }
        bind(m.getValue("flash"), hint("flash")) { scanCtl.toggleTorch(); afterToolUse("flash") }
        bind(m.getValue("keepOn"), hint("keepOn")) {
            prefs.keepScreenOn = !prefs.keepScreenOn; applyScreenFlags()
            say(if (prefs.keepScreenOn) "Luôn sáng: BẬT" else "Luôn sáng: TẮT"); afterToolUse("keepOn")
        }
        bind(m.getValue("dim"), hint("dim")) {
            prefs.dimScreen = !prefs.dimScreen; applyScreenFlags()
            say(if (prefs.dimScreen) "Giảm sáng: ${prefs.dimPercent}%" else "Giảm sáng: TẮT"); afterToolUse("dim")
        }
        bindRepeat(m.getValue("del"), false) { handleDelete() }
        bind(m.getValue("enter"), hint("enter")) { finishComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
        bind(m.getValue("autoEnter"), hint("autoEnter")) {
            prefs.sendEnter = !prefs.sendEnter; updateUi()
            say(if (prefs.sendEnter) "Tự Enter: BẬT" else "Tự Enter: TẮT"); afterToolUse("autoEnter")
        }
        bind(m.getValue("sound"), hint("sound")) {
            prefs.keySound = !prefs.keySound
            if (prefs.keySound) keyClick()
            updateUi()
            say(if (prefs.keySound) "Âm thanh phím: BẬT" else "Âm thanh phím: TẮT"); afterToolUse("sound")
        }
        bind(m.getValue("soundPick"), hint("soundPick")) { openSoundPicker() }
    }

    private fun fxOf(v: View): FxDrawable? = when {
        fxKb?.owns(v) == true -> fxKb
        fxScan?.owns(v) == true -> fxScan
        fxTop?.owns(v) == true -> fxTop
        fxTools?.owns(v) == true -> fxTools
        else -> null
    }

    // ----- Nhóm Công cụ: danh sách nút, hoặc dải chọn nhanh âm thanh -----
    private fun renderTools() {
        if (!::toolsRow.isInitialized) return
        toolsRow.removeAllViews()
        if (toolsMode == 1) { renderSoundPicker(); dockChips(); return }
        ScanButtons.fillTools(this, toolsRow, curLay, btnMap)
        dockTools?.setRows(ScanButtons.rowsOf(curLay, ScanLayout.AREA_TOOLS, btnMap), dockLabels, dockCustom)
        if (toolViews.isEmpty()) {
            toolsRow.addView(TextView(this).apply {
                text = "Nhóm Công cụ đang trống. Thêm nút trong Tùy chỉnh nút Scan."
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@ScannerKeyboardService, R.color.muted))
                setPadding(dp(8), dp(10), dp(8), dp(10))
            })
        }
    }

    private fun openSoundPicker() {
        if (flyoutOpen) { toolsMode = 1; refreshToolsPanel() } else openFlyout(1)
    }

    /** Dải chọn nhanh âm thanh khi dock bật: các ô trong suốt, ô đang dùng sáng đèn như các nút khác. */
    private fun dockChips() {
        val dk = dockTools ?: return
        val chips = ArrayList<View>()
        for (i in 0 until toolsRow.childCount) chips.add(toolsRow.getChildAt(i))
        for (c in chips) c.background = ScanButtons.dockItemBg(this, styleScan)
        dk.setRows(listOf(chips), emptyMap(), emptySet())
    }

    /** Dải chọn nhanh âm thanh: nút quay lại và 8 kiểu âm thanh đánh số, chạm để chọn và nghe thử ngay. */
    private fun renderSoundPicker() {
        fun chip(label: String, on: Boolean, click: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@ScannerKeyboardService, R.color.text))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_toggle)
            isSelected = on
            isClickable = true
            setOnClickListener { click() }
        }
        val lp = { LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(3), 0, dp(3), 0) } }
        toolsRow.addView(chip("‹", false) { toolsMode = 0; refreshToolsPanel() }, lp())
        for (i in KeySound.NAMES.indices) {
            toolsRow.addView(chip("${i + 1}", prefs.keySoundType == i && prefs.keySound) {
                prefs.keySound = true
                prefs.keySoundType = i
                keyClick()
                say("Âm thanh phím: ${KeySound.NAMES[i]}")
                updateUi()
                refreshToolsPanel()
            }, lp())
        }
    }

    /** Nút thường: chạm thực hiện, giữ lâu hiện hướng dẫn, có hiệu ứng nhún nhẹ. */
    private fun bind(view: View, hint: String, action: () -> Unit) {
        view.setOnClickListener { action() }
        view.setOnLongClickListener { showHint(hint); true }
        pressEffect(view)
    }

    /** Chạm xuống: hiệu ứng theo giao diện (nhún, gợn sóng, hạt sáng...) hoặc nhún mặc định nếu không thuộc bảng nào. */
    private fun touchDown(v: View, e: MotionEvent) {
        dockOf(v)?.touch(v, e.x, e.y, true)
        val fx = fxOf(v)
        if (fx != null) fx.down(v, e.x, e.y)
        else v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).start()
    }

    private fun touchUp(v: View) {
        dockOf(v)?.touch(v, 0f, 0f, false)
        val fx = fxOf(v)
        if (fx != null) fx.up(v)
        else v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
    }

    private fun pressEffect(view: View, sound: Boolean = false) {
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (sound) keyClick()
                    keyHaptic()
                    touchDown(v, e)
                }
                MotionEvent.ACTION_MOVE -> dockOf(v)?.moveTouch(v, e.x, e.y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touchUp(v)
            }
            false
        }
    }

    /** Nút giữ để lặp lại (phím xóa). */
    private fun bindRepeat(view: View, sound: Boolean, action: () -> Unit) {
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (sound) keyClick()
                    keyHaptic()
                    v.isPressed = true
                    touchDown(v, e)
                    action()
                    repeatAction = action
                    repeatStart = SystemClock.uptimeMillis()
                    repeatCount = 0
                    handler.removeCallbacks(repeatRunnable)
                    handler.postDelayed(repeatRunnable, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    touchUp(v)
                    handler.removeCallbacks(repeatRunnable)
                    repeatAction = null
                }
            }
            true
        }
    }

    private fun showHint(text: String) {
        if (!::tvHint.isInitialized) return
        if (mode != 0) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); return }   // khung camera chỉ hiện ở chế độ Quét
        handler.removeCallbacks(hideHint)
        tvHint.text = text
        tvHint.alpha = 0f
        tvHint.visibility = View.VISIBLE
        tvHint.animate().alpha(1f).setDuration(150).start()
        handler.postDelayed(hideHint, 3800)
    }

    private fun say(text: String) { if (::tvStatus.isInitialized) tvStatus.text = text }

    // ----- Danh sách công cụ mở / thu có hoạt ảnh -----
    private fun toggleFlyout() { if (flyoutOpen) closeFlyout() else openFlyout() }

    /** Dựng khung nhóm Công cụ bằng code (nổi phía trên bàn phím nên không nằm trong layout XML). */
    private fun buildToolsBox() {
        val (box, row) = ScanButtons.newToolsBox(this)
        toolsBox = box
        toolsRow = row
    }

    /**
     * Hiện nhóm Công cụ nổi ngay phía trên bàn phím, canh giữa theo nút Công cụ. Bảng nằm ngoài khung bàn phím
     * (cửa sổ nổi) nên không làm tăng chiều cao mặc định của bàn phím; nhỏ gọn một hàng để ít che nội dung nhập.
     */
    private fun showToolsPanel() {
        hideToolsPanel()
        val dm = resources.displayMetrics
        toolsBox.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels - dp(16), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = toolsBox.measuredWidth
        val h = toolsBox.measuredHeight
        toolsBox.pivotX = w / 2f
        toolsBox.pivotY = h.toFloat()
        if (toolsPopupFailed) { showToolsInline(); return }
        try {
            val r = root ?: throw IllegalStateException("no root")
            // Tọa độ của cửa sổ con tính theo cửa sổ bàn phím (không phải theo màn hình), nên nằm phía trên là giá trị âm.
            val rw = IntArray(2)
            r.getLocationInWindow(rw)
            var cx = r.width / 2
            val tb = btnMap["tools"]
            if (tb != null && tb.isAttachedToWindow) {
                val tw = IntArray(2)
                tb.getLocationInWindow(tw)
                cx = tw[0] + tb.width / 2
            }
            // Vị trí theo bộ thông số riêng của nhóm Công cụ (cùng hàm với bản xem trước)
            val x = ScanButtons.toolsPanelX(curLay.toolsStyle, resources.displayMetrics.density, cx, w, r.width)
            val y = rw[1] - h - dp(curLay.toolsStyle.padBottomDp)
            val pw = PopupWindow(toolsBox, w, h, false)
            pw.isClippingEnabled = false     // cho phép nằm ngoài khung bàn phím
            pw.isTouchable = true
            pw.isFocusable = false           // không cướp tiêu điểm nhập liệu
            pw.isOutsideTouchable = false
            pw.animationStyle = 0
            pw.showAtLocation(r, Gravity.START or Gravity.TOP, x, y)
            toolsPopup = pw
            toolsBox.postDelayed({ verifyToolsPanel() }, 160L)   // chờ cửa sổ nổi dựng xong rồi mới kiểm tra
        } catch (_: Throwable) {
            toolsPopupFailed = true
            showToolsInline()
        }
    }

    /** Kiểm tra bảng nổi có thật sự hiện trong màn hình; nếu không (một số máy) thì chuyển sang phương án dự phòng. */
    private fun verifyToolsPanel() {
        if (!flyoutOpen || toolsInline || toolsPopup == null) return
        val loc = IntArray(2)
        toolsBox.getLocationOnScreen(loc)
        val dm = resources.displayMetrics
        val bad = !toolsBox.isAttachedToWindow || toolsBox.width == 0 || loc[1] < 0 ||
            loc[1] + toolsBox.height > dm.heightPixels || loc[0] + toolsBox.width <= 0 || loc[0] >= dm.widthPixels
        if (bad) {
            toolsPopupFailed = true
            try { toolsPopup?.dismiss() } catch (_: Throwable) { }
            toolsPopup = null
            showToolsInline()
        }
    }

    /**
     * Phương án dự phòng khi máy không cho phép cửa sổ nổi: chèn ngay TRÊN hàng trên (giống vị trí của bảng nổi),
     * canh theo nút Công cụ bằng cùng hàm vị trí với bảng nổi và bản xem trước.
     */
    private fun showToolsInline() {
        val r = root as? ViewGroup ?: return
        (toolsBox.parent as? ViewGroup)?.removeView(toolsBox)
        val dm = resources.displayMetrics
        var cx = r.width / 2
        val tb = btnMap["tools"]
        if (tb != null && tb.isAttachedToWindow) {
            val rl = IntArray(2); val tl = IntArray(2)
            r.getLocationInWindow(rl); tb.getLocationInWindow(tl)
            cx = tl[0] - rl[0] + tb.width / 2
        }
        val w = toolsBox.measuredWidth.coerceAtLeast(1)
        val x = ScanButtons.toolsPanelX(curLay.toolsStyle, dm.density, cx, w, if (r.width > 0) r.width else dm.widthPixels)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(x, dp(2), dp(8), dp(4)); gravity = Gravity.START
        }
        r.addView(toolsBox, r.indexOfChild(topArea).coerceAtLeast(0), lp)
        toolsInline = true
    }

    private fun hideToolsPanel() {
        try { toolsPopup?.dismiss() } catch (_: Throwable) { }
        toolsPopup = null
        toolsInline = false
        (toolsBox.parent as? ViewGroup)?.removeView(toolsBox)
    }

    /** Vẽ lại nội dung bảng Công cụ đang mở (đổi sang dải chọn âm thanh và ngược lại) rồi canh lại kích thước. */
    private fun refreshToolsPanel() {
        renderTools()
        if (flyoutOpen) showToolsPanel()
    }

    private fun openFlyout(startMode: Int = 0) {
        toolsMode = startMode
        flyoutOpen = true
        renderTools()
        showToolsPanel()
        toolsBox.animate().cancel()
        toolsBox.alpha = 0f
        toolsBox.translationY = dp(8).toFloat()      // trồi lên từ phía nút Công cụ
        toolsBox.scaleX = 0.92f
        toolsBox.scaleY = 0.92f
        toolsBox.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(190).setInterpolator(DecelerateInterpolator()).start()
        val items: List<View> = if (toolsMode == 1) (0 until toolsRow.childCount).map { toolsRow.getChildAt(it) } else toolViews
        items.forEachIndexed { i, item ->
            item.alpha = 0f
            item.animate().alpha(1f).setStartDelay(35L * i).setDuration(160).start()
        }
        updateUi()
    }

    private fun closeFlyout() {
        if (!flyoutOpen) return
        flyoutOpen = false
        toolsBox.animate().cancel()
        toolsBox.animate().alpha(0f).translationY(dp(6).toFloat()).scaleX(0.94f).scaleY(0.94f)
            .setDuration(140).withEndAction { if (!flyoutOpen) { hideToolsPanel(); toolsMode = 0 } }.start()
        updateUi()
    }

    private fun closeFlyoutSoon() { handler.postDelayed({ closeFlyout() }, 260) }

    private var confirmDialog: ConfirmDialog? = null

    /** Bấm bánh răng: hỏi xác nhận rồi mới ẩn bàn phím và mở màn hình cài đặt (tránh bấm nhầm khi đang quét / nhập). */
    private fun confirmOpenSettings() {
        val dlg = confirmDialog ?: ConfirmDialog(this).also { confirmDialog = it }
        dlg.show("Mở cài đặt?", "Bàn phím sẽ ẩn và màn hình cài đặt sẽ được mở. Bạn có muốn mở cài đặt không?", "Mở cài đặt") { openSettings() }
    }

    private fun openSettings() {
        try {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            requestHideSelf(0)
        } catch (_: Throwable) { say("Không mở được màn hình cài đặt.") }
    }

    private fun updateUi() {
        if (btnMap.isEmpty()) return
        fun sel(k: String, on: Boolean) { btnMap[k]?.isSelected = on }
        sel("cam", scanCtl.isScanning)
        sel("flash", scanCtl.isTorchOn)
        sel("keepOn", prefs.keepScreenOn)
        sel("dim", prefs.dimScreen)
        sel("autoEnter", prefs.sendEnter)
        sel("sound", prefs.keySound)
        sel("tools", flyoutOpen)
        sel("scan", mode == 0)
        sel("type", mode == 1)
        sel("clip", mode == 2)
        if ("cam" !in customKeys) btnMap["cam"]?.setImageResource(if (scanCtl.isScanning) R.drawable.ic_camera else R.drawable.ic_camera_off)
        if ("sound" !in customKeys) btnMap["sound"]?.setImageResource(if (prefs.keySound) R.drawable.ic_volume else R.drawable.ic_volume_off)
        if ("tools" !in customKeys) btnMap["tools"]?.setImageResource(if (flyoutOpen) R.drawable.ic_close else R.drawable.ic_tune)
        overlay.active = scanCtl.isScanning
        dockTop?.sync(); dockBottom?.sync(); dockTools?.sync()   // đèn rọi bám đúng trạng thái bật / tắt của từng nút
    }

    /** Màn hình luôn sáng + giảm độ sáng (áp dụng khi bàn phím đang hiện). */
    private fun applyScreenFlags(visible: Boolean = true) {
        root?.keepScreenOn = visible && prefs.keepScreenOn
        try {
            val w = window?.window
            if (w != null) {
                val lp = w.attributes
                lp.screenBrightness = if (visible && prefs.dimScreen) prefs.dimPercent.coerceIn(5, 100) / 100f
                else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
        } catch (_: Throwable) { }
        updateUi()
    }

    // Mở lại ứng dụng sau khi đã dùng xong thì luôn vào bảng GÕ PHÍM (không nhớ Quét / Clipboard của lần trước).
    // "Dùng xong" = tắt màn hình, chuyển sang ứng dụng khác, hoặc bàn phím ẩn quá AWAY_RESET_MS.
    private var hiddenAt = 0L
    private var lastPkg: String? = null
    private var resetModePending = false
    private val AWAY_RESET_MS = 60_000L

    private fun applyDefaultMode() {
        if (root != null && mode != 1) setMode(1)
    }

    private fun setMode(m: Int) {
        if (searchActive) { searchActive = false; searchBar.visibility = View.GONE }
        if (mode == 2 && m != 2) clipPanel?.endSelect()
        finishComposing()
        mode = m
        panelScan.visibility = if (m == 0) View.VISIBLE else View.GONE
        panelType.visibility = if (m == 1) View.VISIBLE else View.GONE
        panelClipHost.visibility = if (m == 2) View.VISIBLE else View.GONE
        closeFlyout()
        if (m != 0) scanCtl.stopCamera() else if (prefs.autoStart && !scanCtl.isScanning) scanCtl.startCamera()
        if (m == 2) clipPanel?.onShown()
        updateUi()
        heightCtl.updateBar()
    }

    private fun showPicker() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    // =====================================================================
    //  VÒNG ĐỜI BÀN PHÍM
    // =====================================================================
    override fun onWindowShown() {
        super.onWindowShown()
        windowVisible = true
        registry.currentState = Lifecycle.State.RESUMED
        scanCtl.resetSeen()
        // Chỉ về bảng GÕ PHÍM khi người dùng đã rời ứng dụng thật sự (xem applyDefaultMode). Bàn phím ẩn / hiện thoáng qua
        // (ví dụ sau mỗi lần quét, mã được nhập kèm Enter) thì giữ nguyên bảng đang dùng để quét liên tục.
        val away = hiddenAt != 0L && SystemClock.elapsedRealtime() - hiddenAt > AWAY_RESET_MS
        if (resetModePending || away) applyDefaultMode()
        resetModePending = false
        hiddenAt = 0L
        syncFromSettings()
        if (prefs.keySound) sounds()
        clipCtl.ingestClipboard(true) // lấy nội dung đã sao chép trong lúc bàn phím chưa chạy
        applyScreenFlags(true)
        if (mode == 0 && prefs.autoStart && !scanCtl.isScanning && root != null) scanCtl.startCamera()
    }

    /**
     * Nạp lại giao diện, bố cục nút và kiểu dòng "Created by" nếu người dùng vừa đổi trong màn hình tùy chỉnh.
     * Gọi khi bàn phím hiện ra và cả khi cài đặt thay đổi lúc bàn phím đang hiện (xem [prefListener]).
     */
    private fun syncFromSettings() {
        val themeChanged = loadTheme()
        if (root == null) return
        if (themeChanged || prefs.scanLayoutJson != layoutSig) {
            if (flyoutOpen) { flyoutOpen = false; toolsMode = 0; toolsBox.animate().cancel(); hideToolsPanel() }
            rebuildScanButtons()
        }
        if (themeChanged) { buildTypePanel(); applyKbTheme(); applyScanTheme() }
        refreshCredit()
    }

    private val syncRunnable = Runnable { try { syncFromSettings() } catch (_: Throwable) { } }

    /** Giữ tham chiếu mạnh (SharedPreferences chỉ giữ tham chiếu yếu tới listener). */
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.removeCallbacks(syncRunnable)
        handler.postDelayed(syncRunnable, 200L)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        windowVisible = false
        hiddenAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(repeatRunnable)   // đang giữ phím Xóa mà bàn phím ẩn đi thì dừng lặp
        telex.reset()
        if (::toolsBox.isInitialized) { flyoutOpen = false; toolsMode = 0; toolsBox.animate().cancel(); hideToolsPanel() }
        clipCtl.dismissViewer()
        heightCtl.dismiss()
        confirmDialog?.dismiss()
        scanCtl.stopCamera()
        applyScreenFlags(false)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onDestroy() {
        try {
            getSharedPreferences(Prefs.NAME, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
            getSharedPreferences(ThemeStore.NAME, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (_: Throwable) { }
        try { unregisterReceiver(screenReceiver) } catch (_: Throwable) { }
        handler.removeCallbacksAndMessages(null)
        scanCtl.stopCamera()
        registry.currentState = Lifecycle.State.DESTROYED
        scanCtl.release()
        soundHolder?.release()
        clipPanel?.release()
        clipCtl.release()
        heightCtl.dismiss()
        if (::toolsBox.isInitialized) hideToolsPanel()
        dockTop?.release(); dockBottom?.release(); dockTools?.release()
        super.onDestroy()
    }

    // =====================================================================
    //  KẾT NỐI VỚI CÁC CONTROLLER (ScanController, ClipController, HeightController)
    //  Camera + quét mã nằm ở ScanController.kt, Clipboard ở ClipController.kt, chiều cao ở HeightController.kt.
    // =====================================================================
    private val scanHost = object : ScanController.Host {
        override fun hasView(): Boolean = root != null
        override fun cameraPreview(): PreviewView = previewView
        override fun say(text: String) { this@ScannerKeyboardService.say(text) }
        override fun updateUi() { this@ScannerKeyboardService.updateUi() }
        override fun finishComposing() { this@ScannerKeyboardService.finishComposing() }
        override fun inputConnection(): android.view.inputmethod.InputConnection? = currentInputConnection
        override fun sendEnterKey() { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
        override fun flashSuccess() { overlay.flashSuccess() }
        override fun onCameraPermissionMissing() {
            tvStatus.setOnClickListener {
                startActivity(Intent(this@ScannerKeyboardService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private val clipHost = object : ClipController.Host {
        override fun inputConnection(): android.view.inputmethod.InputConnection? = currentInputConnection
        override fun editorInfo(): android.view.inputmethod.EditorInfo? = currentInputEditorInfo
        override fun finishComposing() { this@ScannerKeyboardService.finishComposing() }
        override fun refreshPanel(force: Boolean) { clipPanel?.refresh(force) }
    }

    private val heightHost = object : HeightController.Host {
        override fun mode(): Int = this@ScannerKeyboardService.mode
        override fun typing(): Boolean = this@ScannerKeyboardService.typing()
        override fun root(): View? = this@ScannerKeyboardService.root
        override fun cameraBox(): View = this@ScannerKeyboardService.cameraBox
        override fun panelType(): LinearLayout = this@ScannerKeyboardService.panelType
        override fun clipPanel(): ClipPanel? = this@ScannerKeyboardService.clipPanel
        override fun rowHeightPx(): Int = this@ScannerKeyboardService.rowHeightPx()
        override fun autoRowScale(): Float = this@ScannerKeyboardService.autoRowScale()
        override fun showHint(text: String) { this@ScannerKeyboardService.showHint(text) }
        override fun keyHaptic() { this@ScannerKeyboardService.keyHaptic() }
    }

    // =====================================================================
    //  BÀN PHÍM GÕ (chữ / số / ký hiệu)
    // =====================================================================

    /** Nạp giao diện đang dùng. Trả về true nếu khác lần trước (cần dựng lại các bảng). */
    private fun loadTheme(): Boolean {
        val raw = ThemeStore.raw(this)
        if (raw == themeRaw) return false
        themeRaw = raw
        val t = ThemeStore.parseOrDefault(raw).current()
        styleScan = t?.scan ?: PanelStyle()
        styleKb = t?.kb ?: PanelStyle()
        spaceStyle = t?.space ?: SpaceStyle()
        SpaceRender.forget()
        return true
    }

    /** Nền phía sau các phím + font / màu chữ của bảng Bàn phím. */
    private fun fullWidthPx(): Int = (root?.width ?: 0).let { if (it > 0) it else resources.displayMetrics.widthPixels }

    /** Chiều cao một hàng phím: giá trị người dùng kéo chỉnh, có hệ số tự tối ưu theo cỡ màn hình nếu bật. */
    private fun autoRowScale(): Float = KbMetrics.autoRowScale(this, styleKb)

    private fun rowHeightPx(): Int = KbMetrics.rowHeightPx(this, prefs, styleKb)

    private fun applyKbTheme() {
        fxKb?.style = styleKb
        KbLook.styleTypePanel(this, panelType, styleKb, fullWidthPx())
        applyKbText()
    }

    private fun applyKbText() {
        for (k in keyViews) if (k is TextView) {
            if (k === spaceView) SpaceRender.styleLabel(k, styleKb, spaceStyle, vn) else ThemeRender.styleText(k, styleKb)
        }
    }

    /** Nền của bảng Scan + font của dòng trạng thái / gợi ý (bảng Scan không có chữ nào khác). */
    private fun applyScanTheme() {
        applyFxStyles()
        if (!scanTextCaptured) {
            statusColor0 = tvStatus.currentTextColor
            hintColor0 = tvHint.currentTextColor
            scanTextCaptured = true
        }
        KbLook.styleScanPanel(this, panelScan, tvStatus, tvHint, styleScan, fullWidthPx(), statusColor0, hintColor0)
    }

    /** Thao tác thật của từng loại phím trên bảng Gõ phím (bản xem trước không có phần này). */
    private val keyBinder = object : KeyBinder {
        override fun onChar(v: View, c: Char, letter: Boolean) { v.setOnClickListener { typeChar(c, letter) }; pressEffect(v, true) }
        override fun onLayer(v: View, target: Int) { v.setOnClickListener { layer = target; buildTypePanel() }; pressEffect(v, true) }
        override fun onShift(v: View) { v.setOnClickListener { toggleShift() }; pressEffect(v, true) }
        override fun onVn(v: View) { v.setOnClickListener { finishComposing(); vn = !vn; buildTypePanel() }; pressEffect(v, true) }
        override fun onSymbol(v: View, s: String) { v.setOnClickListener { type(s) }; pressEffect(v, true) }
        override fun onEnter(v: View) {
            v.setOnClickListener {
                if (searchActive) endSearch() else { finishComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
            }
            pressEffect(v, true)
        }
        override fun onDelete(v: View) { bindRepeat(v, true) { handleDelete() } }
        override fun onSpace(v: View) { bindSpace(v) }
    }

    private fun buildTypePanel() {
        val b = TypePanelBuilder(this, styleKb, spaceStyle, rowHeightPx(), vn, layer, shift, keyBinder)
        b.build(panelType)
        keyViews.clear(); keyViews.addAll(b.keyViews)
        letterKeys.clear(); letterKeys.addAll(b.letterKeys)
        shiftKey = b.shiftKey
        spaceView = b.spaceView
        applyKbText()
        refreshShift()
        heightCtl.updateBar()
    }

    private fun typeChar(c: Char, letter: Boolean) {
        val ch = if (letter && shift > 0) c.uppercaseChar() else c
        if (vn && letter && !searchActive) telexKey(ch) else type(ch.toString())
        if (letter && shift == 1) { shift = 0; refreshShift() }
    }

    private fun telexKey(ch: Char) {
        val ic = currentInputConnection ?: return
        telex.push(ch)
        ic.setComposingText(telex.text(), 1)
        lastComposeAt = SystemClock.elapsedRealtime()
    }

    /** Chèn văn bản thường (kết thúc từ Telex đang gõ dở trước). */
    private fun type(s: String) {
        if (searchActive) { searchText += s; updateSearchBar(); return }
        finishComposing()
        currentInputConnection?.commitText(s, 1)
    }

    /** Chốt từ đang gõ dở (giữ nguyên chữ đã hiện). */
    private fun finishComposing() {
        if (!telex.isEmpty) {
            telex.reset()
            currentInputConnection?.finishComposingText()
        }
    }

    /** Xóa: nếu đang gõ dở một từ Telex thì bỏ phím cuối của từ đó, ngược lại xóa ký tự như bình thường. */
    private fun handleDelete() {
        if (searchActive) { searchText = searchText.dropLast(1); updateSearchBar(); return }
        if (!telex.isEmpty) {
            telex.backspace()
            currentInputConnection?.setComposingText(if (telex.isEmpty) "" else telex.text(), 1)
            lastComposeAt = SystemClock.elapsedRealtime()
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun toggleShift() {
        shift = when (shift) { 0 -> 1; 1 -> 2; else -> 0 }
        refreshShift()
    }

    /** Dịch con trỏ sang trái / phải một ký tự (kết thúc chữ Telex đang gõ dở trước). */
    private fun moveCursor(dir: Int) {
        finishComposing()
        sendDownUpKeyEvents(if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
        if (spaceStyle.swipeHaptic) keyHaptic()
    }

    private fun bindSpace(v: View) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var lastX = 0f
        var swiping = false
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    lastX = e.x
                    swiping = false
                    keyClick()
                    keyHaptic()
                    view.isPressed = true
                    view.drawableHotspotChanged(e.x, e.y)
                    touchDown(view, e)
                }
                MotionEvent.ACTION_MOVE -> {
                    val sp = spaceStyle
                    if (sp.swipe && !searchActive) {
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
                    touchUp(view)
                    val inside = e.x >= 0f && e.x <= view.width && e.y >= 0f && e.y <= view.height
                    if (!swiping && inside) type(" ")
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    touchUp(view)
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
