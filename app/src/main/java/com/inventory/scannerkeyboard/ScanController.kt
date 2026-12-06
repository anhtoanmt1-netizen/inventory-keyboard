package com.inventory.scannerkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.inputmethod.InputConnection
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
import java.util.concurrent.Executors

/**
 * Camera + quét mã + phản hồi sau khi quét (nhập mã, gửi Enter, bíp, rung).
 *
 * Được tách nguyên văn từ ScannerKeyboardService: không đổi logic quét, chống trùng, độ trễ, cấu hình camera
 * 1280x720 hay thứ tự thao tác trong [onCode]. Phần giao diện (dòng trạng thái, khung quét, nút) vẫn do service
 * đảm nhiệm và được gọi lại qua [Host].
 */
class ScanController(
    private val svc: InputMethodService,
    private val prefs: Prefs,
    private val owner: LifecycleOwner,
    private val registry: LifecycleRegistry,
    private val host: Host
) {
    /** Những việc controller cần service (giao diện, ô nhập) làm hộ. */
    interface Host {
        /** Đã có khung nhìn bàn phím chưa (root != null). */
        fun hasView(): Boolean
        fun cameraPreview(): PreviewView
        fun say(text: String)
        fun updateUi()
        fun finishComposing()
        fun inputConnection(): InputConnection?
        fun sendEnterKey()
        fun flashSuccess()
        /** Chưa có quyền camera: gắn thao tác chạm vào dòng trạng thái để mở ứng dụng cấp quyền. */
        fun onCameraPermissionMissing()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analyzer = BarcodeAnalyzer({ SystemClock.elapsedRealtime() < busyUntil }, { code -> onCode(code) }, { prefs.scanFormats })

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var starting = false
    private var scanning = false
    private var torchOn = false

    private val lastSeen = HashMap<String, Long>() // chống trùng: chỉ chứa các mã đã được nhận
    @Volatile private var busyUntil = 0L            // đang rung / chờ độ nhạy: chưa nhận mã mới
    private var lastActivity = 0L                    // lần quét / bật camera gần nhất (cho tự tắt khi rảnh)
    private var tone: ToneGenerator? = null

    val isScanning: Boolean get() = scanning
    val isTorchOn: Boolean get() = torchOn

    /** Bàn phím hiện lại: quên các mã đã thấy để quét lại được ngay. */
    fun resetSeen() { lastSeen.clear() }

    /** Dọn khi service bị hủy (gọi sau [stopCamera]). */
    fun release() {
        handler.removeCallbacksAndMessages(null)
        analyzer.close()
        executor.shutdown()
        tone?.release()
    }

    /** Tự tắt camera khi không quét trong thời gian cài đặt (mặc định tắt tính năng này). */
    private val idleCheck = object : Runnable {
        override fun run() {
            val limit = prefs.idleOffSec
            if (scanning && limit > 0 && SystemClock.elapsedRealtime() - lastActivity > limit * 1000L) {
                stopCamera()
                host.say("Camera đã tự tắt để tiết kiệm pin. Mở lại: biểu tượng công cụ → camera")
            } else if (scanning) {
                handler.postDelayed(this, 5000)
            }
        }
    }

    // =====================================================================
    //  CAMERA
    // =====================================================================
    fun startCamera() {
        if (starting || scanning || !host.hasView()) return
        if (ContextCompat.checkSelfPermission(svc, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            host.say("Chưa có quyền camera. Chạm để mở ứng dụng cấp quyền.")
            host.onCameraPermissionMissing()
            return
        }
        starting = true
        host.say("Đang mở camera…")
        if (!registry.currentState.isAtLeast(Lifecycle.State.STARTED)) registry.currentState = Lifecycle.State.RESUMED
        val future = ProcessCameraProvider.getInstance(svc)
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
                preview.setSurfaceProvider(host.cameraPreview().surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(selector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor, analyzer)
                camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                scanning = true
                lastActivity = SystemClock.elapsedRealtime()
                handler.removeCallbacks(idleCheck)
                if (prefs.idleOffSec > 0) handler.postDelayed(idleCheck, 5000)
                host.say("Đang quét… đưa mã vào khung")
            } catch (e: Exception) {
                scanning = false
                host.say("Không mở được camera: ${e.message ?: "lỗi không xác định"}")
            } finally {
                starting = false
                host.updateUi()
            }
        }, ContextCompat.getMainExecutor(svc))
    }

    fun stopCamera() {
        handler.removeCallbacks(idleCheck)
        try { camera?.cameraControl?.enableTorch(false) } catch (_: Exception) { }
        try { provider?.unbindAll() } catch (_: Exception) { }
        camera = null
        scanning = false
        torchOn = false
        host.say("Camera tắt")
        host.updateUi()
    }

    fun toggleTorch() {
        val cam = camera
        if (cam == null) { host.say("Hãy bật camera trước."); return }
        if (!cam.cameraInfo.hasFlashUnit()) { host.say("Thiết bị không hỗ trợ đèn flash."); return }
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        host.say(if (torchOn) "Flash: BẬT" else "Flash: TẮT")
        host.updateUi()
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

        val ic = host.inputConnection()
        if (ic == null) { host.say("Không có ô nhập nào đang được chọn."); return }

        if (lastSeen.size > 200) lastSeen.entries.removeAll { now - it.value > 30_000 }

        val vibMs = if (prefs.vibrate) prefs.vibrateMs.coerceIn(0, 2000) else 0
        val enterDelay = if (prefs.sendEnter) prefs.enterDelayMs.coerceIn(0, 1000) else 0
        // Chỉ quét tiếp sau khi: rung xong + Enter đã gửi + thêm thời gian "độ nhạy".
        busyUntil = now + maxOf(vibMs, enterDelay + 100) + prefs.scanDelayMs.coerceIn(0, 5000)
        // Trong lúc chờ, camera không nhận diện (đỡ tốn pin) nên mốc "đã thấy" tính từ lúc hết chờ.
        lastSeen[code] = busyUntil
        lastActivity = now

        host.finishComposing()
        ic.commitText(code, 1)
        if (prefs.sendEnter) {
            handler.postDelayed({ host.sendEnterKey() }, enterDelay.toLong()) // đúng 1 Enter cho mỗi mã
        }
        feedback(vibMs)
        host.flashSuccess()
        host.say("✔ $code")
    }

    private fun feedback(vibMs: Int) {
        if (prefs.beep) {
            try {
                if (tone == null) tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
            } catch (_: Exception) { }
        }
        if (vibMs > 0) {
            Haptics.pulse(svc, vibMs.toLong())
        }
    }
}
