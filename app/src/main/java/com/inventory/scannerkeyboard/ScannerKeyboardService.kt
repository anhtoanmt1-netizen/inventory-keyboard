package com.inventory.scannerkeyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.SharedPreferences
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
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
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.util.concurrent.ExecutorService
import kotlin.math.abs
import java.util.concurrent.Executors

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
    private lateinit var tvHeightPx: TextView        // giá trị chiều cao (px) cạnh thanh kéo; nhấn đúp để nhập
    private lateinit var btnHeightLock: ImageView    // khóa chiều cao của bảng đang hiện (Scan / Bàn phím riêng)
    private var heightKeypad: HeightKeypad? = null
    private var lastPxTap = 0L
    private lateinit var creditView: CreditView
    private var creditRaw = "\u0000"
    private var btnMap: Map<String, ImageView> = emptyMap()
    private var customKeys: Set<String> = emptySet()   // nút đang dùng ảnh PNG riêng (không đổi biểu tượng theo trạng thái)
    private var toolKeys: List<String> = emptyList()   // nút trong nhóm Công cụ theo bố cục hiện tại
    private var toolsMode = 0                          // 0 danh sách công cụ, 1 chọn nhanh âm thanh
    private var clipViewer: ClipViewer? = null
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
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analyzer = BarcodeAnalyzer({ SystemClock.elapsedRealtime() < busyUntil }, { code -> onCode(code) }, { prefs.scanFormats })

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var starting = false
    private var scanning = false
    private var torchOn = false
    private var windowVisible = false
    private var flyoutOpen = false

    private val lastSeen = HashMap<String, Long>() // chống trùng: chỉ chứa các mã đã được nhận
    @Volatile private var busyUntil = 0L            // đang rung / chờ độ nhạy: chưa nhận mã mới
    private var lastActivity = 0L                    // lần quét / bật camera gần nhất (cho tự tắt khi rảnh)
    private var tone: ToneGenerator? = null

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

    /** Tự tắt camera khi không quét trong thời gian cài đặt (mặc định tắt tính năng này). */
    private val idleCheck = object : Runnable {
        override fun run() {
            val limit = prefs.idleOffSec
            if (scanning && limit > 0 && SystemClock.elapsedRealtime() - lastActivity > limit * 1000L) {
                stopCamera()
                say("Camera đã tự tắt để tiết kiệm pin. Mở lại: biểu tượng công cụ → camera")
            } else if (scanning) {
                handler.postDelayed(this, 5000)
            }
        }
    }

    /** Màn hình tắt → tắt camera ngay; mở khóa → bật lại nếu bàn phím vẫn đang hiện. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { stopCamera(); resetModePending = true; applyDefaultMode() }
                Intent.ACTION_USER_PRESENT ->
                    if (windowVisible && mode == 0 && prefs.autoStart && root != null) startCamera()
            }
        }
    }

    private val KEY_ROW_MIN = 36
    private val KEY_ROW_MAX = 72
    private val CLIP_MIN = 120
    private val CLIP_MAX = 420

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.CREATED
        prefs = Prefs(this)
        getSharedPreferences(Prefs.NAME, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        getSharedPreferences(ThemeStore.NAME, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
        vn = true
        clipStore = ClipStore(this)
        try {
            clipMgr = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipMgr?.addPrimaryClipChangedListener(clipListener)
        } catch (_: Throwable) { }
        try {
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
            ContextCompat.registerReceiver(this, screenReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (_: Throwable) { }
    }

    // =====================================================================
    //  CLIPBOARD
    // =====================================================================
    private lateinit var clipStore: ClipStore
    private var clipPanel: ClipPanel? = null
    private var clipMgr: ClipboardManager? = null
    private var ignoreClipUntil = 0L
    private var lastImageUri = ""
    private var lastTextSig = ""
    private val ioExec: ExecutorService = Executors.newSingleThreadExecutor()
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { ingestClipboard() }

    /** Đọc nội dung vừa sao chép (văn bản hoặc hình ảnh) và lưu vào kho Clipboard. */
    private fun ingestClipboard(fromShow: Boolean = false) {
        if (SystemClock.elapsedRealtime() < ignoreClipUntil) return
        val mgr = clipMgr ?: return
        try {
            val clip = mgr.primaryClip ?: return
            if (clip.itemCount == 0) return
            val desc = clip.description
            if (Build.VERSION.SDK_INT >= 33 && desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            val item = clip.getItemAt(0)
            val uri = item.uri
            if (uri != null && desc != null && desc.hasMimeType("image/*")) {
                val key = uri.toString()
                if (key == lastImageUri) return
                lastImageUri = key
                val mime = desc.getMimeType(0)
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val out = clipStore.newImageFile(ext)
                val resolver = contentResolver
                ioExec.execute {
                    var ok = false
                    try {
                        resolver.openInputStream(uri)?.use { input ->
                            out.outputStream().use { o ->
                                val buf = ByteArray(16 * 1024)
                                var total = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > 12L * 1024 * 1024) throw java.io.IOException("ảnh quá lớn")
                                    o.write(buf, 0, n)
                                }
                            }
                            ok = out.length() > 0
                        }
                    } catch (_: Throwable) { }
                    if (ok) handler.post { clipStore.addImage(out.name); clipPanel?.refresh() } else out.delete()
                }
            } else {
                val text = item.coerceToText(this)?.toString() ?: return
                val sig = "${text.length}:${text.hashCode()}"
                // Khi chỉ là mở bàn phím: bỏ qua nếu nội dung này đã được lưu rồi (tránh mục đã xóa tự quay lại)
                if (fromShow && sig == lastTextSig) return
                lastTextSig = sig
                if (clipStore.addText(text)) clipPanel?.refresh()
            }
        } catch (_: Throwable) { }
    }

    /** Dán một mục Clipboard vào ô đang nhập. */
    private fun pasteClip(item: ClipItem) {
        val ic = currentInputConnection
        if (ic == null) { Toast.makeText(this, "Không có ô nhập nào đang được chọn.", Toast.LENGTH_SHORT).show(); return }
        if (item.type == ClipStore.TYPE_TEXT) {
            finishComposing()
            ic.commitText(item.text, 1)
            return
        }
        val file = clipStore.imageFile(item)
        if (file == null || !file.exists()) { Toast.makeText(this, "Không tìm thấy file ảnh.", Toast.LENGTH_SHORT).show(); return }
        val mime = when (file.extension.lowercase()) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; else -> "image/jpeg" }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.clipfiles", file)
            val ei = currentInputEditorInfo
            val accepted = ei != null && EditorInfoCompat.getContentMimeTypes(ei).any { ClipDescription.compareMimeTypes(mime, it) }
            if (accepted) {
                val info = InputContentInfoCompat(uri, ClipDescription("clip", arrayOf(mime)), null)
                val flags = if (Build.VERSION.SDK_INT >= 25) InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
                if (InputConnectionCompat.commitContent(ic, ei!!, info, flags, null)) return
            }
            // Ô nhập không nhận ảnh trực tiếp: đặt ảnh lên khay nhớ tạm để người dùng dán bằng thao tác của ứng dụng đó.
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newUri(contentResolver, "clip", uri))
            Toast.makeText(this, "Ô này không nhận ảnh trực tiếp. Ảnh đã được sao chép, hãy chạm giữ ô nhập và chọn Dán.", Toast.LENGTH_LONG).show()
        } catch (_: Throwable) {
            Toast.makeText(this, "Không dán được ảnh.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Mở bảng xem nội dung đầy đủ của một mục Clipboard (nút con mắt). */
    private fun showClipViewer(item: ClipItem) {
        val viewer = clipViewer ?: ClipViewer(this, clipStore, object : ClipViewer.Host {
            override fun paste(item: ClipItem) { pasteClip(item); clipStore.touch(item.id); clipPanel?.refresh() }
            override fun copy(item: ClipItem) = copyClipToSystem(item)
            override fun copyText(text: String) = copyTextToSystem(text)
            override fun changed() { clipPanel?.refresh(true) }
        }).also { clipViewer = it }
        viewer.show(item)
    }

    /** Sao chép một đoạn chữ lên khay nhớ tạm của máy (không tự lưu lại thành mục mới). */
    private fun copyTextToSystem(text: String) {
        if (text.isEmpty()) return
        try {
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("clip", text))
            Toast.makeText(this, "Đã sao chép đoạn đã chọn.", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(this, "Không sao chép được.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Sao chép một mục Clipboard lên khay nhớ tạm của máy (không tự lưu lại thành mục mới). */
    private fun copyClipToSystem(item: ClipItem) {
        try {
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            if (item.type == ClipStore.TYPE_TEXT) {
                cm.setPrimaryClip(ClipData.newPlainText("clip", item.text))
            } else {
                val file = clipStore.imageFile(item)
                if (file == null || !file.exists()) { Toast.makeText(this, "Không tìm thấy file ảnh.", Toast.LENGTH_SHORT).show(); return }
                val uri = FileProvider.getUriForFile(this, "$packageName.clipfiles", file)
                cm.setPrimaryClip(ClipData.newUri(contentResolver, "clip", uri))
            }
            Toast.makeText(this, "Đã sao chép.", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(this, "Không sao chép được.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Nạp kiểu chữ và hiệu ứng dòng "Created by" nếu đã thay đổi trong Tùy chọn cho nhà phát triển. */
    private fun refreshCredit() {
        if (!::creditView.isInitialized) return
        val raw = prefs.creditJson
        if (raw != creditRaw) {
            creditRaw = raw
            creditView.setStyle(CreditStyle.fromJson(raw))
        }
    }

    /** Gõ trực tiếp ảnh vào ô đang nhập (nếu ô đó nhận ảnh). Trả về true nếu gửi được. */
    private fun commitImageDirect(file: java.io.File): Boolean {
        val ic = currentInputConnection ?: return false
        val ei = currentInputEditorInfo ?: return false
        val mime = when (file.extension.lowercase()) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; else -> "image/jpeg" }
        return try {
            if (EditorInfoCompat.getContentMimeTypes(ei).none { ClipDescription.compareMimeTypes(mime, it) }) return false
            val uri = FileProvider.getUriForFile(this, "$packageName.clipfiles", file)
            val info = InputContentInfoCompat(uri, ClipDescription("clip", arrayOf(mime)), null)
            val flags = if (Build.VERSION.SDK_INT >= 25) InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
            InputConnectionCompat.commitContent(ic, ei, info, flags, null)
        } catch (_: Throwable) { false }
    }

    /**
     * Gửi tất cả các mục đã chọn trong một lần thao tác, đúng thứ tự danh sách truyền vào
     * (là thứ tự người dùng đã chọn). Văn bản chèn bằng commitText, hình ảnh gửi bằng commitContent.
     * Hai mục văn bản liền nhau được ngăn cách bằng một dấu xuống dòng để không dính vào nhau.
     */
    private fun pasteClips(items: List<ClipItem>) {
        if (items.isEmpty()) return
        if (currentInputConnection == null) {
            Toast.makeText(this, "Không có ô nhập nào đang được chọn.", Toast.LENGTH_SHORT).show(); return
        }
        finishComposing()
        val queue = ArrayList(items)
        var failedImages = 0
        var prevWasText = false
        val stepDelay = 220L // để ứng dụng đích kịp nhận từng mục, nhất là ảnh

        fun finish() {
            if (failedImages > 0) Toast.makeText(
                this,
                if (failedImages == queue.count { it.type == ClipStore.TYPE_IMAGE })
                    "Ô này không nhận ảnh trực tiếp nên không gửi được ảnh. Hãy dán từng ảnh bằng cách chạm vào ảnh."
                else "Có $failedImages ảnh không gửi được vì ô này không nhận ảnh.",
                Toast.LENGTH_LONG
            ).show()
        }

        fun step(i: Int) {
            if (i >= queue.size) { finish(); return }
            val ic = currentInputConnection
            if (ic == null) { finish(); return }
            val item = queue[i]
            var sent = false
            if (item.type == ClipStore.TYPE_TEXT) {
                ic.commitText(if (prevWasText) "\n" + item.text else item.text, 1)
                prevWasText = true
                sent = true
            } else {
                val f = clipStore.imageFile(item)
                if (f != null && f.exists() && commitImageDirect(f)) sent = true else failedImages++
                prevWasText = false
            }
            if (i + 1 < queue.size) handler.postDelayed({ step(i + 1) }, if (sent) stepDelay else 0L) else finish()
        }
        step(0)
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
        updateHeightBar()
    }

    private fun endSearch() {
        if (!searchActive) return
        searchActive = false
        searchBar.visibility = View.GONE
        panelType.visibility = View.GONE
        panelClipHost.visibility = View.VISIBLE
        clipPanel?.setQuery(searchText)
        updateHeightBar()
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

        tvHeightPx = v.findViewById(R.id.tvHeightPx)
        btnHeightLock = v.findViewById(R.id.btnHeightLock)
        setupDragHandle(v.findViewById(R.id.dragHandle))
        setupHeightControls()
        // Chiều cao thực tế của bàn phím đổi (kéo, nhập, đổi chế độ...) thì số px hiển thị đổi theo đúng giá trị đo được
        v.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) updateHeightBar()
            applyDefaultHeightOnce()
        }
        buildTypePanel()
        v.findViewById<View>(R.id.btnSearchDone).setOnClickListener { endSearch() }
        clipPanel?.release()
        clipPanel = ClipPanel(this, clipStore, object : ClipPanel.Callbacks {
            override fun onPaste(item: ClipItem) = pasteClip(item)
            override fun onPasteAll(items: List<ClipItem>) = pasteClips(items)
            override fun onSearch() = startSearch()
            override fun onSearchCleared() { searchText = "" }
            override fun onView(item: ClipItem) = showClipViewer(item)
        }).also {
            it.setListHeight(dp(prefs.clipHeightDp.coerceIn(CLIP_MIN, CLIP_MAX)))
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
            if (scanning) stopCamera() else startCamera(); afterToolUse("cam")
        }
        bind(m.getValue("flash"), hint("flash")) { toggleTorch(); afterToolUse("flash") }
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
                if (locked) showHint("Chiều cao đang bị khóa. Chạm biểu tượng khóa bên phải để mở.")
            }
            if (locked) return@setOnTouchListener true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    startY = e.rawY
                    startCam = cameraBox.height
                    startRow = rowHeightPx()
                    startClip = clipPanel?.listHeight ?: dp(230)
                    lastTickPx = adjustablePx()
                    if (mode == 0) showHint("Kéo lên để tăng, kéo xuống để giảm chiều cao khung quét.")
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = startY - e.rawY
                    when {
                        mode == 0 -> {
                            cameraBox.layoutParams.height = (startCam + dy).toInt().coerceIn(dp(120), dp(420))
                            cameraBox.requestLayout()
                        }
                        typing() -> {
                            // 5 hàng phím: chia đều độ chênh cho từng hàng
                            val h = (startRow + dy / 5f).toInt().coerceIn(dp(KEY_ROW_MIN), dp(KEY_ROW_MAX))
                            for (i in 0 until panelType.childCount) panelType.getChildAt(i).layoutParams.height = h
                            panelType.requestLayout()
                        }
                        else -> clipPanel?.setListHeight((startClip + dy).toInt().coerceIn(dp(CLIP_MIN), dp(CLIP_MAX)))
                    }
                    updateHeightBar()
                    // Rung nhẹ mỗi khi giá trị đổi thêm ~3dp (không rung dồn từng px)
                    val now = adjustablePx()
                    if (kotlin.math.abs(now - lastTickPx) >= dp(3)) { lastTickPx = now; SeekAssist.tick(this) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val density = resources.displayMetrics.density
                    when {
                        mode == 0 -> prefs.cameraHeightDp = (cameraBox.height / density).toInt().coerceIn(120, 420)
                        typing() -> if (panelType.childCount > 0) {
                            val px = panelType.getChildAt(0).layoutParams.height
                            prefs.keyRowDp = (px / density / autoRowScale()).toInt().coerceIn(KEY_ROW_MIN, KEY_ROW_MAX)
                        }
                        else -> clipPanel?.let { prefs.clipHeightDp = (it.listHeight / density).toInt().coerceIn(CLIP_MIN, CLIP_MAX) }
                    }
                }
            }
            true
        }
    }

    // ----- Hiển thị px / nhập chính xác / khóa chiều cao (riêng từng bảng: Scan, Bàn phím, Clipboard) -----
    /** 0 = Scan, 1 = Bàn phím, 2 = Clipboard. */
    private fun heightKind(): Int = if (mode == 0) 0 else if (typing()) 1 else 2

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
        0 -> cameraBox.layoutParams.height.let { if (it > 0) it else cameraBox.height }
        1 -> {
            val n = panelType.childCount
            if (n == 0) 0 else (0 until n).fold(0) { acc, i -> acc + (panelType.getChildAt(i).layoutParams.height.takeIf { h -> h > 0 } ?: rowHeightPx()) }
        }
        else -> clipPanel?.listHeight ?: 0
    }

    /** Khoảng điều chỉnh được của [adjustablePx] (px). */
    private fun adjustableRange(): IntRange = when (heightKind()) {
        0 -> dp(120)..dp(420)
        1 -> { val n = panelType.childCount.coerceAtLeast(1); n * dp(KEY_ROW_MIN)..n * dp(KEY_ROW_MAX) }
        else -> dp(CLIP_MIN)..dp(CLIP_MAX)
    }

    /** Phần cố định (px) = tổng chiều cao thực tế của bàn phím trừ phần điều chỉnh được. */
    private fun fixedOverheadPx(): Int = ((root?.height ?: 0) - adjustablePx()).coerceAtLeast(0)

    /**
     * Giá trị px hiển thị / nhập: TỔNG chiều cao thực tế của bàn phím, từ mép dưới cùng đến mép trên cùng, đo trực tiếp
     * từ khung nhìn. Nhờ vậy cùng một con số thì cả ba bảng (Scan, Bàn phím, Clipboard) cao đúng bằng nhau.
     */
    private fun curPanelHeightPx(): Int = (root?.height ?: 0).let { if (it > 0) it else adjustablePx() }

    /** Thông báo ngắn: bảng Scan có dòng gợi ý riêng, hai bảng kia dùng Toast. */
    private fun heightMsg(msg: String) {
        if (heightKind() == 0) showHint(msg) else Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun updateHeightBar() {
        if (!::tvHeightPx.isInitialized) return
        tvHeightPx.visibility = View.VISIBLE
        btnHeightLock.visibility = View.VISIBLE
        tvHeightPx.text = "${curPanelHeightPx()} px"
        val locked = isHeightLocked()
        btnHeightLock.setImageResource(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
        btnHeightLock.setColorFilter(ContextCompat.getColor(this, if (locked) R.color.accent else R.color.muted))
        tvHeightPx.alpha = if (locked) 0.7f else 1f
    }

    private fun setupHeightControls() {
        btnHeightLock.setOnClickListener {
            when (heightKind()) {
                0 -> prefs.lockScanHeight = !prefs.lockScanHeight
                1 -> prefs.lockKbHeight = !prefs.lockKbHeight
                else -> prefs.lockClipHeight = !prefs.lockClipHeight
            }
            keyHaptic()
            updateHeightBar()
            heightMsg(if (isHeightLocked()) "Đã khóa chiều cao ${heightName()}." else "Đã mở khóa chiều cao ${heightName()}.")
        }
        // Nhấn đúp vào giá trị px để nhập chiều cao mong muốn
        tvHeightPx.setOnClickListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastPxTap <= 320L) { lastPxTap = 0L; openHeightInput() } else lastPxTap = now
        }
    }

    /** Chiều cao mặc định (tổng, px) của cả 3 bảng: cài mới thì mỗi bảng được đặt về đúng mức này một lần khi hiện lần đầu. */
    private val DEFAULT_TOTAL_PX = 1250
    private var defaultHeightBusy = false

    private fun applyDefaultHeightOnce() {
        if (defaultHeightBusy || (root?.height ?: 0) <= 0) return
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
        val kp = heightKeypad ?: HeightKeypad(this).also { heightKeypad = it }
        val over = fixedOverheadPx()
        val r = adjustableRange()
        kp.show("Chiều cao ${heightName()} (tổng)", over + r.first, over + r.last, curPanelHeightPx()) { applyHeightPx(it) }
    }

    /** Đặt TỔNG chiều cao bàn phím theo giá trị px đã nhập: trừ phần cố định rồi giao phần còn lại cho bảng đang hiện. */
    private fun applyHeightPx(totalPx: Int) {
        val density = resources.displayMetrics.density
        val r = adjustableRange()
        val adj = (totalPx - fixedOverheadPx()).coerceIn(r.first, r.last)
        when (heightKind()) {
            0 -> {
                cameraBox.layoutParams.height = adj
                cameraBox.requestLayout()
                prefs.cameraHeightDp = (adj / density).toInt().coerceIn(120, 420)
            }
            1 -> {
                val n = panelType.childCount
                if (n > 0) {
                    // Chia đều cho các hàng; phần dư rải thêm 1px cho các hàng đầu để tổng đúng từng px
                    val base = adj / n
                    val rem = adj % n
                    for (i in 0 until n) panelType.getChildAt(i).layoutParams.height = base + if (i < rem) 1 else 0
                    panelType.requestLayout()
                    prefs.keyRowDp = (base / density / autoRowScale()).toInt().coerceIn(KEY_ROW_MIN, KEY_ROW_MAX)
                }
            }
            else -> {
                clipPanel?.setListHeight(adj)
                prefs.clipHeightDp = (adj / density).toInt().coerceIn(CLIP_MIN, CLIP_MAX)
            }
        }
        SeekAssist.tick(this)
        updateHeightBar()
    }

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
        sel("cam", scanning)
        sel("flash", torchOn)
        sel("keepOn", prefs.keepScreenOn)
        sel("dim", prefs.dimScreen)
        sel("autoEnter", prefs.sendEnter)
        sel("sound", prefs.keySound)
        sel("tools", flyoutOpen)
        sel("scan", mode == 0)
        sel("type", mode == 1)
        sel("clip", mode == 2)
        if ("cam" !in customKeys) btnMap["cam"]?.setImageResource(if (scanning) R.drawable.ic_camera else R.drawable.ic_camera_off)
        if ("sound" !in customKeys) btnMap["sound"]?.setImageResource(if (prefs.keySound) R.drawable.ic_volume else R.drawable.ic_volume_off)
        if ("tools" !in customKeys) btnMap["tools"]?.setImageResource(if (flyoutOpen) R.drawable.ic_close else R.drawable.ic_tune)
        overlay.active = scanning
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
        if (m != 0) stopCamera() else if (prefs.autoStart && !scanning) startCamera()
        if (m == 2) clipPanel?.onShown()
        updateUi()
        updateHeightBar()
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
        lastSeen.clear()
        // Chỉ về bảng GÕ PHÍM khi người dùng đã rời ứng dụng thật sự (xem applyDefaultMode). Bàn phím ẩn / hiện thoáng qua
        // (ví dụ sau mỗi lần quét, mã được nhập kèm Enter) thì giữ nguyên bảng đang dùng để quét liên tục.
        val away = hiddenAt != 0L && SystemClock.elapsedRealtime() - hiddenAt > AWAY_RESET_MS
        if (resetModePending || away) applyDefaultMode()
        resetModePending = false
        hiddenAt = 0L
        syncFromSettings()
        if (prefs.keySound) sounds()
        ingestClipboard(true) // lấy nội dung đã sao chép trong lúc bàn phím chưa chạy
        applyScreenFlags(true)
        if (mode == 0 && prefs.autoStart && !scanning && root != null) startCamera()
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
        clipViewer?.dismiss()
        heightKeypad?.dismiss()
        confirmDialog?.dismiss()
        stopCamera()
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
        stopCamera()
        registry.currentState = Lifecycle.State.DESTROYED
        analyzer.close()
        executor.shutdown()
        tone?.release()
        soundHolder?.release()
        try { clipMgr?.removePrimaryClipChangedListener(clipListener) } catch (_: Throwable) { }
        clipPanel?.release()
        clipViewer?.dismiss()
        heightKeypad?.dismiss()
        if (::toolsBox.isInitialized) hideToolsPanel()
        dockTop?.release(); dockBottom?.release(); dockTools?.release()
        ioExec.shutdown()
        super.onDestroy()
    }

    // =====================================================================
    //  CAMERA
    // =====================================================================
    private fun startCamera() {
        if (starting || scanning || root == null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            say("Chưa có quyền camera. Chạm để mở ứng dụng cấp quyền.")
            tvStatus.setOnClickListener {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        starting = true
        say("Đang mở camera…")
        if (!registry.currentState.isAtLeast(Lifecycle.State.STARTED)) registry.currentState = Lifecycle.State.RESUMED
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                p.unbindAll()
                // Preview và phân tích dùng CÙNG độ phân giải 1280x720: camera chạy gọn hơn (đỡ nóng),
                // còn ảnh đưa vào nhận diện vẫn y như trước nên độ nhạy không đổi.
                val selector = ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                ).build()
                val preview = Preview.Builder().setResolutionSelector(selector).build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(selector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor, analyzer)
                camera = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                scanning = true
                lastActivity = SystemClock.elapsedRealtime()
                handler.removeCallbacks(idleCheck)
                if (prefs.idleOffSec > 0) handler.postDelayed(idleCheck, 5000)
                say("Đang quét… đưa mã vào khung")
            } catch (e: Exception) {
                scanning = false
                say("Không mở được camera: ${e.message ?: "lỗi không xác định"}")
            } finally {
                starting = false
                updateUi()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        handler.removeCallbacks(idleCheck)
        try { camera?.cameraControl?.enableTorch(false) } catch (_: Exception) { }
        try { provider?.unbindAll() } catch (_: Exception) { }
        camera = null
        scanning = false
        torchOn = false
        if (::tvStatus.isInitialized) say("Camera tắt")
        updateUi()
    }

    private fun toggleTorch() {
        val cam = camera
        if (cam == null) { say("Hãy bật camera trước."); return }
        if (!cam.cameraInfo.hasFlashUnit()) { say("Thiết bị không hỗ trợ đèn flash."); return }
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        say(if (torchOn) "Flash: BẬT" else "Flash: TẮT")
        updateUi()
    }

    // =====================================================================
    //  XỬ LÝ MÃ QUÉT
    // =====================================================================
    private fun onCode(code: String) {
        val now = SystemClock.elapsedRealtime()

        // Mã đã nhận mà vẫn còn trong khung: làm mới mốc thời gian (chống trùng, không khóa vĩnh viễn).
        val last = lastSeen[code]
        if (last != null) lastSeen[code] = now

        // Đang rung / đang chờ độ nhạy: chưa nhận mã mới (camera vẫn chạy, quét liên tục).
        if (now < busyUntil) return
        if (last != null && now - last < prefs.debounceMs) return

        val ic = currentInputConnection
        if (ic == null) { say("Không có ô nhập nào đang được chọn."); return }

        if (lastSeen.size > 200) lastSeen.entries.removeAll { now - it.value > 30_000 }

        val vibMs = if (prefs.vibrate) prefs.vibrateMs.coerceIn(0, 2000) else 0
        val enterDelay = if (prefs.sendEnter) prefs.enterDelayMs.coerceIn(0, 1000) else 0
        // Chỉ quét tiếp sau khi: rung xong + Enter đã gửi + thêm thời gian "độ nhạy".
        busyUntil = now + maxOf(vibMs, enterDelay + 100) + prefs.scanDelayMs.coerceIn(0, 5000)
        // Trong lúc chờ, camera không nhận diện (đỡ tốn pin) nên mốc "đã thấy" tính từ lúc hết chờ.
        lastSeen[code] = busyUntil
        lastActivity = now

        finishComposing()
        ic.commitText(code, 1)
        if (prefs.sendEnter) {
            handler.postDelayed({ sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }, enterDelay.toLong()) // đúng 1 Enter cho mỗi mã
        }
        feedback(vibMs)
        overlay.flashSuccess()
        say("✔ $code")
    }

    private fun feedback(vibMs: Int) {
        if (prefs.beep) {
            try {
                if (tone == null) tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
            } catch (_: Exception) { }
        }
        if (vibMs > 0) {
            Haptics.pulse(this, vibMs.toLong())
        }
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
        updateHeightBar()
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
