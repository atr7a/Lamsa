package com.lamsa.agent.understand

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgmentCheckTest {
    @Test
    fun recognizesEnglishAndArabicMagnitudeSuffixes() {
        assertTrue(JudgmentCheck.amountAppears(1_500_000, "KRW", "1.5 million"))
        assertTrue(JudgmentCheck.amountAppears(1_000, "KRW", "1 ألف"))
        assertFalse(JudgmentCheck.amountAppears(1_000, "KRW", "1.5 million"))
    }
}
