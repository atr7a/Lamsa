package com.lamsa.agent.i18n

import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    private val original = Lang.arabic
    private val originalFollowSystem = Lang.followSystem

    @Before fun followSystemForLocaleTests() {
        Lang.followSystem = true
    }

    @After fun restore() {
        Lang.arabic = original
        Lang.followSystem = originalFollowSystem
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

    @Test fun translatedLegacyFallbackIsUsedOnlyWhenItContainsArabic() {
        Lang.update(Locale.forLanguageTag("ar"))
        assertEquals("إجراء غير مترجم", tr("Uncatalogued action", "إجراء غير مترجم"))
        assertEquals("Uncatalogued action", tr("Uncatalogued action"))
        assertEquals("رجوع", tr("Back", "عودة"))
    }

    @Test fun manualLanguageChoiceSurvivesSystemLocaleChanges() {
        Lang.followSystem = false
        Lang.arabic = false

        Lang.update(Locale.forLanguageTag("ar"))

        assertFalse(Lang.arabic)
    }
}
