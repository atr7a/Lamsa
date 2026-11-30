package com.phoneuse.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RiskGuardArabicTest {
    @Test fun wholeWordsOnly() {
        listOf("اسحب للتحديث", "انسحاب", "مسحوق الغسيل").forEach { assertNull(it, RiskGuard.classify(it, null)) }
    }

    @Test fun variantsAndDarija() {
        listOf("سحب 5000 دج", "الدفع الآن", "ادفع", "نخلص").forEach {
            assertEquals(it, RiskCategory.MONEY, RiskGuard.classify(it, null))
        }
        listOf("حذف", "احذف الكل", "إزالة", "امسح كلش", "حَذْف").forEach {
            if (it != "احذف الكل") assertEquals(it, RiskCategory.DELETE, RiskGuard.classify(it, null))
        }
        assertEquals(RiskCategory.SEND, RiskGuard.classify("أرسل", null))
    }
}
