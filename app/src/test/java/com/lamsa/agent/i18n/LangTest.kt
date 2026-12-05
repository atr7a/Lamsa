package com.lamsa.agent.i18n

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    private val original = Lang.arabic

    @After fun restore() {
        Lang.arabic = original
    }

    @Test fun englishIsTheDefaultAndFallback() {
        Lang.update(Locale.US)
        assertFalse(Lang.arabic)
        assertEquals("English", Lang.name)
        assertEquals("en", Lang.tag)
        assertEquals("Back", tr("Back"))
    }

    @Test fun arabicIsOptionalAndUsesRtlLocale() {
        Lang.update(Locale.forLanguageTag("ar-DZ"))
        assertTrue(Lang.arabic)
        assertEquals("Arabic", Lang.name)
        assertEquals("ar", Lang.tag)
        assertEquals("رجوع", tr("Back"))
    }
}
