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
    ALTERNATIVE,
    /** Sửa lỗi chính tả (Mức 2): chỉ gợi ý, người dùng chọn. */
    SPELL,
    /** Giữ nguyên chữ đã gõ; chạm vào thì thêm từ đó vào từ điển cá nhân. */
    LITERAL
}

/** [text] là chữ sẽ được chèn; [label] là chữ hiển thị trên thanh gợi ý (khác [text] với ô "giữ nguyên"). */
class Suggestion(val text: String, val kind: SugKind, val lang: Lang, val score: Float, val label: String = text)

/**
 * Gợi ý từ: hoàn thiện từ đang gõ (kể cả biến thể dấu), dự đoán từ tiếp theo theo ngữ cảnh, gợi ý song ngữ, gợi ý sửa lỗi
 * chính tả và ưu tiên theo thói quen / từ điển cá nhân của người dùng.
 * Điểm xếp hạng kết hợp độ khớp, tần suất, ngữ cảnh từ đứng trước, ngôn ngữ và dữ liệu cá nhân; trọng số đổi được ở [weights]
 * nên có thể tinh chỉnh hoặc thay mô hình mà không phải viết lại bộ gõ.
 */
class SuggestionEngine(
    private val detector: LanguageDetector,
    private val user: () -> UserModel? = { null },
    private val autoCorrect: AutoCorrectEngine? = null,
    private val lexicon: () -> Lexicon?
) {
    class Weights(
        val match: Float = 1.0f,
        val freq: Float = 0.5f,
        val ctx: Float = 0.6f,
        val lang: Float = 0.1f,
        /** Mức ưu tiên từ người dùng hay gõ. */
        val userFreq: Float = 0.5f,
        /** Mức ưu tiên cặp từ người dùng hay gõ liền nhau (đủ lớn để thói quen vượt gợi ý gốc sau khoảng 8 lần). */
        val userCtx: Float = 1.6f
    )

    @Volatile var weights = Weights()

    /** Khóa tra thói quen người dùng: "<s>" ở đầu câu, nếu không thì hai từ rồi một từ đứng trước. */
    private fun userKeys(ctx: TextCtx): List<String> {
        val p = ctx.prev
        if (ctx.start || p.isEmpty()) return listOf("<s>")
        val out = ArrayList<String>()
        if (p.size >= 2) out.add(p[p.size - 2] + " " + p[p.size - 1])
        out.add(p[p.size - 1])
        return out
    }

    private fun userCtxScore(u: UserModel?, keys: List<String>, word: String): Float {
        if (u == null) return 0f
        var best = 0f
        for (k in keys) best = maxOf(best, u.bigram(k, word))
        return best
    }

    /** Gợi ý khi đang soạn một từ: hoàn thiện, biến thể dấu, cách hiểu còn lại và gợi ý chính tả. */
    fun forComposing(raw: String, dec: Decision, ctx: TextCtx, limit: Int = 3): List<Suggestion> {
        val lex = lexicon() ?: return emptyList()
        val w = weights
        val u = user()
        val keys = userKeys(ctx)
        val disp = dec.display
        val dl = disp.lowercase()
        val fd = VnText.fold(dl)
        val rl = raw.lowercase()
        val pref = if (dec.lang != Lang.UNKNOWN) dec.lang else ctx.prevLang
        val pool = LinkedHashMap<String, Suggestion>()

        fun add(word: String, kind: SugKind, lang: Lang, m: Float, freq: Float) {
            val sc = w.match * m + w.freq * freq + w.ctx * lex.bigramScore(ctx, word) + (if (lang == pref) w.lang else 0f) +
                (if (u != null) w.userFreq * u.freq(word) + w.userCtx * userCtxScore(u, keys, word) else 0f)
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
        // Từ cá nhân (ngoài từ điển gốc): hoàn thiện theo cùng cách; tần suất của người dùng được cộng trong add()
        if (u != null && fd.isNotEmpty()) {
            for (word in u.personalWords()) {
                val fw = VnText.fold(word)
                val cls = detector.classify(word)
                val lang = if (cls != Lang.UNKNOWN) cls else pref
                if (fw == fd) {
                    val exact = word == dl
                    add(word, if (exact) SugKind.EXACT else SugKind.VARIANT, lang, if (exact) 1.0f else 0.8f, 0f)
                } else if (fw.startsWith(fd)) {
                    add(word, SugKind.COMPLETION, lang, 0.65f - 0.03f * minOf(fw.length - fd.length, 8), 0f)
                }
            }
        }
        dec.alt?.let { alt ->
            val a = alt.lowercase()
            val cls = detector.classify(a)
            val lang = if (cls != Lang.UNKNOWN) cls else if (dec.lang == Lang.VI) Lang.EN else Lang.VI
            add(a, SugKind.ALTERNATIVE, lang, 0.9f, maxOf(lex.freqVi(a), lex.freqEn(a)))
        }

        // Gợi ý chính tả (Mức 2): chỉ cho từ chưa biết, không phải phần đầu của từ nào, không do Telex chuyển đổi.
        // Ô "giữ nguyên" đứng bên trái; chạm vào thì thêm từ vào từ điển cá nhân.
        val ac = autoCorrect
        if (ac != null && !dec.converted && dec.alt == null && rl.isNotEmpty() && rl.all { it.isLetter() } &&
            pool.values.none { it.kind == SugKind.COMPLETION || it.kind == SugKind.EXACT || it.kind == SugKind.VARIANT } &&
            !ac.isKnown(rl) && !ac.isKnown(dl)
        ) {
            val cands = ac.spellCandidates(rl, ctx, 2)
            if (cands.isNotEmpty()) {
                for (c in cands) pool[c.word] = Suggestion(c.word, SugKind.SPELL, Lang.EN, 100f + c.score)
                pool["\u0000$disp"] = Suggestion(disp, SugKind.LITERAL, Lang.UNKNOWN, 1000f, "\u201C$disp\u201D")
            }
        }

        val top = pool.values.sortedByDescending { it.score }.take(limit)
        return top.map {
            if (it.kind == SugKind.LITERAL) it else Suggestion(applyCase(disp, it.text), it.kind, it.lang, it.score)
        }
    }

    /** Dự đoán từ tiếp theo (sau dấu cách hoặc ở đầu câu). */
    fun forNext(ctx: TextCtx, limit: Int = 3): List<Suggestion> {
        val lex = lexicon() ?: return emptyList()
        val w = weights
        val u = user()
        val pool = LinkedHashMap<String, Float>()
        for ((k, wt) in lex.contextKeys(ctx)) {
            val lst = lex.nextWords(k) ?: continue
            for (i in lst.indices) {
                val word = lst[i]
                val sc = wt * maxOf(0.1f, 1f - 0.15f * i) + 0.2f * maxOf(lex.freqVi(word), lex.freqEn(word))
                val old = pool[word]
                if (old == null || old < sc) pool[word] = sc
            }
        }
        if (u != null) {
            // Thói quen của người dùng: lấy khóa mạnh nhất (không cộng dồn hai khóa), tăng dần theo số lần dùng
            val best = HashMap<String, Float>()
            for (k in userKeys(ctx)) for ((word, n) in u.nextFor(k, 8)) best[word] = maxOf(best[word] ?: 0f, UserModel.norm(n))
            for ((word, v) in best) {
                val base = pool[word] ?: (0.2f * maxOf(lex.freqVi(word), lex.freqEn(word)))
                pool[word] = base + w.userCtx * v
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

        /**
         * Bố trí 3 ô: [hạng 2, hạng 1 (giữa, khả năng cao nhất), hạng 3]; thiếu thì để trống.
         * Khi có ô "giữ nguyên chữ đã gõ" (LITERAL) thì ô đó nằm bên trái, hai gợi ý sửa lỗi tốt nhất ở giữa và bên phải.
         */
        fun arrange(list: List<Suggestion>): List<Suggestion?> =
            if (list.isNotEmpty() && list[0].kind == SugKind.LITERAL) listOf(list.getOrNull(0), list.getOrNull(1), list.getOrNull(2))
            else listOf(list.getOrNull(1), list.getOrNull(0), list.getOrNull(2))
    }
}
