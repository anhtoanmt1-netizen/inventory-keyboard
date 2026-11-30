package com.inventory.scannerkeyboard

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

/** Các loại mã ML Kit nhận diện được, mỗi loại một bit để lưu gọn trong cài đặt. */
object ScanFormats {
    class Fmt(val bit: Int, val format: Int, val name: String, val desc: String)

    val ALL = listOf(
        Fmt(1 shl 0, Barcode.FORMAT_QR_CODE, "QR Code", "Mã vuông phổ biến, chứa chữ, link, số."),
        Fmt(1 shl 1, Barcode.FORMAT_CODE_128, "Code 128", "Mã vạch dày, dùng nhiều ở vận đơn, kho, kiện hàng."),
        Fmt(1 shl 2, Barcode.FORMAT_CODE_39, "Code 39", "Mã vạch chữ và số, phổ biến ở công nghiệp."),
        Fmt(1 shl 3, Barcode.FORMAT_CODE_93, "Code 93", "Phiên bản gọn hơn của Code 39."),
        Fmt(1 shl 4, Barcode.FORMAT_EAN_13, "EAN-13", "Mã vạch 13 số trên hàng hóa bán lẻ."),
        Fmt(1 shl 5, Barcode.FORMAT_EAN_8, "EAN-8", "Mã vạch 8 số cho sản phẩm nhỏ."),
        Fmt(1 shl 6, Barcode.FORMAT_UPC_A, "UPC-A", "Mã vạch 12 số của hàng hóa Bắc Mỹ."),
        Fmt(1 shl 7, Barcode.FORMAT_UPC_E, "UPC-E", "Bản rút gọn của UPC-A."),
        Fmt(1 shl 8, Barcode.FORMAT_ITF, "ITF (Interleaved 2 of 5)", "Mã vạch số, hay in trên thùng carton."),
        Fmt(1 shl 9, Barcode.FORMAT_CODABAR, "Codabar", "Mã vạch cũ, dùng ở thư viện, ngân hàng máu, bưu kiện."),
        Fmt(1 shl 10, Barcode.FORMAT_DATA_MATRIX, "Data Matrix", "Mã vuông rất nhỏ, dùng cho linh kiện, tem nhãn."),
        Fmt(1 shl 11, Barcode.FORMAT_PDF417, "PDF417", "Mã vạch 2 chiều dạng chồng hàng (thẻ, vé, giấy tờ)."),
        Fmt(1 shl 12, Barcode.FORMAT_AZTEC, "Aztec", "Mã vuông có hình tâm ở giữa (vé tàu, vé máy bay).")
    )

    val ALL_MASK: Int = ALL.fold(0) { m, f -> m or f.bit }

    fun isAll(mask: Int) = (mask and ALL_MASK) == ALL_MASK

    fun count(mask: Int) = ALL.count { (it.bit and mask) != 0 }
}

/**
 * Nhận từng khung hình từ CameraX, nhờ ML Kit tìm mã rồi trả nội dung mã đầu tiên tìm thấy.
 * onCode luôn được gọi trên luồng chính.
 *
 * isPaused: trong khoảng "rung + chờ độ nhạy" sau mỗi lần quét thành công, các mã đều bị bỏ qua,
 * nên không cần tốn CPU nhận diện những khung hình đó (giúp đỡ nóng máy, không đổi độ nhạy).
 *
 * formatMask: các loại mã được phép quét (xem [ScanFormats]). Khi bật đủ mọi loại, bộ quét giữ nguyên
 * cấu hình mặc định như trước đây. Đổi lựa chọn thì bộ quét được tạo lại ngay ở khung hình kế tiếp.
 */
class BarcodeAnalyzer(
    private val isPaused: () -> Boolean,
    private val onCode: (String) -> Unit,
    private val formatMask: () -> Int = { ScanFormats.ALL_MASK }
) : ImageAnalysis.Analyzer {

    private var scanner: BarcodeScanner = BarcodeScanning.getClient() // mặc định: tất cả định dạng
    private var activeMask = ScanFormats.ALL_MASK

    /** Chỉ chạy ở đầu mỗi lần analyze (luồng phân tích, khung hình trước đã xử lý xong). */
    private fun syncScanner() {
        val mask = formatMask().and(ScanFormats.ALL_MASK).let { if (it == 0) ScanFormats.ALL_MASK else it }
        if (mask == activeMask) return
        val old = scanner
        scanner = if (ScanFormats.isAll(mask)) BarcodeScanning.getClient() else {
            val formats = ScanFormats.ALL.filter { (it.bit and mask) != 0 }.map { it.format }
            val first = formats.first()
            val rest = formats.drop(1).toIntArray()
            BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(first, *rest).build())
        }
        activeMask = mask
        try { old.close() } catch (_: Throwable) { }
    }

    override fun analyze(imageProxy: ImageProxy) {
        val media = imageProxy.image
        if (media == null || isPaused()) {
            imageProxy.close()
            return
        }
        try { syncScanner() } catch (_: Throwable) { }
        val input = InputImage.fromMediaImage(media, imageProxy.imageInfo.rotationDegrees)
        scanner.process(input)
            .addOnSuccessListener { list ->
                val code = list.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf { v -> v.isNotEmpty() } }
                if (code != null) onCode(code)
            }
            .addOnCompleteListener { imageProxy.close() } // luôn giải phóng khung hình
    }

    fun close() = scanner.close()
}
