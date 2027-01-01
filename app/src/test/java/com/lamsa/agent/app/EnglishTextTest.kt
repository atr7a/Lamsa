package com.lamsa.agent.app

import com.lamsa.agent.i18n.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class EnglishTextTest {
    private var savedArabic = false

    @Before
    fun english() {
        savedArabic = Lang.arabic
        Lang.arabic = false
    }

    @After
    fun restore() {
        Lang.arabic = savedArabic
    }

    @Test
    fun fallbackTextReadsInEnglish() {
        assertEquals("Task finished · Booked it", ReturnPolicy.fallbackText("Booked it"))
        assertEquals("Task ended without a text response", ReturnPolicy.fallbackText(null))
    }
}
