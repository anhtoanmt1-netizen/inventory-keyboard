package com.inventory.scannerkeyboard

import android.text.InputType

/**
 * Khi nào được phép học từ người dùng gõ. Không học trong: ô mật khẩu, email, đường dẫn (URL), ô số / điện thoại /
 * ngày giờ, và ô nhập yêu cầu không cá nhân hóa (ví dụ tab ẩn danh của trình duyệt).
 */
object LearningPolicy {
    /** EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING (API 26), dùng hằng số để không phụ thuộc mức API. */
    private const val IME_FLAG_NO_PERSONALIZED_LEARNING = 0x1000000

    fun allowed(inputType: Int, imeOptions: Int): Boolean {
        if (imeOptions and IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return false
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI -> false
            else -> true
        }
    }
}
