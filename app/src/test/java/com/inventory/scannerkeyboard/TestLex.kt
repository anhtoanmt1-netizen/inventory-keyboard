package com.inventory.scannerkeyboard

import java.io.File
import java.text.Normalizer

/** Dùng chung cho các test: nạp từ điển thật trong assets và dựng sẵn bộ nhận diện / gợi ý. */
object TestLex {
    val lex: Lexicon by lazy {
        var dir = File("src/main/assets/lex")
        if (!dir.exists()) dir = File("app/src/main/assets/lex")
        fun read(n: String) = File(dir, n).readLines(Charsets.UTF_8)
        Lexicon(Lexicon.parseWords(read("vi_words.txt")), Lexicon.parseWords(read("en_words.txt")), Lexicon.parseBigrams(read("bigrams.txt")))
    }
    val detector = LanguageDetector { lex }
    val engine = SuggestionEngine(detector) { lex }

    val NEUTRAL = TextCtx()
    val IN_VI = TextCtx(prevLang = Lang.VI, start = false)
    val IN_EN = TextCtx(prevLang = Lang.EN, start = false)

    /** Gõ một câu theo Telex (các từ cách nhau bởi dấu cách), mỗi từ dùng ngôn ngữ của từ liền trước làm ngữ cảnh. */
    fun typeSentence(raw: String): String {
        var ctx = TextCtx()
        val out = ArrayList<String>()
        for (rw in raw.split(' ')) {
            val d = detector.decide(rw, ctx)
            out.add(d.display)
            ctx = TextCtx(prevLang = detector.classify(d.display), start = false)
        }
        return out.joinToString(" ")
    }

    /** Chuỗi phím Telex tạo ra một từ tiếng Việt (dấu thanh gõ ở cuối từ). */
    fun toTelex(word: String): String {
        val keys = charArrayOf(' ', 's', 'f', 'r', 'x', 'j')
        val sb = StringBuilder()
        var tone = 0
        for (ch in word) {
            if (ch == 'đ') { sb.append("dd"); continue }
            val d = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            var circ = false
            var breve = false
            var horn = false
            for (k in 1 until d.length) {
                when (d[k]) {
                    '\u0302' -> circ = true
                    '\u0306' -> breve = true
                    '\u031B' -> horn = true
                    '\u0301' -> tone = 1
                    '\u0300' -> tone = 2
                    '\u0309' -> tone = 3
                    '\u0303' -> tone = 4
                    '\u0323' -> tone = 5
                }
            }
            sb.append(d[0])
            if (circ) sb.append(d[0])
            if (breve || horn) sb.append('w')
        }
        if (tone != 0) sb.append(keys[tone])
        return sb.toString()
    }
}
