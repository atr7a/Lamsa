package com.phoneuse.i18n

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class LangArabicTest {
    @After fun restoreLanguage() {
        Lang.update(Locale.getDefault())
    }

    @Test fun selectsArabicAndLocalizesKnownLabels() {
        Lang.update(Locale.forLanguageTag("ar"))
        assertEquals("ar", Lang.tag)
        assertEquals("Arabic", Lang.name)
        assertEquals("الإعدادات", tr("Settings", "설정"))
        assertEquals("unknown phrase", tr("unknown phrase", "미지의 문구"))
    }

    @Test fun unsupportedLocalesFallBackToEnglish() {
        Lang.update(Locale.ENGLISH)
        assertEquals("Settings", tr("Settings", "설정"))
        Lang.update(Locale.KOREAN)
        assertEquals("en", Lang.tag)
        assertEquals("English", Lang.name)
        assertEquals("Settings", tr("Settings", "설정"))
    }
}
