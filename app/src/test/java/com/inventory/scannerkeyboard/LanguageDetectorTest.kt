package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageDetectorTest {
    private val d = TestLex.detector
    private val lex = TestLex.lex

    private fun check(raw: String, expected: String) = assertEquals("Gõ \"$raw\"", expected, TestLex.typeSentence(raw))

    // ---- Nhóm 1: Telex (bản mô tả gõ "Cam own" và "dang" thiếu phím dấu, ở đây dùng Telex đầy đủ) ----
    @Test fun telex() {
        check("Tooi", "Tôi")
        check("Vieetj", "Việt")
        check("Xin chaof", "Xin chào")
        check("Camr own", "Cảm ơn")
        check("Tieengs Vieetj", "Tiếng Việt")
        check("Tooi ddang hocj laapj trinhf", "Tôi đang học lập trình")
    }

    // ---- Nhóm 2: tiếng Anh không bị Telex làm sai ----
    @Test fun english() {
        for (s in listOf(
            "Hello world", "Good morning", "Thank you", "Design", "Software", "Keyboard", "Update", "Application",
            "Settings", "Gaming", "User experience", "Software update", "Keyboard settings", "Application design",
            "office", "thanks", "this"
        )) check(s, s)
    }

    // ---- Nhóm 3: song ngữ trong cùng một câu ----
    @Test fun bilingual() {
        check("Tooi ddang hocj English", "Tôi đang học English")
        check("Hoom nay tooi cos meeting vowis team", "Hôm nay tôi có meeting với team")
        check("Banj kieemr tra laij file design giups tooi nhes", "Bạn kiểm tra lại file design giúp tôi nhé")
        check("Tooi muoons update application mowis", "Tôi muốn update application mới")
        check("Hayx mowr Settings ddeer thay ddooir keyboard", "Hãy mở Settings để thay đổi keyboard")
        check("Tooi ddang lamf project veef Artificial Intelligence", "Tôi đang làm project về Artificial Intelligence")
        check("Banj guwir feedback sau khi test nhes", "Bạn gửi feedback sau khi test nhé")
        check("Sanr phaamr nayf cos user experience raats toots", "Sản phẩm này có user experience rất tốt")
        check("Tooi ddang lamf project mowis", "Tôi đang làm project mới")
        check("Hoom nay cos meeting", "Hôm nay có meeting")
        check("Hayx mowr Settings ddeer chinhr keyboard", "Hãy mở Settings để chỉnh keyboard")
    }

    @Test fun englishNeverChangedInEnglishContext() {
        val allowed = setOf("sex") // "sẽ" quá phổ biến trong tiếng Việt; vẫn được đưa vào gợi ý thay thế
        val bad = lex.en.filter { it.all { c -> c.isLetter() } && it !in allowed && d.decide(it, TestLex.IN_EN).display != it }
        assertTrue("Từ tiếng Anh bị đổi sai: $bad", bad.isEmpty())
    }

    @Test fun vietnameseWordsSurviveInVietnameseContext() {
        val bad = ArrayList<String>()
        for (w in lex.vi) {
            if (!VnSyllable.isValid(w)) continue                     // từ mượn (pin, video...) không có phím dấu
            val raw = TestLex.toTelex(w)
            if (TelexEngine.compose(raw) != w) continue              // cách gõ khác của bộ Telex hiện có
            if (d.decide(raw, TestLex.IN_VI).display != w) bad.add(w)
        }
        assertTrue("Từ tiếng Việt bị bộ nhận diện làm sai: $bad", bad.isEmpty())
    }

    @Test fun vietnameseLostOnlyToRealEnglishWordsWithoutContext() {
        for (w in lex.vi) {
            if (!VnSyllable.isValid(w)) continue
            val raw = TestLex.toTelex(w)
            if (TelexEngine.compose(raw) != w) continue
            if (d.decide(raw, TestLex.NEUTRAL).display != w) {
                assertTrue("$w bị đổi thành chữ không phải từ tiếng Anh: $raw", lex.isEn(raw.lowercase()))
            }
        }
    }

    @Test fun ambiguousWordsFollowContext() {
        assertEquals("cả", d.decide("car", TestLex.NEUTRAL).display)            // người Việt gõ "car" cho "cả"
        assertEquals("car", d.decide("car", TestLex.IN_EN).display)             // sau từ tiếng Anh thì giữ "car"
        assertEquals("cả", d.decide("car", TextCtx(prevLang = Lang.VI, start = false)).display)
        assertEquals("thêm", d.decide("theem", TestLex.NEUTRAL).display)        // gõ đôi nguyên âm liền nhau = tiếng Việt
        assertEquals("theme", d.decide("theme", TestLex.IN_EN).display)         // gõ cách quãng sau tiếng Anh = giữ nguyên
    }

    @Test fun alternativeReadingIsKept() {
        val dec = d.decide("car", TestLex.NEUTRAL)
        assertEquals("cả", dec.display)
        assertEquals("car", dec.alt)
        val dec2 = d.decide("car", TestLex.IN_EN)
        assertEquals("cả", dec2.alt)
    }

    @Test fun englishWordIsNotTurnedIntoNonSyllableAfterVietnamese() {
        // "wrong" → "ửong" không phải âm tiết tiếng Việt: luôn giữ tiếng Anh dù từ đứng trước là tiếng Việt
        assertEquals("wrong", d.decide("wrong", TestLex.IN_VI).display)
        assertEquals("wrong", d.decide("wrong", TestLex.NEUTRAL).display)
    }

    @Test fun autoOffRestoresOldBehaviour() {
        assertEquals("settíng", d.decide("settings", TestLex.NEUTRAL, telex = true, auto = false).display)
        assertEquals("settings", d.decide("settings", TestLex.NEUTRAL, telex = true, auto = true).display)
        assertEquals("settings", d.decide("settings", TestLex.NEUTRAL, telex = false).display)
    }

    @Test fun withoutLexiconStillProtectsEnglishByPhonotactics() {
        val bare = LanguageDetector { null }
        assertEquals("settings", bare.decide("settings", TextCtx()).display)
        assertEquals("software", bare.decide("software", TextCtx()).display)
        assertEquals("Việt", bare.decide("Vieetj", TextCtx()).display)
    }
}
