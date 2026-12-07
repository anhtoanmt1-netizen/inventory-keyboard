package com.inventory.scannerkeyboard

/**
 * Quản lý từ đang soạn: chuỗi phím thô ([raw]), chữ đang hiển thị ([decision].display) và trạng thái ngôn ngữ.
 * Mỗi lần thêm hoặc xóa phím, quyết định được tính lại hoàn toàn từ chuỗi phím thô nên không bao giờ lẫn giữa
 * "phím đã gõ" và "chữ đã chuyển đổi", và xóa lùi luôn nhất quán.
 */
class CompositionManager(private val detector: LanguageDetector) {
    private val telex = TelexEngine()

    /** Ngữ cảnh câu, được đặt khi bắt đầu một từ. */
    var ctx: TextCtx = TextCtx()
    /** false = không áp Telex (chế độ gõ tiếng Anh). */
    var telexEnabled = true
    /** false = luôn áp Telex như bản cũ (tắt nhận diện Việt - Anh). */
    var auto = true

    var decision: Decision = Decision("", Lang.UNKNOWN, false)
        private set

    val isEmpty: Boolean get() = telex.isEmpty
    val raw: String get() = telex.rawText()

    fun push(c: Char): Decision { telex.push(c); return recompute() }

    /** Bỏ phím thô cuối; trả về null nếu không còn gì để xóa. */
    fun backspace(): Decision? {
        if (!telex.backspace()) return null
        return recompute()
    }

    fun reset() {
        telex.reset()
        decision = Decision("", Lang.UNKNOWN, false)
    }

    private fun recompute(): Decision {
        decision = if (telex.isEmpty) Decision("", Lang.UNKNOWN, false)
        else detector.decide(telex.rawText(), ctx, telexEnabled, auto)
        return decision
    }
}
