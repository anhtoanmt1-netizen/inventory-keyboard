package com.inventory.scannerkeyboard

/**
 * Theo dõi phần văn bản đứng trước con trỏ (chỉ giữ một đoạn đuôi ngắn, trong bộ nhớ) để biết các từ đứng trước
 * và ngôn ngữ của chúng. Sau mỗi lần bàn phím tự chèn chữ thì nối thêm vào đuôi; khi con trỏ bị người dùng/ứng dụng
 * di chuyển thì đánh dấu [stale] để lần bắt đầu từ mới đọc lại từ ô nhập. Không ghi ra bộ nhớ lâu dài.
 */
class ContextTracker(private val detector: LanguageDetector) {
    private val tail = StringBuilder()
    var stale = true
        private set

    fun reset() { tail.setLength(0); stale = true }
    fun markStale() { stale = true }

    fun setFromText(before: CharSequence?) {
        tail.setLength(0)
        if (before != null) tail.append(before.takeLast(MAX_TAIL))
        stale = false
    }

    fun append(text: String) {
        tail.append(text)
        if (tail.length > MAX_TAIL * 2) tail.delete(0, tail.length - MAX_TAIL)
    }

    /** Đuôi văn bản kết thúc bằng khoảng trắng (hoặc rỗng): đang ở ranh giới giữa hai từ. */
    fun atWordBoundary(): Boolean = tail.isEmpty() || tail.last().isWhitespace()

    fun current(): TextCtx {
        val text = tail.toString()
        var cut = -1
        for (i in text.indices) if (text[i] == '.' || text[i] == '!' || text[i] == '?' || text[i] == '\n') cut = i
        val seg = text.substring(cut + 1)
        val tokens = seg.trim().split(Regex("\\s+")).map { clean(it) }.filter { it.isNotEmpty() }
        val prev = tokens.takeLast(2)
        val start = seg.isBlank()
        return TextCtx(prev, if (prev.isEmpty()) Lang.UNKNOWN else detector.classify(prev.last()), start || prev.isEmpty())
    }

    private fun clean(t: String): String =
        t.trim { !it.isLetterOrDigit() && it != '\'' }.lowercase()

    companion object { const val MAX_TAIL = 80 }
}
