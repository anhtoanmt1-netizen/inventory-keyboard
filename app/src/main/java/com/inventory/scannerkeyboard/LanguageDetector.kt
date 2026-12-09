package com.inventory.scannerkeyboard

enum class Lang { VI, EN, UNKNOWN }

/**
 * Ngữ cảnh câu đang gõ: các từ đứng trước (chữ thường, tối đa 2 từ), ngôn ngữ của từ liền trước và có đang ở đầu câu không.
 */
class TextCtx(
    val prev: List<String> = emptyList(),
    val prevLang: Lang = Lang.UNKNOWN,
    val start: Boolean = true
)

/**
 * Kết quả quyết định cho từ đang soạn: [display] là chữ hiển thị, [lang] ngôn ngữ nhận diện, [converted] có áp Telex không,
 * [alt] là cách hiểu còn lại (để đưa vào thanh gợi ý khi chưa chắc chắn).
 */
class Decision(val display: String, val lang: Lang, val converted: Boolean, val alt: String? = null)

/**
 * Quyết định một chuỗi phím nên hiển thị theo Telex (tiếng Việt) hay giữ nguyên (tiếng Anh).
 *
 * Quy trình:
 *  1. Không có phím Telex nào tác động → giữ nguyên.
 *  2. Kết quả Telex không thể là âm tiết tiếng Việt ([VnSyllable]) → giữ nguyên chuỗi gõ (settings, software, keyboard...).
 *  3. Kết quả Telex hợp lệ nhưng chuỗi gõ cũng là từ tiếng Anh (car/cả, this/thí, mix/mĩ...) → so điểm: tần suất từ,
 *     ngôn ngữ của từ đứng trước, kiểu gõ đôi nguyên âm cách quãng (theme/thêm). Hòa hoặc gần hòa thì giữ nguyên chuỗi gõ.
 *  Tính toán lại hoàn toàn từ chuỗi phím thô mỗi lần nên luôn sửa được khi có thêm ký tự hoặc xóa lùi.
 */
class LanguageDetector(private val lexicon: () -> Lexicon?) {
    companion object {
        const val CTX_BONUS = 0.35f
        const val TIE = 0.05f
        const val NONADJ_PENALTY = 0.35f
    }

    /** Ngôn ngữ của một từ đã gõ xong (dùng làm "trạng thái ngôn ngữ" cho từ kế tiếp). */
    fun classify(word: String): Lang {
        val w = word.lowercase()
        if (VnText.hasVietnameseMarks(w)) return Lang.VI
        val lex = lexicon() ?: return Lang.UNKNOWN
        val iv = lex.isVi(w)
        val ie = lex.isEn(w)
        return when {
            iv && !ie -> Lang.VI
            ie && !iv -> Lang.EN
            iv && ie -> if (lex.freqVi(w) > lex.freqEn(w)) Lang.VI else Lang.EN
            else -> Lang.UNKNOWN
        }
    }

    /** Telex kiểu gõ đôi nguyên âm cách quãng (theme → thêm): người gõ tiếng Anh hay vô tình tạo ra. */
    private fun distantDouble(rl: String, cl: String): Boolean =
        cl.any { it == 'â' || it == 'ê' || it == 'ô' } && !(rl.contains("aa") || rl.contains("ee") || rl.contains("oo"))

    /**
     * @param telex false = không áp Telex (chế độ gõ tiếng Anh)
     * @param auto false = luôn áp Telex như bản cũ (tắt nhận diện Việt - Anh)
     */
    fun decide(raw: String, ctx: TextCtx, telex: Boolean = true, auto: Boolean = true): Decision {
        if (!telex) return Decision(raw, classify(raw), false)
        val comp = TelexEngine.compose(raw)
        if (comp == raw) return Decision(raw, classify(raw), false)
        if (!auto) return Decision(comp, Lang.VI, true)
        val rl = raw.lowercase()
        val cl = comp.lowercase()
        val lex = lexicon()
        if (!VnSyllable.isValid(cl)) {
            return Decision(raw, if (lex != null && lex.isEn(rl)) classify(rl) else Lang.UNKNOWN, false)
        }
        if (lex == null || !lex.isEn(rl)) return Decision(comp, Lang.VI, true)
        // Cách hiểu Telex không phải âm tiết tiếng Việt hoàn chỉnh mà chuỗi gõ là từ tiếng Anh đã biết (wrong → "ửong"): giữ tiếng Anh
        if (!VnSyllable.isValid(cl, strict = true)) return Decision(raw, Lang.EN, false)
        val vs = lex.freqVi(cl) + (if (ctx.prevLang == Lang.VI) CTX_BONUS else 0f) -
            (if (distantDouble(rl, cl)) NONADJ_PENALTY else 0f)
        val es = lex.freqEn(rl) + (if (ctx.prevLang == Lang.EN) CTX_BONUS else 0f)
        return if (es + TIE >= vs) Decision(raw, Lang.EN, false, if (lex.isVi(cl)) comp else null)
        else Decision(comp, Lang.VI, true, raw)
    }
}
