package com.lamsa.agent.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class RoutineEngineToolTest {
    @Test fun resolvesArabicAndEnglishProfiles() {
        assertEquals(LamsaProfile.SLEEP, RoutineEngineTool.resolveProfile("نوم"))
        assertEquals(LamsaProfile.FOCUS, RoutineEngineTool.resolveProfile("تركيز"))
        assertEquals(LamsaProfile.GAMING, RoutineEngineTool.resolveProfile("ألعاب"))
        assertEquals(LamsaProfile.POWER_SAVER, RoutineEngineTool.resolveProfile("توفير طاقة"))
    }

    @Test fun parsesArabicAndEnglishAutomationRules() {
        val battery = RoutineEngineTool.parseRule("إذا وصلت البطارية إلى 15% فعّل توفير الطاقة")
        assertNotNull(battery)
        assertEquals("battery", battery?.triggerType)
        assertEquals("15%", battery?.triggerValue)

        val time = RoutineEngineTool.parseRule("At 23:00 enable sleep mode")
        assertNotNull(time)
        assertEquals("time", time?.triggerType)
        assertEquals("23:00", time?.triggerValue)
    }
}
