package com.inventory.scannerkeyboard

enum class FixKind { ACCENT, TRANSPOSE, NEIGHBOR, MISSING, EXTRA, SUBST, VI_TYPO, TONE }

/** Một lần tự sửa đủ tin cậy (Mức 1): [original] là chữ người dùng đã gõ, [corrected] là chữ sau khi sửa. */
class Correction(val original: String, val corrected: String, val kind: FixKind)

/** Ứng viên sửa lỗi cho thanh gợi ý (Mức 2). [pos] là vị trí lỗi trong chuỗi đã gõ. */
class SpellCandidate(val word: String, val score: Float, val kind: FixKind, val pos: Int)

/**
 * Tự sửa lỗi có kiểm soát, chia 3 mức tin cậy:
 *  - Mức 1 ([evaluate] trả về [Correction]): chỉ sửa khi gõ xong từ (dấu cách / dấu câu) và rất chắc chắn.
 *  - Mức 2 ([spellCandidates]): chỉ đưa vào thanh gợi ý để người dùng chọn.
 *  - Mức 3: giữ nguyên.
 * Không bao giờ tự sửa: từ có trong từ điển (Việt, Anh, cá nhân), dạng biến cách của từ quen (meetings, friends), tên riêng
 * giữa câu, chữ viết tắt (NASA), chuỗi có số hoặc ký hiệu, từ người dùng đã hoàn tác một lần tự sửa, từ có cách hiểu Việt / Anh
 * còn mơ hồ. Lỗi gõ chỉ sửa khi: đảo hai chữ cạnh nhau, gõ nhầm phím kề bên (từ đủ dài và đích phổ biến), hoặc thiếu / thừa một
 * chữ ở giữa một từ dài (7 chữ trở lên), và ứng viên là duy nhất (hoặc áp đảo).
 */
class AutoCorrectEngine(
    private val lexicon: () -> Lexicon?,
    private val user: () -> UserModel?
) {
    fun isKnown(w: String): Boolean {
        val lex = lexicon()
        if (lex != null && (lex.isVi(w) || lex.isEn(w))) return true
        return user()?.isKnown(w) == true
    }

    /** Từ đã có trong từ điển gốc (Việt hoặc Anh). */
    fun inLexicon(w: String): Boolean = lexicon()?.let { it.isVi(w) || it.isEn(w) } == true

    private fun isInflectionOfKnown(t: String): Boolean {
        for (suf in SUFFIXES) {
            if (t.endsWith(suf) && t.length > suf.length + 1) {
                val stem = t.substring(0, t.length - suf.length)
                val doubled = if (stem.length > 1 && stem[stem.length - 1] == stem[stem.length - 2]) stem.dropLast(1) else stem
                if (isKnown(stem) || isKnown(stem + "e") || isKnown(doubled)) return true
            }
        }
        return false
    }

    private fun isProtected(display: String, ctx: TextCtx): Boolean {
        if (display.any { !it.isLetter() }) return true                       // có số, ký hiệu, @, / ...
        if (display.length >= 2 && display.none { it.isLowerCase() }) return true   // chữ viết tắt
        if (display[0].isUpperCase() && !ctx.start) return true               // tên riêng giữa câu
        val dl = display.lowercase()
        val u = user()
        return u != null && (u.isKnown(dl) || u.isRejected(dl))
    }

    /**
     * Ứng viên sửa lỗi cho [typed] (chữ thường, ASCII). [sameFirst] = chỉ lấy từ cùng chữ cái đầu (trừ đảo hai chữ).
     * [limit] <= 0 là lấy hết.
     */
    fun spellCandidates(typed: String, ctx: TextCtx, limit: Int, sameFirst: Boolean = false): List<SpellCandidate> {
        val lex = lexicon() ?: return emptyList()
        val u = user()
        val out = ArrayList<SpellCandidate>()
        val pool = ArrayList<String>(lex.en)
        if (u != null) pool.addAll(u.personalWords())
        for (c in pool) {
            if (c.length < typed.length - 1 || c.length > typed.length + 1 || !c.all { it.isLetter() }) continue
            val k = editKind(typed, c) ?: continue
            if (sameFirst && k.first != FixKind.TRANSPOSE && c[0] != typed[0]) continue
            val base = when (k.first) {
                FixKind.TRANSPOSE -> 1.0f
                FixKind.NEIGHBOR -> 0.9f
                FixKind.MISSING, FixKind.EXTRA -> 0.7f
                else -> 0.5f
            }
            val sc = base + 0.5f * lex.freqEn(c) + 0.6f * lex.bigramScore(ctx, c) + (if (u != null) 0.3f * u.freq(c) else 0f)
            out.add(SpellCandidate(c, sc, k.first, k.second))
        }
        out.sortByDescending { it.score }
        return if (limit > 0) out.take(limit) else out
    }

    /**
     * Quyết định có tự sửa [display] (chữ đang soạn, vừa gõ xong) hay không; null = giữ nguyên.
     * @param raw chuỗi phím thô (để hiểu ý Telex khi chữ hiển thị đã được giữ nguyên chuỗi gõ)
     * @param typo cho phép sửa lỗi gõ; @param accent cho phép tự thêm dấu tiếng Việt khi gõ thiếu dấu
     * @param allowVi false ở chế độ gõ tiếng Anh: không thêm dấu và không sửa lỗi gõ tiếng Việt
     */
    fun evaluate(
        display: String, dec: Decision, ctx: TextCtx, typo: Boolean, accent: Boolean,
        raw: String = display, allowVi: Boolean = true
    ): Correction? {
        val lex = lexicon() ?: return null
        if (display.isEmpty() || dec.alt != null) return null
        if (isProtected(display, ctx)) return null
        val dl = display.lowercase()
        if (dl.length < 3) return null
        val ascii = dl.all { it.code < 128 }
        if (isKnown(dl) || (ascii && isInflectionOfKnown(dl))) return null
        val u = user()

        // --- Thiếu dấu tiếng Việt: chỉ khi cách hiểu là duy nhất, hoặc ngữ cảnh áp đảo ---
        if (accent && allowVi && ascii && ctx.prevLang != Lang.EN && !dec.converted) {
            val cands = ArrayList<String>()
            for (i in lex.vi.indices) if (lex.viFolded[i] == dl && lex.vi[i] != dl) cands.add(lex.vi[i])
            if (cands.size == 1) return Correction(display, SuggestionEngine.applyCase(display, cands[0]), FixKind.ACCENT)
            if (cands.size > 1) {
                val sc = cands.map { it to (lex.freqVi(it) + 0.6f * lex.bigramScore(ctx, it) + (if (u != null) 0.3f * u.freq(it) else 0f)) }
                    .sortedByDescending { it.second }
                if (sc[0].second - sc[1].second >= 0.3f) {
                    return Correction(display, SuggestionEngine.applyCase(display, sc[0].first), FixKind.ACCENT)
                }
            }
        }

        // --- Gõ nhầm trong tiếng Việt (chuỗi không thể là âm tiết hợp lệ) ---
        if (typo && allowVi) evaluateVi(raw, display, ctx)?.let { return it }

        // --- Gõ sai chính tả (từ tiếng Anh) ---
        if (typo && ascii && !dec.converted && dec.lang != Lang.VI) {
            val len = dl.length
            val ok = ArrayList<SpellCandidate>()
            for (c in spellCandidates(dl, ctx, 0, false)) {
                val f = lex.freqEn(c.word)
                if (c.kind == FixKind.TRANSPOSE) {
                    if (len >= 4 || f >= 0.5f) ok.add(c)                           // đảo hai chữ cạnh nhau (kể cả hai chữ đầu)
                } else if (c.word[0] != dl[0]) {
                    continue                                                       // các lỗi khác: chữ đầu phải trùng
                } else if (c.kind == FixKind.NEIGHBOR && len >= 5 && c.pos > 0 && f >= 0.4f) {
                    ok.add(c)
                } else if ((c.kind == FixKind.MISSING || c.kind == FixKind.EXTRA) && len >= 7 && c.pos > 0 && c.pos < len - 1 && f >= 0.25f) {
                    ok.add(c)
                }
            }
            if (ok.isNotEmpty() && (ok.size == 1 || ok[0].score - ok[1].score >= 0.4f)) {
                return Correction(display, SuggestionEngine.applyCase(display, ok[0].word), ok[0].kind)
            }
        }
        return null
    }

    /**
     * Ứng viên sửa lỗi cho một chuỗi phím Telex mà kết quả KHÔNG thể là âm tiết tiếng Việt: cùng chữ cái khi bỏ dấu
     * (học gõ nhầm dấu thành "hõc", gõ thiếu dấu mũ "biét" → biết) hoặc cách một thao tác Damerau so với từ trong từ điển.
     * Nếu người gõ đã chủ động chọn dấu thanh thì ứng viên khác dấu bị trừ điểm (trừ khi dấu đó vốn không đi với phụ âm cuối).
     */
    fun viCandidates(raw: String, ctx: TextCtx, limit: Int): List<SpellCandidate> {
        val lex = lexicon() ?: return emptyList()
        val u = user()
        val cv = TelexEngine.compose(raw).lowercase()
        val f = VnText.fold(cv)
        val t = VnSyllable.toneOf(cv)
        val viol = VnSyllable.stopCodaViolation(cv)
        val out = ArrayList<SpellCandidate>()
        for (i in lex.vi.indices) {
            val cf = lex.viFolded[i]
            if (cf.length < f.length - 1 || cf.length > f.length + 1) continue
            val kp: Pair<FixKind, Int> =
                if (cf == f) FixKind.ACCENT to 0
                else {
                    val k = editKind(f, cf) ?: continue
                    if (k.first == FixKind.SUBST) continue
                    k
                }
            val base = when (kp.first) {
                FixKind.ACCENT -> 1.0f
                FixKind.TRANSPOSE -> 0.9f
                FixKind.NEIGHBOR -> 0.8f
                else -> 0.6f
            }
            val c = lex.vi[i]
            val pen = if (t != 0 && VnSyllable.toneOf(c) != t && !viol) 0.3f else 0f
            val sc = base - pen + 0.6f * lex.freqVi(c) + 0.6f * lex.bigramScore(ctx, c) + (if (u != null) 0.3f * u.freq(c) else 0f)
            out.add(SpellCandidate(c, sc, kp.first, kp.second))
        }
        out.sortByDescending { it.score }
        return if (limit > 0) out.take(limit) else out
    }

    /**
     * Tự sửa lỗi gõ tiếng Việt: CHỈ khi chuỗi gõ không thể là âm tiết hợp lệ (nên không bao giờ đụng vào từ hợp lệ, tên riêng
     * hay từ hiếm), có dấu hiệu đang gõ tiếng Việt (có phím Telex hoặc từ đứng trước là tiếng Việt), từ đích đủ phổ biến và
     * duy nhất (hoặc áp đảo).
     */
    private fun evaluateVi(raw: String, display: String, ctx: TextCtx): Correction? {
        val lex = lexicon() ?: return null
        val cv = TelexEngine.compose(raw)
        val cl = cv.lowercase()
        if (raw.length < 3 || raw.any { it.code >= 128 }) return null
        if (isKnown(display.lowercase()) || isKnown(cl)) return null
        if (VnSyllable.isValid(cl, strict = true)) return null                 // có thể là từ Việt hợp lệ: không đụng
        if (!(cv != raw || ctx.prevLang == Lang.VI)) return null               // phải có dấu hiệu đang gõ tiếng Việt
        val len = VnText.fold(cl).length
        val t = VnSyllable.toneOf(cl)
        val viol = VnSyllable.stopCodaViolation(cl)
        val ok = ArrayList<SpellCandidate>()
        for (c in viCandidates(raw, ctx, 0)) {
            if (lex.freqVi(c.word) < 0.3f) continue
            // Người gõ đã chủ động chọn dấu thanh này thì không đổi sang từ khác dấu
            if (c.kind != FixKind.ACCENT && t != 0 && VnSyllable.toneOf(c.word) != t && !viol) continue
            val target = VnText.fold(c.word).length
            val good = when (c.kind) {
                FixKind.ACCENT, FixKind.TRANSPOSE -> len >= 3
                FixKind.NEIGHBOR -> len >= 4 && c.pos > 0
                FixKind.MISSING -> len >= 4 && c.pos > 0 && c.pos < target - 1      // vị trí tính trên từ đích
                FixKind.EXTRA -> len >= 4 && c.pos > 0 && c.pos < len - 1
                else -> false
            }
            if (good) ok.add(c)
        }
        if (ok.isNotEmpty() && (ok.size == 1 || ok[0].score - ok[1].score >= 0.35f)) {
            return Correction(display, SuggestionEngine.applyCase(display, ok[0].word), FixKind.VI_TYPO)
        }
        return null
    }

    /**
     * Từ [word] (đã là từ tiếng Việt hợp lệ) có thể đã gõ sai dấu so với ngữ cảnh? Trả về từ thay thế hoặc null.
     * [before] là ngữ cảnh đứng TRƯỚC [word]. Bằng chứng: từ khác dấu nằm trong những từ thường đứng sau từ trước (hạng cao),
     * còn chính [word] thì không; hoặc người dùng đã gõ cặp đó nhiều lần. [strong] = ngưỡng chặt hơn dùng cho tự sửa.
     */
    fun toneAlternative(word: String, before: TextCtx, strong: Boolean): String? {
        val lex = lexicon() ?: return null
        val w = word.lowercase()
        if (!lex.isVi(w)) return null
        val variants = lex.variantsOf(w)
        if (variants.isEmpty()) return null
        val u = user()
        if (u != null && !before.start && before.prev.isNotEmpty()) {
            val key = before.prev.last()
            var best: String? = null
            var bestScore = 0f
            for (v in variants) {
                val sc = u.bigram(key, v)
                if (sc >= 0.4f && u.bigram(key, w) == 0f && sc > bestScore) { best = v; bestScore = sc }
            }
            if (best != null) return best
        }
        val lim = if (strong) 1 else 2
        val margin = if (strong) 0.3f else 0.2f
        for ((k, _) in lex.contextKeys(before)) {
            val lst = lex.nextWords(k) ?: continue
            if (lst.size < 5) continue
            if (lst.contains(w)) return null                       // từ này đúng ngữ cảnh
            var best: String? = null
            var bestIdx = Int.MAX_VALUE
            for (v in variants) {
                val idx = lst.indexOf(v)
                if (idx in 0..lim && lex.freqVi(v) - lex.freqVi(w) >= margin && idx < bestIdx) { best = v; bestIdx = idx }
            }
            if (best != null) return best
        }
        return null
    }

    /** Tự sửa dấu thanh theo ngữ cảnh (chỉ khi người dùng bật, ngưỡng chặt); null = giữ nguyên. */
    fun evaluateTone(display: String, dec: Decision, ctx: TextCtx): Correction? {
        if (display.isEmpty() || dec.alt != null || isProtected(display, ctx)) return null
        val alt = toneAlternative(display.lowercase(), ctx, true) ?: return null
        return Correction(display, SuggestionEngine.applyCase(display, alt), FixKind.TONE)
    }

    companion object {
        private val SUFFIXES = listOf("s", "es", "ed", "d", "er", "r", "ing", "ly", "y", "ies")
        private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val OFFSET = floatArrayOf(0f, 0.5f, 1.5f)
        private val POS: Map<Char, Pair<Float, Int>> = HashMap<Char, Pair<Float, Int>>().also { m ->
            ROWS.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> m[ch] = (c + OFFSET[r]) to r } }
        }

        /** Hai phím kề nhau trên bàn phím QWERTY? */
        fun neighbor(a: Char, b: Char): Boolean {
            val pa = POS[a] ?: return false
            val pb = POS[b] ?: return false
            if (a == b) return false
            return Math.abs(pa.first - pb.first) <= 1.0f && Math.abs(pa.second - pb.second) <= 1
        }

        /**
         * Loại lỗi nếu [t] (đã gõ) cách [c] (từ đúng) đúng một thao tác kiểu Damerau, kèm vị trí lỗi trong [t]; ngược lại null.
         */
        fun editKind(t: String, c: String): Pair<FixKind, Int>? {
            if (t == c) return null
            val lt = t.length
            val lc = c.length
            if (lt == lc) {
                val diff = ArrayList<Int>()
                for (i in 0 until lt) if (t[i] != c[i]) diff.add(i)
                if (diff.size == 1) {
                    val i = diff[0]
                    return (if (neighbor(t[i], c[i])) FixKind.NEIGHBOR else FixKind.SUBST) to i
                }
                if (diff.size == 2 && diff[1] == diff[0] + 1 && t[diff[0]] == c[diff[1]] && t[diff[1]] == c[diff[0]]) {
                    return FixKind.TRANSPOSE to diff[0]
                }
                return null
            }
            if (lc == lt + 1) {                       // người gõ thiếu một ký tự
                for (i in 0 until lc) if (c.substring(0, i) + c.substring(i + 1) == t) return FixKind.MISSING to i
                return null
            }
            if (lt == lc + 1) {                       // người gõ thừa một ký tự
                for (i in 0 until lt) if (t.substring(0, i) + t.substring(i + 1) == c) return FixKind.EXTRA to i
                return null
            }
            return null
        }
    }
}

/**
 * Ghi nhớ lần tự sửa vừa xảy ra để bấm Xóa lùi ngay sau đó thì khôi phục nguyên văn người dùng đã gõ
 * (giữ nguyên dấu cách / dấu câu đi kèm, không làm nhảy con trỏ). Mọi thao tác nhập khác đều hủy khả năng hoàn tác.
 */
class AutoCorrectUndo {
    class Record(val original: String, val corrected: String, val separator: String)

    private var rec: Record? = null

    fun remember(original: String, corrected: String, separator: String) { rec = Record(original, corrected, separator) }
    fun clear() { rec = null }
    val pending: Record? get() = rec

    /** [textBefore] = đoạn chữ ngay trước con trỏ; chỉ hoàn tác khi nó đúng bằng "từ đã sửa + dấu phân cách". */
    fun canUndo(textBefore: CharSequence?): Boolean {
        val r = rec ?: return false
        return textBefore != null && textBefore.toString() == r.corrected + r.separator
    }

    /** Số ký tự cần xóa lùi (từ đã sửa + dấu phân cách). */
    fun deleteCount(): Int = rec?.let { it.corrected.length + it.separator.length } ?: 0

    /** Chữ cần chèn lại: từ gốc + dấu phân cách. */
    fun restoreText(): String = rec?.let { it.original + it.separator } ?: ""
}
