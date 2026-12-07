package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCorrectTest {
    private val lex = TestLex.lex

    private fun fix(raw: String, ctx: TextCtx = TextCtx(), user: UserModel? = null, typo: Boolean = true, accent: Boolean = true): Correction? {
        val ac = AutoCorrectEngine({ lex }, { user })
        val dec = TestLex.detector.decide(raw, ctx)
        return ac.evaluate(dec.display, dec, ctx, typo, accent)
    }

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
}
