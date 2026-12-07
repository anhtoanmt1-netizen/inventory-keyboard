package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionTest {
    private fun manager() = CompositionManager(TestLex.detector)

    private fun typeAll(m: CompositionManager, keys: String): List<String> =
        keys.map { m.push(it).display }

    @Test fun rawAndDisplayStaySeparate() {
        val m = manager()
        val shown = typeAll(m, "Tooi")
        // "Too" tạm giữ nguyên vì "too" cũng là từ tiếng Anh; đến phím "i" thì đủ căn cứ để thành "Tôi"
        assertEquals(listOf("T", "To", "Too", "Tôi"), shown)
        assertEquals("Tooi", m.raw)
        assertEquals("Tôi", m.decision.display)
    }

    @Test fun backspaceRecomputesFromRawKeys() {
        val m = manager()
        typeAll(m, "Vieetj")
        assertEquals("Việt", m.decision.display)
        assertEquals("Viêt", m.backspace()!!.display)
        assertEquals("Viê", m.backspace()!!.display)
        assertEquals("Vie", m.backspace()!!.display)
        assertEquals("Vi", m.backspace()!!.display)
        assertEquals("V", m.backspace()!!.display)
        val last = m.backspace()
        assertEquals("", last!!.display)
        assertTrue(m.isEmpty)
        assertNull(m.backspace())
    }

    @Test fun toneCanChangeWhileWordIsOpen() {
        val m = manager()
        typeAll(m, "toois")
        assertEquals("tối", m.decision.display)
        m.push('f')
        assertEquals("tồi", m.decision.display)
    }

    @Test fun englishWordsAreKeptWhileTyping() {
        for (w in listOf("settings", "software", "keyboard", "application", "gaming", "office")) {
            val m = manager()
            typeAll(m, w)
            assertEquals(w, m.decision.display)
            assertFalse(m.decision.converted)
        }
    }

    @Test fun resetClearsEverything() {
        val m = manager()
        typeAll(m, "Tooi")
        m.reset()
        assertTrue(m.isEmpty)
        assertEquals("", m.decision.display)
        assertEquals("", m.raw)
    }

    @Test fun contextTrackerParsesWordsAndSentenceStart() {
        val t = ContextTracker(TestLex.detector)
        t.setFromText("Tôi đang ")
        var c = t.current()
        assertEquals(listOf("tôi", "đang"), c.prev)
        assertEquals(Lang.VI, c.prevLang)
        assertFalse(c.start)
        assertTrue(t.atWordBoundary())

        t.setFromText("Hello. How are ")
        c = t.current()
        assertEquals(listOf("how", "are"), c.prev)
        assertEquals(Lang.EN, c.prevLang)

        t.setFromText("Xin chào.")
        c = t.current()
        assertTrue(c.start)
        assertTrue(c.prev.isEmpty())

        t.setFromText("")
        assertTrue(t.current().start)
        t.setFromText("Hello world")
        assertFalse(t.atWordBoundary())
    }

    @Test fun contextTrackerAppendAndStale() {
        val t = ContextTracker(TestLex.detector)
        assertTrue(t.stale)
        t.setFromText("Tôi ")
        assertFalse(t.stale)
        t.append("đang ")
        assertEquals(listOf("tôi", "đang"), t.current().prev)
        t.markStale()
        assertTrue(t.stale)
        t.reset()
        assertTrue(t.current().start)
    }
}
