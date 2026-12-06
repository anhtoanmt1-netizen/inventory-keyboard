package com.inventory.scannerkeyboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Logic Clipboard của bàn phím: thu nội dung vừa sao chép vào kho ([ClipStore]), dán một hoặc nhiều mục vào ô đang nhập,
 * sao chép ngược lên khay nhớ tạm và mở bảng xem đầy đủ ([ClipViewer]).
 *
 * Được tách nguyên văn từ ScannerKeyboardService. Bảng danh sách ([ClipPanel]) là phần giao diện nên vẫn do service
 * dựng và giữ; controller chỉ báo cần làm mới qua [Host].
 */
class ClipController(
    private val svc: InputMethodService,
    private val host: Host
) {
    /** Những việc controller cần service (ô nhập, giao diện) làm hộ. */
    interface Host {
        fun inputConnection(): InputConnection?
        fun editorInfo(): EditorInfo?
        fun finishComposing()
        /** Làm mới danh sách Clipboard (force = dựng lại hẳn). */
        fun refreshPanel(force: Boolean)
    }

    val store: ClipStore = ClipStore(svc)

    private val handler = Handler(Looper.getMainLooper())
    private var clipViewer: ClipViewer? = null
    private var clipMgr: ClipboardManager? = null
    private var ignoreClipUntil = 0L
    private var lastImageUri = ""
    private var lastTextSig = ""
    private val ioExec: ExecutorService = Executors.newSingleThreadExecutor()
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { ingestClipboard() }

    /** Bắt đầu theo dõi khay nhớ tạm của máy (gọi ở onCreate của service). */
    fun register() {
        try {
            clipMgr = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipMgr?.addPrimaryClipChangedListener(clipListener)
        } catch (_: Throwable) { }
    }

    /** Dọn khi service bị hủy. */
    fun release() {
        handler.removeCallbacksAndMessages(null)
        try { clipMgr?.removePrimaryClipChangedListener(clipListener) } catch (_: Throwable) { }
        clipViewer?.dismiss()
        ioExec.shutdown()
    }

    /** Đóng bảng xem nội dung (khi bàn phím ẩn). */
    fun dismissViewer() { clipViewer?.dismiss() }

    /** Đọc nội dung vừa sao chép (văn bản hoặc hình ảnh) và lưu vào kho Clipboard. */
    fun ingestClipboard(fromShow: Boolean = false) {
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
                val out = store.newImageFile(ext)
                val resolver = svc.contentResolver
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
                    if (ok) handler.post { store.addImage(out.name); host.refreshPanel(false) } else out.delete()
                }
            } else {
                val text = item.coerceToText(svc)?.toString() ?: return
                val sig = "${text.length}:${text.hashCode()}"
                // Khi chỉ là mở bàn phím: bỏ qua nếu nội dung này đã được lưu rồi (tránh mục đã xóa tự quay lại)
                if (fromShow && sig == lastTextSig) return
                lastTextSig = sig
                if (store.addText(text)) host.refreshPanel(false)
            }
        } catch (_: Throwable) { }
    }

    /** Dán một mục Clipboard vào ô đang nhập. */
    fun pasteClip(item: ClipItem) {
        val ic = host.inputConnection()
        if (ic == null) { Toast.makeText(svc, "Không có ô nhập nào đang được chọn.", Toast.LENGTH_SHORT).show(); return }
        if (item.type == ClipStore.TYPE_TEXT) {
            host.finishComposing()
            ic.commitText(item.text, 1)
            return
        }
        val file = store.imageFile(item)
        if (file == null || !file.exists()) { Toast.makeText(svc, "Không tìm thấy file ảnh.", Toast.LENGTH_SHORT).show(); return }
        val mime = when (file.extension.lowercase()) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; else -> "image/jpeg" }
        try {
            val uri = FileProvider.getUriForFile(svc, "${svc.packageName}.clipfiles", file)
            val ei = host.editorInfo()
            val accepted = ei != null && EditorInfoCompat.getContentMimeTypes(ei).any { ClipDescription.compareMimeTypes(mime, it) }
            if (accepted) {
                val info = InputContentInfoCompat(uri, ClipDescription("clip", arrayOf(mime)), null)
                val flags = if (Build.VERSION.SDK_INT >= 25) InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
                if (InputConnectionCompat.commitContent(ic, ei!!, info, flags, null)) return
            }
            // Ô nhập không nhận ảnh trực tiếp: đặt ảnh lên khay nhớ tạm để người dùng dán bằng thao tác của ứng dụng đó.
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            (svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newUri(svc.contentResolver, "clip", uri))
            Toast.makeText(svc, "Ô này không nhận ảnh trực tiếp. Ảnh đã được sao chép, hãy chạm giữ ô nhập và chọn Dán.", Toast.LENGTH_LONG).show()
        } catch (_: Throwable) {
            Toast.makeText(svc, "Không dán được ảnh.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Mở bảng xem nội dung đầy đủ của một mục Clipboard (nút con mắt). */
    fun showClipViewer(item: ClipItem) {
        val viewer = clipViewer ?: ClipViewer(svc, store, object : ClipViewer.Host {
            override fun paste(item: ClipItem) { pasteClip(item); store.touch(item.id); host.refreshPanel(false) }
            override fun copy(item: ClipItem) = copyClipToSystem(item)
            override fun copyText(text: String) = copyTextToSystem(text)
            override fun changed() { host.refreshPanel(true) }
        }).also { clipViewer = it }
        viewer.show(item)
    }

    /** Sao chép một đoạn chữ lên khay nhớ tạm của máy (không tự lưu lại thành mục mới). */
    private fun copyTextToSystem(text: String) {
        if (text.isEmpty()) return
        try {
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            (svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("clip", text))
            Toast.makeText(svc, "Đã sao chép đoạn đã chọn.", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(svc, "Không sao chép được.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Sao chép một mục Clipboard lên khay nhớ tạm của máy (không tự lưu lại thành mục mới). */
    private fun copyClipToSystem(item: ClipItem) {
        try {
            ignoreClipUntil = SystemClock.elapsedRealtime() + 1500
            val cm = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (item.type == ClipStore.TYPE_TEXT) {
                cm.setPrimaryClip(ClipData.newPlainText("clip", item.text))
            } else {
                val file = store.imageFile(item)
                if (file == null || !file.exists()) { Toast.makeText(svc, "Không tìm thấy file ảnh.", Toast.LENGTH_SHORT).show(); return }
                val uri = FileProvider.getUriForFile(svc, "${svc.packageName}.clipfiles", file)
                cm.setPrimaryClip(ClipData.newUri(svc.contentResolver, "clip", uri))
            }
            Toast.makeText(svc, "Đã sao chép.", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(svc, "Không sao chép được.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Gõ trực tiếp ảnh vào ô đang nhập (nếu ô đó nhận ảnh). Trả về true nếu gửi được. */
    private fun commitImageDirect(file: java.io.File): Boolean {
        val ic = host.inputConnection() ?: return false
        val ei = host.editorInfo() ?: return false
        val mime = when (file.extension.lowercase()) { "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; else -> "image/jpeg" }
        return try {
            if (EditorInfoCompat.getContentMimeTypes(ei).none { ClipDescription.compareMimeTypes(mime, it) }) return false
            val uri = FileProvider.getUriForFile(svc, "${svc.packageName}.clipfiles", file)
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
    fun pasteClips(items: List<ClipItem>) {
        if (items.isEmpty()) return
        if (host.inputConnection() == null) {
            Toast.makeText(svc, "Không có ô nhập nào đang được chọn.", Toast.LENGTH_SHORT).show(); return
        }
        host.finishComposing()
        val queue = ArrayList(items)
        var failedImages = 0
        var prevWasText = false
        val stepDelay = 220L // để ứng dụng đích kịp nhận từng mục, nhất là ảnh

        fun finish() {
            if (failedImages > 0) Toast.makeText(
                svc,
                if (failedImages == queue.count { it.type == ClipStore.TYPE_IMAGE })
                    "Ô này không nhận ảnh trực tiếp nên không gửi được ảnh. Hãy dán từng ảnh bằng cách chạm vào ảnh."
                else "Có $failedImages ảnh không gửi được vì ô này không nhận ảnh.",
                Toast.LENGTH_LONG
            ).show()
        }

        fun step(i: Int) {
            if (i >= queue.size) { finish(); return }
            val ic = host.inputConnection()
            if (ic == null) { finish(); return }
            val item = queue[i]
            var sent = false
            if (item.type == ClipStore.TYPE_TEXT) {
                ic.commitText(if (prevWasText) "\n" + item.text else item.text, 1)
                prevWasText = true
                sent = true
            } else {
                val f = store.imageFile(item)
                if (f != null && f.exists() && commitImageDirect(f)) sent = true else failedImages++
                prevWasText = false
            }
            if (i + 1 < queue.size) handler.postDelayed({ step(i + 1) }, if (sent) stepDelay else 0L) else finish()
        }
        step(0)
    }
}
