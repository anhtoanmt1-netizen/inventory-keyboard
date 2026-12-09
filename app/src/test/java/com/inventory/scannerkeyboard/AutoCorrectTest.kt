package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCorrectTest {
    private val lex = TestLex.lex

    /** [vi] = false mô phỏng chế độ gõ tiếng Anh (tắt nút VN): không áp Telex, không thêm dấu, không sửa lỗi gõ tiếng Việt. */
    private fun fix(
        raw: String, ctx: TextCtx = TextCtx(), user: UserModel? = null,
        typo: Boolean = true, accent: Boolean = true, vi: Boolean = true
    ): Correction? {
        val ac = AutoCorrectEngine({ lex }, { user })
        val dec = TestLex.detector.decide(raw, ctx, telex = vi)
        return ac.evaluate(dec.display, dec, ctx, typo, accent, raw, vi)
    }

    private fun inVi() = TextCtx(prevLang = Lang.VI, start = false)
    private fun before(vararg w: String) = TextCtx(w.toList(), Lang.VI, false)

    private fun mid() = TextCtx(prevLang = Lang.UNKNOWN, start = false)

    // ---- Mức 1: tự sửa ----
    @Test fun transpositionsAreCorrected() {
        for ((typed, right) in listOf(
            "teh" to "the", "adn" to "and", "taht" to "that", "hte" to "the", "recieve" to "receive",
            "settinsg" to "settings", "feedbakc" to "feedback", "cmoputer" to "computer"
        )) assertEquals("$typed → $right", right, fix(typed)?.corrected)
    }

    @Test fun neighborKeyMissingAndExtraLetterInLongWords() {
        assertEquals("meeting", fix("meetinf")?.corrected)          // phím f kề phím g
        assertEquals("application", fix("applicaton")?.corrected)   // thiếu một chữ ở giữa
        assertEquals("keyboard", fix("keybord")?.corrected)
        assertEquals("password", fix("pasword")?.corrected)
    }

    @Test fun missingAccentRestoredWhenThereIsOneReading() {
        assertEquals("đang", fix("dang")?.corrected)
        assertEquals("không", fix("khong")?.corrected)
        assertEquals("được", fix("duoc")?.corrected)
        assertEquals("người", fix("nguoi")?.corrected)
        assertEquals("Tôi", fix("Toi")?.corrected)                  // giữ chữ hoa đầu câu
    }

    @Test fun ambiguousAccentIsLeftAlone() {
        assertNull(fix("viet"))      // việt / viết
        assertNull(fix("di"))        // quá ngắn
    }

    @Test fun togglesTurnEachKindOff() {
        assertNull(fix("teh", typo = false))
        assertNull(fix("dang", accent = false))
        assertNotNull(fix("teh", accent = false))
        assertNotNull(fix("dang", typo = false))
    }

    // ---- Mức 3: không bao giờ tự ý sửa ----
    @Test fun knownAndProtectedWordsNeverChange() {
        for (w in listOf(
            "zorblax", "backend", "kubernetes", "iphone", "meetings", "friends", "softwares", "form", "fork", "tent",
            "cart", "bard", "clock", "brown", "charm", "umbrella", "violin", "walnut"
        )) assertNull("$w phải giữ nguyên", fix(w))
        assertNull(fix("Hung", TextCtx(listOf("tôi", "là"), Lang.VI, false)))   // tên riêng giữa câu
        assertNull(fix("NASA"))                                                  // chữ viết tắt
        assertNull(fix("API"))
        assertNull(fix("abc123"))                                                // có số
    }

    @Test fun lexiconWordsAreNeverCorrected() {
        val ac = AutoCorrectEngine({ lex }, { null })
        for (w in lex.vi + lex.en) {
            if (w.any { !it.isLetter() }) continue
            val dec = Decision(w, TestLex.detector.classify(w), false)
            assertNull("$w có trong từ điển", ac.evaluate(w, dec, mid(), true, true))
        }
    }

    @Test fun fewFalsePositivesOnWordsOutsideTheDictionary() {
        val words = (
            "bored chart dairy elbow fierce glove humble ivory jelly kettle ladder magnet napkin orchard parrot quilt saddle " +
                "planet signal helmet pillow ribbon bucket carpet donkey engine farmer gadget hammer insect jacket kitten lemon " +
                "marble needle oyster pepper rocket spider turtle useful vector wallet zipper anchor basket candle desert eagle " +
                "garlic hunter jungle kernel lizard mirror nephew pirate quartet sailor tomato uncle vessel wizard artist banker " +
                "camera driver editor guitar hockey indoor jogging kidney tunnel unique vision winner younger zebra freedom " +
                "friendly healthy colours neighbour programme analyse organise realise travelling cancelled labelled modelling"
            ).split(' ')
        val changed = words.filter { fix(it, mid()) != null }
        assertTrue("Sửa nhầm: $changed", changed.isEmpty())
    }

    // ---- Từ điển cá nhân và học ----
    @Test fun personalDictionaryProtectsWords() {
        val u = UserModel()
        assertEquals("the", fix("teh", user = u)?.corrected)
        u.addExplicit("teh")
        assertNull(fix("teh", user = u))
    }

    @Test fun wordsTypedOftenBecomeFamiliar() {
        val u = UserModel()
        assertEquals("the", fix("teh", user = u)?.corrected)
        repeat(3) { u.learn("teh", null, null, false, false) }
        assertNull(fix("teh", user = u))
    }

    @Test fun undoneCorrectionIsNeverRepeated() {
        val u = UserModel()
        assertEquals("the", fix("teh", user = u)?.corrected)
        u.reject("teh")
        assertNull(fix("teh", user = u))
    }

    // ---- Mức 2: gợi ý chính tả ----
    @Test fun spellCandidatesForTheBar() {
        val ac = AutoCorrectEngine({ lex }, { null })
        val c = ac.spellCandidates("helo", TextCtx(), 3).map { it.word }
        assertTrue("Có hello hoặc help: $c", c.contains("hello") || c.contains("help"))
        assertTrue(ac.spellCandidates("zorblax", TextCtx(), 3).isEmpty())
    }

    @Test fun editKindsAndKeyboardNeighbors() {
        assertEquals(FixKind.TRANSPOSE, AutoCorrectEngine.editKind("teh", "the")!!.first)
        assertEquals(0, AutoCorrectEngine.editKind("hte", "the")!!.second)
        assertEquals(FixKind.NEIGHBOR, AutoCorrectEngine.editKind("meetinf", "meeting")!!.first)
        assertEquals(FixKind.MISSING, AutoCorrectEngine.editKind("applicaton", "application")!!.first)
        assertEquals(FixKind.EXTRA, AutoCorrectEngine.editKind("softwaree", "software")!!.first)
        assertEquals(FixKind.SUBST, AutoCorrectEngine.editKind("helo", "held")!!.first)
        assertNull(AutoCorrectEngine.editKind("abc", "xyz"))
        assertTrue(AutoCorrectEngine.neighbor('g', 'f'))
        assertTrue(AutoCorrectEngine.neighbor('a', 's'))
        assertFalse(AutoCorrectEngine.neighbor('g', 'p'))
        assertFalse(AutoCorrectEngine.neighbor('q', 'p'))
    }

    // ---- Hoàn tác ----
    @Test fun undoRestoresWhatTheUserTyped() {
        val u = AutoCorrectUndo()
        assertFalse(u.canUndo("the "))
        u.remember("teh", "the", " ")
        assertTrue(u.canUndo("the "))
        assertFalse(u.canUndo("lathe "))
        assertFalse(u.canUndo(null))
        assertEquals(4, u.deleteCount())
        assertEquals("teh ", u.restoreText())
        u.clear()
        assertNull(u.pending)
        assertFalse(u.canUndo("the "))
    }

    @Test fun undoKeepsPunctuationAndSpacing() {
        val u = AutoCorrectUndo()
        u.remember("dang", "đang", ",")
        assertTrue(u.canUndo("đang,"))
        assertEquals("dang,", u.restoreText())
        assertEquals(5, u.deleteCount())
    }

    // ---- Sửa lỗi gõ tiếng Việt: chỉ khi chuỗi gõ KHÔNG thể là âm tiết hợp lệ ----
    @Test fun vietnameseToneVersusStopCoda() {
        // dấu huyền / hỏi / ngã không đi với phụ âm cuối c: gõ nhầm dấu của "học"
        for (raw in listOf("hocx", "hocf", "hocr")) assertEquals(raw, "học", fix(raw, inVi())?.corrected)
    }

    @Test fun vietnameseMissingMarkAndExtraLetter() {
        assertEquals("biết", fix("biets")?.corrected)             // thiếu phím mũ (biét); có phím Telex nên đủ dấu hiệu tiếng Việt
        assertEquals("được", fix("duocj")?.corrected)
        assertEquals("được", fix("dduoc", inVi())?.corrected)
        assertEquals("không", fix("khongg", inVi())?.corrected)   // thừa một chữ
        assertEquals("tiếng", fix("tienng", inVi())?.corrected)
    }

    @Test fun ambiguousVietnameseTyposAreLeftAlone() {
        for (raw in listOf("thatf", "vieetr", "ddatf")) assertNull(raw, fix(raw, inVi()))   // hai cách sửa ngang nhau
    }

    @Test fun vietnameseFixNeedsVietnameseSignals() {
        assertNull(fix("khongg"))    // không có phím Telex và từ đứng trước chưa phải tiếng Việt
    }

    @Test fun validVietnameseAndEnglishWordsAreNeverTouchedInVietnameseContext() {
        val badVi = lex.vi.filter { w ->
            VnSyllable.isValid(w) && TelexEngine.compose(TestLex.toTelex(w)) == w && fix(TestLex.toTelex(w), inVi()) != null
        }
        assertTrue("Từ Việt hợp lệ bị sửa: $badVi", badVi.isEmpty())
        val badEn = lex.en.filter { w -> w.all { it.isLetter() } && fix(w, inVi()) != null }
        assertTrue("Từ Anh bị sửa trong ngữ cảnh Việt: $badEn", badEn.isEmpty())
    }

    // ---- Chế độ gõ tiếng Anh (tắt nút VN) ----
    @Test fun englishModeSkipsVietnameseFixesButKeepsTypoFixes() {
        assertNull(fix("hocx", inVi(), vi = false))
        assertNull(fix("dang", vi = false))                       // không tự thêm dấu
        assertEquals("the", fix("teh", vi = false)?.corrected)
        assertEquals("receive", fix("recieve", vi = false)?.corrected)
    }

    // ---- Dấu thanh hợp lệ nhưng không hợp ngữ cảnh (tối / tồi) ----
    @Test fun toneAlternativeFromContext() {
        val ac = AutoCorrectEngine({ lex }, { null })
        assertEquals("có", ac.toneAlternative("cố", before("tôi"), false))
        assertEquals("muốn", ac.toneAlternative("muộn", before("tôi"), false))
        assertEquals("bạn", ac.toneAlternative("bận", before("nhà"), false))
        assertNull(ac.toneAlternative("đang", before("tôi"), false))        // đúng ngữ cảnh
        assertNull(ac.toneAlternative("zzz", before("tôi"), false))         // không phải từ Việt
        assertEquals("đang", ac.toneAlternative("đắng", before("tôi"), true))
    }

    @Test fun strongModeUsedForAutoFixIsStricter() {
        val ac = AutoCorrectEngine({ lex }, { null })
        assertEquals("có", ac.toneAlternative("cố", before("tôi"), false))   // gợi ý: "có" ở hạng 3 là đủ
        assertNull(ac.toneAlternative("cố", before("tôi"), true))            // tự sửa: chưa đủ mạnh
        assertNull(AutoCorrectEngine({ lex }, { null }).evaluateTone("cố", Decision("cố", Lang.VI, true), before("tôi")))
    }

    @Test fun learnedHabitIsEvidenceForAutoTone() {
        val u = UserModel()
        repeat(4) { u.learn("tối", "trời", null, false, true) }
        val ac = AutoCorrectEngine({ lex }, { u })
        val b = before("trời")
        val dec = Decision("tới", Lang.VI, true)
        assertEquals("tối", ac.toneAlternative("tới", b, true))
        assertEquals("tối", ac.evaluateTone("tới", dec, b)?.corrected)
        assertNull(AutoCorrectEngine({ lex }, { null }).evaluateTone("tới", dec, b))   // chưa có bằng chứng thì không tự sửa
    }

    @Test fun toneFixNeverTouchesProperNounsOrAbbreviations() {
        val ac = AutoCorrectEngine({ lex }, { null })
        assertNull(ac.evaluateTone("Cố", Decision("Cố", Lang.VI, true), before("tôi")))   // viết hoa giữa câu = tên riêng
    }
}
