package com.lamsa.agent.ui.usage

import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.usage.DayUsage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class UsageTextEnglishTest {
    private var savedArabic = false

    @Before fun english() {
        savedArabic = Lang.arabic
        Lang.arabic = false
    }

    @After fun restore() {
        Lang.arabic = savedArabic
    }

    @Test fun dayLabelsInEnglish() {
        val sunday = DayUsage(LocalDate.of(2026, 11, 1), emptyMap())
        assertEquals("Sun", UsageText.dayLabel(sunday, isToday = false))
        assertEquals("Today", UsageText.dayLabel(sunday, isToday = true))
    }
}
