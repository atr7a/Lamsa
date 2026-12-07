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

    @Test fun parsesArabicIndicDigitsAndNaturalDailyTimePhrases() {
        val arabic = RoutineEngineTool.parseRule("كل يوم الساعة ٨:٣٠ مساءً فعّل وضع النوم")
        assertEquals("time", arabic?.triggerType)
        assertEquals("20:30", arabic?.triggerValue)

        val english = RoutineEngineTool.parseRule("Every day at 8 enable sleep mode")
        assertEquals("time", english?.triggerType)
        assertEquals("08:00", english?.triggerValue)
    }

    @Test fun rejectsOutOfRangeClockTimes() {
        assertEquals(null, RoutineEngineTool.parseRule("At 29:90 enable sleep mode"))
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
