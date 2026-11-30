package com.phoneuse.ui.usage

import com.phoneuse.usage.DayUsage
import com.phoneuse.usage.RequestKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class UsageTextTest {
    @Test fun dayLabels() {
        com.phoneuse.i18n.Lang.update(Locale.ENGLISH)
        val sunday = DayUsage(LocalDate.of(2026, 11, 1), emptyMap())
        assertEquals("Sun", UsageText.dayLabel(sunday, isToday = false))
        assertEquals("Today", UsageText.dayLabel(sunday, isToday = true))
    }

    @Test fun shares() {
        val shares = UsageText.shares(mapOf(RequestKind.DEVICE to 1, RequestKind.CHAT to 1, RequestKind.SEARCH to 1))
        assertEquals(100, shares.values.sum())
        assertEquals(emptyMap<RequestKind, Int>(), UsageText.shares(emptyMap()))
    }
}
