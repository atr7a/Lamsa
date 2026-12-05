package com.lamsa.agent.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LamsaRiskGuardTest {
    @Test fun classifiesEnglishAndArabicRiskyActions() {
        assertEquals(RiskCategory.MONEY, RiskGuard.classify("Pay now", "com.example.app"))
        assertEquals(RiskCategory.MONEY, RiskGuard.classify("تأكيد الدفع", "com.example.app"))
        assertEquals(RiskCategory.SECURITY, RiskGuard.classify("Sign in", null))
        assertEquals(RiskCategory.SECURITY, RiskGuard.classify("كلمة المرور", null))
        assertEquals(RiskCategory.SECURITY, RiskGuard.classify("Allow", "com.google.android.permissioncontroller"))
        assertNull(RiskGuard.classify("Export", null))
    }
}
