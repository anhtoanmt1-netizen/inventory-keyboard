package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineTest {
    private val d = TestLex.detector
    private val e = TestLex.engine

    private fun composing(raw: String, ctx: TextCtx = TextCtx()): List<String> {
        val dec = d.decide(raw, ctx)
        return e.forComposing(raw, dec, ctx).map { it.text }
    }

    private fun next(prev: List<String>, lang: Lang, start: Boolean = false): List<String> =
        e.forNext(TextCtx(prev, lang, start)).map { it.text }

    @Test fun completionAndToneVariants() {
        val a = composing("Tooi")
        assertEquals(setOf("Tôi", "Tối", "Tới"), a.toSet())
        assertEquals("Tôi", a[0])
        val b = composing("ch", TextCtx(listOf("xin"), Lang.VI, false))
        assertTrue("chào và chúc phải nằm trong gợi ý: $b", b.take(2).containsAll(listOf("chào", "chúc")))
        val c = composing("Vieetj")
        assertTrue(c.containsAll(listOf("Việt", "Viết")))
        val p = composing("pro", TestLex.IN_EN)
        assertTrue(p.containsAll(listOf("project", "program")))
    }

    @Test fun nextWordVietnamese() {
        assertEquals(setOf("học", "làm", "đi"), next(listOf("tôi", "đang"), Lang.VI).toSet())
        assertEquals(setOf("bạn", "mọi", "anh"), next(listOf("xin", "chào"), Lang.VI).toSet())
        assertEquals(setOf("bạn", "rất", "nhiều"), next(listOf("cảm", "ơn"), Lang.VI).toSet())
        assertEquals(setOf("tôi", "trời", "chúng"), next(listOf("hôm", "nay"), Lang.VI).toSet())
        assertEquals(setOf("giúp", "gửi", "kiểm"), next(listOf("bạn", "có", "thể"), Lang.VI).toSet())
    }

    @Test fun nextWordBilingual() {
        assertEquals(setOf("việc", "project", "báo"), next(listOf("tôi", "đang", "làm"), Lang.VI).toSet())
        assertEquals(setOf("mới", "này", "của"), next(listOf("tôi", "đang", "làm", "project"), Lang.EN).toSet())
        assertEquals(setOf("ứng", "phần", "version"), next(listOf("tôi", "muốn", "update"), Lang.EN).toSet())
    }

    @Test fun nextWordEnglish() {
        assertEquals(setOf("going", "happy", "working"), next(listOf("i", "am"), Lang.EN).toSet())
        assertEquals(setOf("you", "things", "we"), next(listOf("how", "are"), Lang.EN).toSet())
        assertEquals(setOf("very", "so", "for"), next(listOf("thank", "you"), Lang.EN).toSet())
    }

    @Test fun sentenceStartIsCapitalized() {
        val s = next(emptyList(), Lang.UNKNOWN, start = true)
        assertEquals("Tôi", s[0])
        assertTrue(s.all { it[0].isUpperCase() })
    }

    @Test fun alternativeReadingAppearsWhenAmbiguous() {
        val neutral = composing("car")
        assertEquals("cả", neutral[0])
        assertTrue(neutral.contains("car"))
        val english = composing("car", TestLex.IN_EN)
        assertTrue(english.contains("cả"))
    }

    @Test fun threeSlotsPutBestInTheMiddle() {
        val list = listOf(
            Suggestion("a", SugKind.EXACT, Lang.VI, 3f),
            Suggestion("b", SugKind.VARIANT, Lang.VI, 2f),
            Suggestion("c", SugKind.COMPLETION, Lang.VI, 1f)
        )
        val slots = SuggestionEngine.arrange(list).map { it?.text }
        assertEquals(listOf("b", "a", "c"), slots)
        assertEquals(listOf(null, "a", null), SuggestionEngine.arrange(list.take(1)).map { it?.text })
    }

    @Test fun caseFollowsWhatWasTyped() {
        assertEquals("Tối", SuggestionEngine.applyCase("Tôi", "tối"))
        assertEquals("TỐI", SuggestionEngine.applyCase("TÔI", "tối"))
        assertEquals("tối", SuggestionEngine.applyCase("tôi", "tối"))
        assertEquals("Project", SuggestionEngine.applyCase("P", "project"))
    }

    @Test fun noDuplicatesAndAtMostThree() {
        val r = composing("Tooi")
        assertEquals(r.map { it.lowercase() }.toSet().size, r.size)
        assertTrue(r.size <= 3)
    }

    // ---- Mức 2: gợi ý chính tả và ô "giữ nguyên" ----
    private val ac = AutoCorrectEngine({ TestLex.lex }, { null })
    private val spellEngine = SuggestionEngine(TestLex.detector, { null }, ac) { TestLex.lex }

    @Test fun unknownWordGetsLiteralSlotOnTheLeft() {
        val ctx = TextCtx()
        val dec = d.decide("helo", ctx)
        val list = spellEngine.forComposing("helo", dec, ctx)
        val slots = SuggestionEngine.arrange(list)
        assertEquals(SugKind.LITERAL, slots[0]!!.kind)
        assertEquals("helo", slots[0]!!.text)
        assertEquals("\u201Chelo\u201D", slots[0]!!.label)
        assertTrue(list.any { it.kind == SugKind.SPELL })
    }

    @Test fun noSpellNoiseForPrefixesOrUnrelatedWords() {
        val ctx = TextCtx()
        for (typed in listOf("applicat", "zorblax", "Hung")) {
            val dec = d.decide(typed, ctx)
            assertTrue("$typed không nên có ô giữ nguyên",
                spellEngine.forComposing(typed, dec, ctx).none { it.kind == SugKind.LITERAL })
        }
    }

    // ---- Chế độ tiếng Anh, sửa lỗi gõ Việt trên thanh gợi ý, sửa lại từ vừa gõ ----
    @Test fun englishModeDropsVietnameseCandidates() {
        val ctx = TextCtx()
        val withVi = spellEngine.forComposing("ban", d.decide("ban", ctx), ctx)
        assertTrue("Có biến thể Việt: ${withVi.map { it.text }}", withVi.any { it.lang == Lang.VI })
        val en = spellEngine.forComposing("ban", d.decide("ban", ctx, telex = false), ctx, 3, false)
        assertTrue(en.none { it.lang == Lang.VI })
        val next = spellEngine.forNext(TextCtx(listOf("tôi", "đang"), Lang.VI, false), 3, false)
        assertTrue(next.isNotEmpty() && next.all { d.classify(it.text) != Lang.VI })
        assertEquals(setOf("going", "happy", "working"),
            spellEngine.forNext(TextCtx(listOf("i", "am"), Lang.EN, false), 3, false).map { it.text }.toSet())
    }

    @Test fun vietnameseTypoGetsSpellSuggestionAndLiteral() {
        val ctx = TextCtx(prevLang = Lang.VI, start = false)
        val dec = d.decide("hocx", ctx)
        val list = spellEngine.forComposing("hocx", dec, ctx)
        assertTrue(list.any { it.kind == SugKind.SPELL && it.text == "học" })
        assertEquals(SugKind.LITERAL, SuggestionEngine.arrange(list)[0]!!.kind)
    }

    @Test fun retroSuggestionForOffToneWord() {
        val before = TextCtx(listOf("tôi"), Lang.VI, false)
        val r = spellEngine.retro(before, "cố")!!
        assertEquals("có", r.text)
        assertEquals(SugKind.RETRO, r.kind)
        assertEquals("\u21A9 có", r.label)
        assertNull(spellEngine.retro(before, "đang"))
        val next = spellEngine.forNext(TextCtx(listOf("tôi", "cố"), Lang.VI, false))
        val slots = SuggestionEngine.arrange(listOf(r) + next.take(2))
        assertEquals(r, slots[0])
        assertEquals(next[0].text, slots[1]!!.text)
    }
}
