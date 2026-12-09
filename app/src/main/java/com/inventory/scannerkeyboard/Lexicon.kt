package com.inventory.scannerkeyboard

import java.io.InputStream

/**
 * Từ điển cục bộ: danh sách từ tiếng Việt (mỗi từ một âm tiết), danh sách từ tiếng Anh và bảng "từ đi liền nhau".
 * Thứ tự trong file là hạng tần suất (từ thông dụng nhất đứng đầu); điểm tần suất = 1 / (1 + hạng / [R]).
 *
 * Định dạng file:
 *  - vi_words.txt, en_words.txt: nhiều từ cách nhau bởi khoảng trắng, dòng bắt đầu bằng # là chú thích.
 *  - bigrams.txt: "từ trước: từ sau 1, từ sau 2, ..." (khóa có thể gồm hai từ), <s> = đầu câu. Khóa trùng được gộp.
 * Có thể thay bằng danh sách lớn hơn cùng định dạng mà không phải sửa mã.
 */
class Lexicon(viWords: List<String>, enWords: List<String>, bigramLines: List<String>) {
    val vi: List<String>
    val en: List<String>
    /** Từ tiếng Việt đã bỏ dấu, song song với [vi]. */
    val viFolded: List<String>
    private val viRank = HashMap<String, Int>()
    private val enRank = HashMap<String, Int>()
    private val next = HashMap<String, MutableList<String>>()
    private val byFold = HashMap<String, MutableList<String>>()

    init {
        vi = rank(viWords, viRank)
        en = rank(enWords, enRank)
        viFolded = vi.map { VnText.fold(it) }
        for (i in vi.indices) byFold.getOrPut(viFolded[i]) { ArrayList() }.add(vi[i])
        for (line in bigramLines) {
            val c = line.indexOf(':')
            if (c <= 0) continue
            val key = VnText.nfc(line.substring(0, c).trim().lowercase())
            val cur = next.getOrPut(key) { ArrayList() }
            for (t in line.substring(c + 1).split(',')) {
                val w = VnText.nfc(t.trim().lowercase())
                if (w.isNotEmpty() && !cur.contains(w)) cur.add(w)
            }
        }
    }

    private fun rank(words: List<String>, into: HashMap<String, Int>): List<String> {
        val out = ArrayList<String>()
        for (raw in words) {
            val w = VnText.nfc(raw.lowercase())
            if (w.isNotEmpty() && !into.containsKey(w)) { into[w] = out.size; out.add(w) }
        }
        return out
    }

    /** Các từ tiếng Việt khác có cùng chữ cái khi bỏ dấu (đang / đằng / đắng, tối / tới / tồi). */
    fun variantsOf(w: String): List<String> = byFold[VnText.fold(w)]?.filter { it != w } ?: emptyList()

    fun isVi(w: String) = viRank.containsKey(w)
    fun isEn(w: String) = enRank.containsKey(w)
    fun freqVi(w: String): Float = viRank[w]?.let { 1f / (1f + it / R) } ?: 0f
    fun freqEn(w: String): Float = enRank[w]?.let { 1f / (1f + it / R) } ?: 0f
    /** Danh sách từ thường đứng sau [key] (từ khả năng cao nhất trước), hoặc null nếu không có. */
    fun nextWords(key: String): List<String>? = next[key]

    /** Các khóa tra bảng từ đi liền nhau theo ngữ cảnh, khóa cụ thể (hai từ) trước: ("tôi đang", 1.0), ("đang", 0.6), ("<s>", 0.6). */
    fun contextKeys(ctx: TextCtx): List<Pair<String, Float>> {
        val p = ctx.prev
        val out = ArrayList<Pair<String, Float>>()
        if (p.size >= 2) out.add((p[p.size - 2] + " " + p[p.size - 1]) to 1.0f)
        if (p.isNotEmpty()) out.add(p[p.size - 1] to 0.6f)
        if (ctx.start || p.isEmpty()) out.add("<s>" to 0.6f)
        return out
    }

    /** Điểm ngữ cảnh của [w]: dùng khóa cụ thể nhất có chứa [w], không có thì xuống khóa ngắn hơn. */
    fun bigramScore(ctx: TextCtx, w: String): Float {
        for ((k, wt) in contextKeys(ctx)) {
            val lst = next[k] ?: continue
            val i = lst.indexOf(w)
            if (i >= 0) return wt * maxOf(0.1f, 1f - 0.15f * i)
        }
        return 0f
    }

    companion object {
        const val R = 300f

        fun parseWords(lines: List<String>): List<String> =
            lines.filter { !it.startsWith("#") }.flatMap { l -> l.split(Regex("\\s+")).filter { it.isNotEmpty() } }

        fun parseBigrams(lines: List<String>): List<String> =
            lines.filter { it.isNotBlank() && !it.startsWith("#") }

        fun fromStreams(vi: InputStream, en: InputStream, bigrams: InputStream): Lexicon {
            fun read(s: InputStream) = s.bufferedReader(Charsets.UTF_8).use { it.readLines() }
            return Lexicon(parseWords(read(vi)), parseWords(read(en)), parseBigrams(read(bigrams)))
        }
    }
}
