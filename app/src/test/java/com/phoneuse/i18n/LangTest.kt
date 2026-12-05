package com.phoneuse.i18n

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    private val before = Lang.korean
    private val beforeFrench = Lang.french
    private val beforeArabic = Lang.arabic

    @After fun restore() {
        Lang.korean = before
        Lang.french = beforeFrench
        Lang.arabic = beforeArabic
    }

    @Test fun testsRunInKorean() {
        assertTrue(Lang.korean)
        assertEquals("검색", tr("Search", "검색"))
    }

    @Test fun anyOtherLanguageIsEnglish() {
        assertTrue(Lang.isKorean(Locale.KOREA))
        assertFalse(Lang.isKorean(Locale.US))
        assertFalse(Lang.isKorean(Locale.JAPAN))
        Lang.korean = false
        assertEquals("Search", tr("Search", "검색"))
        assertEquals("en", Lang.tag)
    }

    @Test fun nameFollowsLanguage() {
        Lang.korean = false
        Lang.french = false
        Lang.arabic = false
        assertEquals("English", Lang.name)
        Lang.korean = true
        assertEquals("Korean", Lang.name)
    }

    @Test fun frenchLocaleIsRecognizedAndTranslated() {
        assertTrue(Lang.isFrench(Locale.FRANCE))
        Lang.korean = false
        Lang.arabic = false
        Lang.french = true
        assertEquals("French", Lang.name)
        assertEquals("fr", Lang.tag)
        assertEquals("Autonomie et outils", tr("Autonomy and tools", "자율성 및 도구"))
    }
}
