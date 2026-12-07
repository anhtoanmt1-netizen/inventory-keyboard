package com.inventory.scannerkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VnSyllableTest {
    @Test fun validSyllablesAndPrefixes() {
        for (w in listOf("việt", "tôi", "chào", "nghiêng", "quyền", "gì", "giữ", "người", "thủy", "khỏe", "đang", "nguyễn", "ngh", "q", "th", "tr")) {
            assertTrue("$w phải hợp lệ", VnSyllable.isValid(w))
        }
    }

    @Test fun englishLookingStringsAreRejected() {
        // Các chuỗi mà Telex tạo ra khi gõ từ tiếng Anh: không thể là tiếng Việt
        for (w in listOf("settíng", "sơtảe", "hocj", "thánk", "sờt", "gôd", "bôk", "les", "ass", "hello", "software")) {
            assertFalse("$w không được hợp lệ", VnSyllable.isValid(w))
        }
    }

    @Test fun stopCodasOnlyTakeAcuteOrDotBelow() {
        assertTrue(VnSyllable.isValid("tát"))
        assertTrue(VnSyllable.isValid("tạt"))
        assertFalse(VnSyllable.isValid("tàt"))
        assertFalse(VnSyllable.isValid("tãt"))
    }

    @Test fun foldRemovesMarks() {
        assertEquals("toi", VnText.fold("Tối"))
        assertEquals("dang", VnText.fold("đang"))
        assertEquals("nguyen", VnText.fold("Nguyễn"))
    }
}
