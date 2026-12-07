package com.inventory.scannerkeyboard

import android.content.res.AssetManager

/** Nạp từ điển từ assets/lex trên luồng nền để không chặn giao diện; trong lúc chưa nạp xong bộ gõ vẫn chạy bình thường. */
object LexiconLoader {
    fun loadAsync(assets: AssetManager, onDone: (Lexicon?) -> Unit) {
        val t = Thread {
            val lex: Lexicon? = try {
                assets.open("lex/vi_words.txt").use { vi ->
                    assets.open("lex/en_words.txt").use { en ->
                        assets.open("lex/bigrams.txt").use { bg -> Lexicon.fromStreams(vi, en, bg) }
                    }
                }
            } catch (_: Throwable) { null }
            onDone(lex)
        }
        t.name = "lexicon-loader"
        t.isDaemon = true
        t.priority = Thread.MIN_PRIORITY
        t.start()
    }
}
