package com.inventory.scannerkeyboard

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserModelTest {
    private val ac = AutoCorrectEngine({ TestLex.lex }, { null })

    @Test fun unknownWordsBecomeFamiliarAfterThreeUses() {
        val u = UserModel()
        u.learn("kubernetes", null, null, false, false)
        u.learn("kubernetes", null, null, false, false)
        assertFalse(u.isKnown("kubernetes"))
        u.learn("kubernetes", null, null, false, false)
        assertTrue(u.isKnown("kubernetes"))
        assertEquals(listOf("kubernetes"), u.personalWords())
    }

    @Test fun strongSignalCountsDouble() {
        val u = UserModel()
        u.learn("hưng", null, null, true, false)
        u.learn("hưng", null, null, true, false)
        assertTrue(u.isKnown("hưng"))
    }

    @Test fun lexiconWordsAreNotListedAsPersonal() {
        val u = UserModel()
        repeat(5) { u.learn("project", "my", null, false, true) }
        assertTrue(u.isKnown("project"))
        assertTrue(u.personalWords().isEmpty())
    }

    @Test fun explicitAddAndRemove() {
        val u = UserModel()
        u.addExplicit("Hưng")
        assertTrue(u.isKnown("hưng"))
        u.learn("xem", "hưng", null, false, true)
        u.learn("hưng", "xem", null, false, false)
        u.remove("hưng")
        assertFalse(u.isKnown("hưng"))
        assertTrue(u.nextFor("xem", 5).isEmpty())
    }

    @Test fun onlyPlainWordsAreLearned() {
        val u = UserModel()
        for (w in listOf("abc123", "a", "me@mail.com", "https://x.y", "1234", "x".repeat(40), "pass-word", "o'clock")) {
            u.learn(w, null, null, true, false)
        }
        assertEquals(0, u.wordCount)
        u.learn("ok", "<s>", null, false, true)
        assertEquals(1, u.wordCount)
        assertEquals(1, u.bigramCount)
    }

    @Test fun serializeAndParseRoundTrip() {
        val u = UserModel()
        repeat(4) { u.learn("kubernetes", "chạy", "tôi", false, false) }
        u.learn("xem", "đang", "tôi", true, true)
        u.addExplicit("hưng")
        u.reject("teh")
        val back = UserModel.parse(u.serialize())
        assertEquals(u.wordCount, back.wordCount)
        assertEquals(u.bigramCount, back.bigramCount)
        assertEquals(u.freq("kubernetes"), back.freq("kubernetes"), 0.0001f)
        assertEquals(u.bigram("tôi chạy", "kubernetes"), back.bigram("tôi chạy", "kubernetes"), 0.0001f)
        assertEquals(u.personalWords().sorted(), back.personalWords().sorted())
        assertTrue(back.isRejected("teh"))
        assertTrue(back.isKnown("hưng"))
    }

    @Test fun corruptedLinesAreIgnored() {
        val back = UserModel.parse("#userdata v1\nW\tokword\t3\t0\t0\nW\tbad\nB\tonly\nR\n\nX\tfoo\nW\tgoodw\tx\t0\t0\n")
        assertEquals(1, back.wordCount)
        assertTrue(back.isKnown("okword"))
    }

    @Test fun sizeIsCappedButExplicitWordsSurvive() {
        fun w(i: Int): String { var n = i; val sb = StringBuilder(); repeat(4) { sb.append('a' + n % 26); n /= 26 }; return sb.toString() }
        val u = UserModel()
        u.addExplicit("giữ")
        for (i in 0 until UserModel.MAX_WORDS + 200) u.learn(w(i), null, null, false, false)
        assertTrue(u.wordCount <= UserModel.MAX_WORDS)
        assertTrue(u.isKnown("giữ"))
    }

    @Test fun clearForgetsEverything() {
        val u = UserModel()
        u.addExplicit("hưng"); u.reject("teh"); u.learn("xem", "đang", null, false, true)
        u.clear()
        assertEquals(0, u.wordCount)
        assertEquals(0, u.bigramCount)
        assertFalse(u.isRejected("teh"))
        assertEquals("", u.serialize().lines().filter { it.isNotEmpty() && !it.startsWith("#") }.joinToString())
    }

    // ---- Chính sách học (quyền riêng tư) ----
    @Test fun learningPolicy() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(LearningPolicy.allowed(text, 0))
        assertTrue(LearningPolicy.allowed(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0))
        assertFalse(LearningPolicy.allowed(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0))
        assertFalse(LearningPolicy.allowed(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0))
        assertFalse(LearningPolicy.allowed(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0))
        assertFalse(LearningPolicy.allowed(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0))
        assertFalse(LearningPolicy.allowed(text or InputType.TYPE_TEXT_VARIATION_URI, 0))
        assertFalse(LearningPolicy.allowed(InputType.TYPE_CLASS_NUMBER, 0))
        assertFalse(LearningPolicy.allowed(InputType.TYPE_CLASS_PHONE, 0))
        assertFalse(LearningPolicy.allowed(InputType.TYPE_CLASS_DATETIME, 0))
        assertFalse(LearningPolicy.allowed(text, 0x1000000))       // IME_FLAG_NO_PERSONALIZED_LEARNING (tab ẩn danh)
    }

    // ---- Học thói quen ảnh hưởng đến gợi ý, dần dần ----
    private fun nextWith(times: Int): List<String> {
        val u = UserModel()
        repeat(times) { u.learn("xem", "đang", "tôi", false, true) }
        val e = SuggestionEngine(TestLex.detector, { u }, ac) { TestLex.lex }
        return e.forNext(TextCtx(listOf("tôi", "đang"), Lang.VI, false)).map { it.text }
    }

    @Test fun habitsRiseGraduallyWithUse() {
        assertEquals("học", nextWith(0)[0])
        assertEquals("học", nextWith(1)[0])
        val three = nextWith(3)
        assertTrue("xem phải xuất hiện sau 3 lần: $three", three.contains("xem") && three[0] != "xem")
        assertEquals("xem", nextWith(8)[0])
    }

    @Test fun personalWordsAreOfferedAsCompletion() {
        val u = UserModel()
        u.addExplicit("hưng")
        val e = SuggestionEngine(TestLex.detector, { u }, ac) { TestLex.lex }
        val ctx = TextCtx()
        val dec = TestLex.detector.decide("Hun", ctx)
        assertTrue(e.forComposing("Hun", dec, ctx).map { it.text }.contains("Hưng"))
    }

    @Test fun learnedStartOfSentenceWords() {
        val u = UserModel()
        repeat(10) { u.learn("alo", "<s>", null, false, false) }
        val e = SuggestionEngine(TestLex.detector, { u }, ac) { TestLex.lex }
        assertEquals("Alo", e.forNext(TextCtx(start = true)).first().text)
    }
}
