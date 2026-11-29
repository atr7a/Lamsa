package com.phoneuse.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    @Test fun unsupportedLocalesFallBackToEnglish() {
        Lang.update(Locale.KOREA)
        assertFalse(Lang.arabic)
        assertEquals("English", Lang.name)
        assertEquals("en", Lang.tag)
        assertEquals("Search", tr("Search", "검색"))
    }

    @Test fun arabicLocaleUsesArabicAndRtlLanguageTag() {
        Lang.update(Locale.forLanguageTag("ar-DZ"))
        assertTrue(Lang.arabic)
        assertEquals("Arabic", Lang.name)
        assertEquals("ar", Lang.tag)
    }

    @Test fun englishLocaleUsesEnglish() {
        Lang.update(Locale.US)
        assertFalse(Lang.arabic)
        assertEquals("English", Lang.name)
        assertEquals("Search", tr("Search", "검색"))
    }
}
