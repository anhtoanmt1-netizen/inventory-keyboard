package com.inventory.scannerkeyboard

import java.text.Normalizer

/** Tiện ích chữ tiếng Việt dùng chung. Không phụ thuộc Android nên kiểm thử được trên JVM. */
object VnText {
    private val MARKS = Regex("\\p{Mn}+")
    private const val VN_CHARS = "àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ"

    /** Bỏ toàn bộ dấu (kể cả đ → d) và chuyển chữ thường: "Tối" → "toi". */
    fun fold(s: String): String {
        val n = Normalizer.normalize(s.lowercase().replace('đ', 'd'), Normalizer.Form.NFD)
        return MARKS.replace(n, "")
    }

    fun nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

    /** Chữ có chứa ký tự mang dấu / chữ riêng của tiếng Việt (ă â ê ô ơ ư đ hoặc dấu thanh). */
    fun hasVietnameseMarks(s: String): Boolean = s.lowercase().any { VN_CHARS.indexOf(it) >= 0 }
}

/**
 * Kiểm tra một chuỗi (đã được Telex dựng) có thể là âm tiết tiếng Việt hoặc phần đầu của một âm tiết hay không.
 * Dựa trên quy tắc âm vị: phụ âm đầu, nguyên âm, phụ âm cuối, ràng buộc giữa dấu thanh và phụ âm cuối.
 * Kiểm tra "lỏng" chấp nhận cả các trạng thái đang gõ dở (như "uo" trước khi thành "uô"/"ươ").
 *
 * Đây là cổng chặn chính cho việc nhận diện tiếng Anh: "settíng", "sơtảe"... không thể là tiếng Việt nên giữ nguyên chuỗi gõ.
 */
object VnSyllable {
    private val TONES = mapOf(
        'a' to "aáàảãạ", 'ă' to "ăắằẳẵặ", 'â' to "âấầẩẫậ",
        'e' to "eéèẻẽẹ", 'ê' to "êếềểễệ",
        'i' to "iíìỉĩị",
        'o' to "oóòỏõọ", 'ô' to "ôốồổỗộ", 'ơ' to "ơớờởỡợ",
        'u' to "uúùủũụ", 'ư' to "ưứừửữự",
        'y' to "yýỳỷỹỵ"
    )
    /** Ký tự có dấu thanh → (nguyên âm gốc, mã thanh 0..5). */
    private val VOW: Map<Char, Pair<Char, Int>> = HashMap<Char, Pair<Char, Int>>().also { m ->
        for ((base, forms) in TONES) forms.forEachIndexed { t, ch -> m[ch] = base to t }
    }
    private const val VL = "aăâeêioôơuưy"
    private const val CONS = "bcdđghklmnpqrstvx"
    private const val FRONT = "eêiy"

    private val ONSETS: List<String> =
        listOf("ngh", "ng", "nh", "ch", "gh", "gi", "kh", "ph", "qu", "th", "tr") + "bcdđghklmnrstvx".map { it.toString() }
    private val CODAS = setOf("", "c", "ch", "m", "n", "ng", "nh", "p", "t")

    private val STRICT: Set<String> = (
        "a ă â e ê i o ô ơ u ư y ai ao au âu ay ây eo êu ia iê iu oa oă oe oi ôi ơi ua uâ ui uê uô uy ưa ưi ươ ưu yê uơ " +
            "iêu yêu oai oao oay oeo uây uôi uya uyê uyu ươi ươu"
        ).split(' ').toSet()

    private val UNMARK = mapOf('ă' to 'a', 'â' to 'a', 'ê' to 'e', 'ô' to 'o', 'ơ' to 'o', 'ư' to 'u')

    private fun loosen(n: String): Set<String> {
        val pos = n.indices.filter { UNMARK.containsKey(n[it]) }
        val out = HashSet<String>()
        for (mask in 0 until (1 shl pos.size)) {
            val sb = StringBuilder(n)
            for (b in pos.indices) if (mask and (1 shl b) != 0) sb.setCharAt(pos[b], UNMARK.getValue(n[pos[b]]))
            out.add(sb.toString())
        }
        return out
    }

    private val LOOSE: Set<String> = HashSet<String>().also { all -> for (n in STRICT) all.addAll(loosen(n)) }

    private fun checkRest(onset: String, rest: String, tone: Int, strict: Boolean): Boolean {
        if (rest.isEmpty()) return tone == 0
        var i = 0
        while (i < rest.length && VL.indexOf(rest[i]) >= 0) i++
        val nuc = rest.substring(0, i)
        val coda = rest.substring(i)
        if (nuc.isEmpty() || !CODAS.contains(coda)) return false
        if (!(if (strict) STRICT else LOOSE).contains(nuc)) return false
        val front = FRONT.indexOf(nuc[0]) >= 0
        if (onset == "c" && front) return false
        if (onset == "k" && !front) return false
        if ((onset == "gh" || onset == "ngh") && !front) return false
        if ((onset == "g" || onset == "ng") && front && !(onset == "g" && nuc == "i")) return false
        if (onset == "qu" && nuc[0] == 'u') return false
        // Phụ âm cuối c, ch, p, t chỉ đi với thanh ngang, sắc, nặng
        if ((coda == "c" || coda == "ch" || coda == "p" || coda == "t") && tone != 0 && tone != 1 && tone != 5) return false
        return true
    }

    /** Mã dấu thanh của âm tiết: 0 ngang, 1 sắc, 2 huyền, 3 hỏi, 4 ngã, 5 nặng. */
    fun toneOf(s: String): Int {
        for (ch in s.lowercase()) {
            val v = VOW[ch]
            if (v != null && v.second != 0) return v.second
        }
        return 0
    }

    private fun codaOf(s: String): String {
        val l = s.lowercase()
        var i = l.length
        while (i > 0 && VOW[l[i - 1]] == null) i--
        return l.substring(i)
    }

    /** Dấu huyền / hỏi / ngã không thể đi với phụ âm cuối c, ch, p, t (học viết thành "hõc" là gõ nhầm dấu). */
    fun stopCodaViolation(s: String): Boolean {
        val t = toneOf(s)
        if (t != 2 && t != 3 && t != 4) return false
        val c = codaOf(s)
        return c == "c" || c == "ch" || c == "p" || c == "t"
    }

    /** true nếu [s] là âm tiết (hoặc phần đầu âm tiết) tiếng Việt hợp lệ. [strict] = chỉ chấp nhận âm tiết đã hoàn chỉnh. */
    fun isValid(s: String, strict: Boolean = false): Boolean {
        val lower = s.lowercase()
        if (lower.isEmpty()) return true
        val letters = StringBuilder()
        var tone = 0
        for (ch in lower) {
            val v = VOW[ch]
            if (v != null) {
                letters.append(v.first)
                if (v.second != 0) {
                    if (tone != 0) return false
                    tone = v.second
                }
            } else if (CONS.indexOf(ch) >= 0) {
                letters.append(ch)
            } else return false
        }
        val w = letters.toString()
        if (w == "q") return tone == 0
        if (checkRest("", w, tone, strict)) return true
        for (o in ONSETS) {
            if (w.startsWith(o) && checkRest(o, w.substring(o.length), tone, strict)) return true
        }
        return false
    }
}
