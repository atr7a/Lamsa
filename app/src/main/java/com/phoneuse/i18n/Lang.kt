package com.phoneuse.i18n

import android.os.LocaleList
import java.util.Locale

/** App language follows the selected per-app locale, then the device locale. */
object Lang {
    // Mutable for legacy language toggles in UI helpers and JVM tests; app locale updates both together.
    @Volatile var korean: Boolean = isKorean(Locale.getDefault())
    @Volatile var arabic: Boolean = isArabic(Locale.getDefault())
    @Volatile var french: Boolean = isFrench(Locale.getDefault())

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }

    /** Pure locale overload keeps language-policy tests independent of Android framework stubs. */
    fun update(locale: Locale) {
        korean = isKorean(locale)
        arabic = isArabic(locale)
        french = isFrench(locale)
    }

    fun isKorean(locale: Locale): Boolean = locale.language == "ko"
    fun isArabic(locale: Locale): Boolean = locale.language == "ar"
    fun isFrench(locale: Locale): Boolean = locale.language == "fr"

    val name: String get() = when { arabic -> "Arabic"; french -> "French"; korean -> "Korean"; else -> "English" }
    val tag: String get() = when { arabic -> "ar"; french -> "fr"; korean -> "ko"; else -> "en" }
    val locale: Locale get() = Locale.forLanguageTag(tag)
}

/** English/Korean source strings with an Arabic catalog; untranslated entries deliberately fall back to English. */
fun tr(en: String, ko: String): String = when {
    Lang.arabic -> ArabicStrings.translate(en) ?: en
    Lang.french -> FrenchStrings.translate(en) ?: en
    Lang.korean -> ko
    else -> en
}
