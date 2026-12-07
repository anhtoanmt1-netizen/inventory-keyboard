package com.inventory.scannerkeyboard

import kotlin.math.ln

/**
 * Dữ liệu cá nhân học được trên máy: từ điển cá nhân, tần suất từ và các cặp từ hay đi liền nhau của người dùng,
 * cùng danh sách từ đã bị người dùng hoàn tác tự sửa. Không chứa văn bản gốc, chỉ có số đếm từng từ / từng cặp từ.
 *
 * Quy tắc:
 *  - Chỉ nhận từ gồm toàn chữ cái dài 2 đến 24 ký tự (không nhận số, email, đường dẫn, mã).
 *  - Một từ chưa có trong từ điển gốc trở thành "từ quen" sau [KNOWN_AFTER] lần dùng hoặc khi người dùng thêm chủ động.
 *  - Có giới hạn dung lượng ([MAX_WORDS], [MAX_BIGRAMS]) và giảm dần số đếm theo thời gian; mục chủ động không bị xóa tự động.
 *  - Mọi thao tác đều an toàn giữa các luồng (luồng lưu file đọc song song với luồng giao diện).
 * Không phụ thuộc Android nên kiểm thử được trên JVM.
 */
class UserModel {
    private class Stat(var count: Int, var explicit: Boolean, var base: Boolean)

    private val words = LinkedHashMap<String, Stat>()
    private val bigrams = HashMap<String, HashMap<String, Int>>()
    private var bigramEntries = 0
    private val rejected = LinkedHashSet<String>()
    private var events = 0

    val wordCount: Int
        @Synchronized get() = words.size
    val bigramCount: Int
        @Synchronized get() = bigramEntries

    @Synchronized fun isKnown(w: String): Boolean {
        val s = words[w] ?: return false
        return s.explicit || s.count >= KNOWN_AFTER
    }

    /** Điểm tần suất dùng của người dùng, 0..1. */
    @Synchronized fun freq(w: String): Float = words[w]?.let { norm(it.count) } ?: 0f

    /** Điểm cặp từ: số lần người dùng gõ [w] ngay sau [key] (một hoặc hai từ), 0..1. */
    @Synchronized fun bigram(key: String, w: String): Float = norm(bigrams[key]?.get(w) ?: 0)

    @Synchronized fun nextFor(key: String, limit: Int): List<Pair<String, Int>> =
        bigrams[key]?.entries?.sortedByDescending { it.value }?.take(limit)?.map { it.key to it.value } ?: emptyList()

    /** Từ cá nhân (không có trong từ điển gốc) đã quen hoặc do người dùng thêm. */
    @Synchronized fun personalWords(): List<String> =
        words.entries.filter { !it.value.base && (it.value.explicit || it.value.count >= KNOWN_AFTER) }.map { it.key }

    @Synchronized fun isRejected(w: String): Boolean = rejected.contains(w)

    /** Người dùng hoàn tác một lần tự sửa: từ gốc này không bao giờ bị tự sửa nữa. */
    @Synchronized fun reject(word: String) {
        val w = VnText.nfc(word.lowercase())
        if (!plausible(w)) return
        rejected.add(w)
        while (rejected.size > MAX_REJECTED) rejected.remove(rejected.first())
    }

    /**
     * Ghi nhận một từ vừa được chốt. [prev1] / [prev2] là hai từ đứng trước (hoặc "<s>" nếu đầu câu); [strong] = người dùng
     * chủ động chọn (gợi ý hoặc hoàn tác sửa) nên tính gấp đôi; [inLexicon] = từ đã có trong từ điển gốc.
     */
    @Synchronized fun learn(word: String, prev1: String?, prev2: String?, strong: Boolean, inLexicon: Boolean) {
        val w = VnText.nfc(word.lowercase())
        if (!plausible(w)) return
        val inc = if (strong) 2 else 1
        val st = words.getOrPut(w) { Stat(0, false, inLexicon) }
        st.count += inc
        if (inLexicon) st.base = true
        if (prev1 != null && validPrev(prev1)) {
            addBigram(prev1, w, inc)
            if (prev2 != null && validPrev(prev2)) addBigram("$prev2 $prev1", w, inc)
        }
        if (words.size > MAX_WORDS) trimWords()
        if (bigramEntries > MAX_BIGRAMS) trimBigrams()
        events++
        if (events % DECAY_EVERY == 0) decay()
    }

    /** Thêm chủ động vào từ điển cá nhân (không bị xóa tự động, không bao giờ bị tự sửa). */
    @Synchronized fun addExplicit(word: String, inLexicon: Boolean = false) {
        val w = VnText.nfc(word.lowercase())
        if (!plausible(w)) return
        val st = words.getOrPut(w) { Stat(0, true, inLexicon) }
        st.explicit = true
        if (st.count < KNOWN_AFTER) st.count = KNOWN_AFTER
        rejected.remove(w)
    }

    /** Xóa một từ khỏi từ điển cá nhân, cùng các cặp từ có từ đó đứng sau. */
    @Synchronized fun remove(word: String) {
        val w = VnText.nfc(word.lowercase())
        words.remove(w)
        val it = bigrams.entries.iterator()
        while (it.hasNext()) {
            val m = it.next().value
            if (m.remove(w) != null) bigramEntries--
            if (m.isEmpty()) it.remove()
        }
    }

    @Synchronized fun clear() {
        words.clear(); bigrams.clear(); rejected.clear(); bigramEntries = 0; events = 0
    }

    // ------------------------------------------------------------------ lưu / nạp
    @Synchronized fun serialize(): String {
        val sb = StringBuilder("#userdata v1\n")
        for ((w, s) in words) sb.append("W\t").append(w).append('\t').append(s.count).append('\t')
            .append(if (s.explicit) 1 else 0).append('\t').append(if (s.base) 1 else 0).append('\n')
        for ((prev, m) in bigrams) for ((next, n) in m) sb.append("B\t").append(prev).append('\t').append(next).append('\t').append(n).append('\n')
        for (w in rejected) sb.append("R\t").append(w).append('\n')
        return sb.toString()
    }

    // ------------------------------------------------------------------ nội bộ
    private fun addBigram(prev: String, next: String, inc: Int) {
        val m = bigrams.getOrPut(prev) { HashMap() }
        val old = m[next]
        if (old == null) bigramEntries++
        m[next] = (old ?: 0) + inc
    }

    private fun trimWords() {
        val victims = words.entries.filter { !it.value.explicit }.sortedBy { it.value.count }
        var i = 0
        val target = (MAX_WORDS * 0.9).toInt()
        while (words.size > target && i < victims.size) { words.remove(victims[i].key); i++ }
    }

    private fun trimBigrams() {
        class E(val prev: String, val next: String, val n: Int)
        val all = ArrayList<E>()
        for ((p, m) in bigrams) for ((n, c) in m) all.add(E(p, n, c))
        all.sortBy { it.n }
        val target = (MAX_BIGRAMS * 0.9).toInt()
        var i = 0
        while (bigramEntries > target && i < all.size) {
            val e = all[i]
            val m = bigrams[e.prev]
            if (m != null && m.remove(e.next) != null) { bigramEntries--; if (m.isEmpty()) bigrams.remove(e.prev) }
            i++
        }
    }

    /** Giảm dần số đếm (nhân 3/4) để thói quen cũ phai đi; mục chủ động giữ nguyên. */
    private fun decay() {
        val wi = words.entries.iterator()
        while (wi.hasNext()) {
            val s = wi.next().value
            if (s.explicit) continue
            s.count = s.count * 3 / 4
            if (s.count == 0) wi.remove()
        }
        val bi = bigrams.entries.iterator()
        while (bi.hasNext()) {
            val m = bi.next().value
            val mi = m.entries.iterator()
            while (mi.hasNext()) {
                val e = mi.next()
                e.setValue(e.value * 3 / 4)
                if (e.value == 0) { mi.remove(); bigramEntries-- }
            }
            if (m.isEmpty()) bi.remove()
        }
    }

    companion object {
        const val KNOWN_AFTER = 3
        const val MAX_WORDS = 3000
        const val MAX_BIGRAMS = 8000
        const val MAX_REJECTED = 500
        const val DECAY_EVERY = 1000

        fun norm(n: Int): Float = minOf(1f, ln(1f + n) / ln(31f))

        /** Chỉ học từ gồm toàn chữ cái, dài 2 đến 24 ký tự. */
        fun plausible(w: String): Boolean = w.length in 2..24 && w.all { it.isLetter() }

        private fun validPrev(p: String) = p == "<s>" || plausible(p)

        fun parse(text: String): UserModel {
            val m = UserModel()
            for (line in text.lineSequence()) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val f = line.split('\t')
                when (f[0]) {
                    "W" -> if (f.size >= 5) {
                        val c = f[2].toIntOrNull() ?: continue
                        if (plausible(f[1])) m.words[f[1]] = Stat(c, f[3] == "1", f[4] == "1")
                    }
                    "B" -> if (f.size >= 4) {
                        val c = f[3].toIntOrNull() ?: continue
                        if (c > 0) m.addBigram(f[1], f[2], c)
                    }
                    "R" -> if (f.size >= 2 && plausible(f[1])) m.rejected.add(f[1])
                }
            }
            return m
        }
    }
}
