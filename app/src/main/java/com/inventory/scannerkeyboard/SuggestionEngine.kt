package com.inventory.scannerkeyboard

enum class SugKind {
    /** Chính từ đang gõ (hoàn chỉnh). */
    EXACT,
    /** Cùng chữ cái nhưng khác dấu (tôi / tối / tới). */
    VARIANT,
    /** Hoàn thiện từ đang gõ dở. */
    COMPLETION,
    /** Dự đoán từ tiếp theo sau dấu cách. */
    NEXT_WORD,
    /** Cách hiểu còn lại khi chưa chắc Việt hay Anh (car ↔ cả). */
    ALTERNATIVE
}

class Suggestion(val text: String, val kind: SugKind, val lang: Lang, val score: Float)

/**
 * Gợi ý từ: hoàn thiện từ đang gõ (kể cả biến thể dấu), dự đoán từ tiếp theo theo ngữ cảnh, và gợi ý song ngữ.
 * Điểm xếp hạng kết hợp độ khớp, tần suất, ngữ cảnh từ đứng trước và ngôn ngữ; trọng số đổi được ở [weights]
 * nên có thể tinh chỉnh hoặc thay mô hình mà không phải viết lại bộ gõ.
 */
class SuggestionEngine(
    private val detector: LanguageDetector,
    private val lexicon: () -> Lexicon?
) {
    class Weights(val match: Float = 1.0f, val freq: Float = 0.5f, val ctx: Float = 0.6f, val lang: Float = 0.1f)

    @Volatile var weights = Weights()

    private fun keys(ctx: TextCtx): List<Pair<String, Float>> {
        val p = ctx.prev
        val out = ArrayList<Pair<String, Float>>()
        if (p.size >= 2) out.add((p[p.size - 2] + " " + p[p.size - 1]) to 1.0f)
        if (p.isNotEmpty()) out.add(p[p.size - 1] to 0.6f)
        if (ctx.start || p.isEmpty()) out.add("<s>" to 0.6f)
        return out
    }

    /** Điểm ngữ cảnh: dùng khóa cụ thể nhất (hai từ) có chứa [w], không có thì xuống khóa ngắn hơn. */
    private fun bigram(lex: Lexicon, ctx: TextCtx, w: String): Float {
        for ((k, wt) in keys(ctx)) {
            val lst = lex.nextWords(k) ?: continue
            val i = lst.indexOf(w)
            if (i >= 0) return wt * maxOf(0.1f, 1f - 0.15f * i)
        }
        return 0f
    }

    /** Gợi ý khi đang soạn một từ: hoàn thiện, biến thể dấu, và cách hiểu còn lại. */
    fun forComposing(raw: String, dec: Decision, ctx: TextCtx, limit: Int = 3): List<Suggestion> {
        val lex = lexicon() ?: return emptyList()
        val w = weights
        val disp = dec.display
        val dl = disp.lowercase()
        val fd = VnText.fold(dl)
        val rl = raw.lowercase()
        val pref = if (dec.lang != Lang.UNKNOWN) dec.lang else ctx.prevLang
        val pool = LinkedHashMap<String, Suggestion>()

        fun add(word: String, kind: SugKind, lang: Lang, m: Float, freq: Float) {
            val sc = w.match * m + w.freq * freq + w.ctx * bigram(lex, ctx, word) + (if (lang == pref) w.lang else 0f)
            val old = pool[word]
            if (old == null || old.score < sc) pool[word] = Suggestion(word, kind, lang, sc)
        }

        if (fd.isNotEmpty()) {
            for (i in lex.vi.indices) {
                val word = lex.vi[i]
                val fw = lex.viFolded[i]
                if (fw == fd) {
                    val exact = word == dl
                    add(word, if (exact) SugKind.EXACT else SugKind.VARIANT, Lang.VI, if (exact) 1.0f else 0.8f, lex.freqVi(word))
                } else if (fw.startsWith(fd)) {
                    add(word, SugKind.COMPLETION, Lang.VI, 0.65f - 0.03f * minOf(fw.length - fd.length, 8), lex.freqVi(word))
                }
            }
        }
        if (rl.isNotEmpty()) {
            for (word in lex.en) {
                if (word.startsWith(rl) && word.all { it.isLetter() }) {
                    val exact = word == rl
                    add(word, if (exact) SugKind.EXACT else SugKind.COMPLETION, Lang.EN,
                        if (exact) 1.0f else 0.65f - 0.03f * minOf(word.length - rl.length, 8), lex.freqEn(word))
                }
            }
        }
        dec.alt?.let { alt ->
            val a = alt.lowercase()
            val cls = detector.classify(a)
            val lang = if (cls != Lang.UNKNOWN) cls else if (dec.lang == Lang.VI) Lang.EN else Lang.VI
            add(a, SugKind.ALTERNATIVE, lang, 0.9f, maxOf(lex.freqVi(a), lex.freqEn(a)))
        }
        val top = pool.values.sortedByDescending { it.score }.take(limit)
        return top.map { Suggestion(applyCase(disp, it.text), it.kind, it.lang, it.score) }
    }

    /** Dự đoán từ tiếp theo (sau dấu cách hoặc ở đầu câu). */
    fun forNext(ctx: TextCtx, limit: Int = 3): List<Suggestion> {
        val lex = lexicon() ?: return emptyList()
        val pool = LinkedHashMap<String, Float>()
        for ((k, wt) in keys(ctx)) {
            val lst = lex.nextWords(k) ?: continue
            for (i in lst.indices) {
                val word = lst[i]
                val sc = wt * maxOf(0.1f, 1f - 0.15f * i) + 0.2f * maxOf(lex.freqVi(word), lex.freqEn(word))
                val old = pool[word]
                if (old == null || old < sc) pool[word] = sc
            }
        }
        if (pool.size < limit) {
            val fb = if (ctx.prevLang == Lang.EN) lex.en else lex.vi
            for (i in 0 until minOf(12, fb.size)) {
                if (!pool.containsKey(fb[i])) pool[fb[i]] = 0.05f - 0.001f * i
            }
        }
        return pool.entries.sortedByDescending { it.value }.take(limit).map {
            Suggestion(applyCase(if (ctx.start) "A" else "a", it.key), SugKind.NEXT_WORD, detector.classify(it.key), it.value)
        }
    }

    companion object {
        /** Viết hoa theo cách người dùng đang gõ: Tooi → Tôi, TOOI → TÔI. */
        fun applyCase(typed: String, cand: String): String {
            val hasLetter = typed.any { it.isLetter() }
            if (typed.length > 1 && hasLetter && typed.none { it.isLowerCase() }) return cand.uppercase()
            if (typed.isNotEmpty() && typed[0].isUpperCase()) return cand.substring(0, 1).uppercase() + cand.substring(1)
            return cand
        }

        /** Bố trí 3 ô: [hạng 2, hạng 1 (giữa, khả năng cao nhất), hạng 3]; thiếu thì để trống. */
        fun arrange(list: List<Suggestion>): List<Suggestion?> =
            listOf(list.getOrNull(1), list.getOrNull(0), list.getOrNull(2))
    }
}
