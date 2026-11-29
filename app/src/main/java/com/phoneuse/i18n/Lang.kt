package com.phoneuse.i18n

import android.os.LocaleList
import java.util.Locale

/** Lamsa UI is intentionally limited to Arabic (RTL) and English (LTR). */
object Lang {
    @Volatile var arabic: Boolean = isArabic(Locale.getDefault())
        private set

    /** Source-compatibility flag for older tests only; never used to select user-facing language. */
    @Deprecated("Lamsa UI supports Arabic and English only")
    @Volatile var korean: Boolean = false

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }

    /** Pure locale overload keeps language-policy tests independent of Android framework stubs. */
    fun update(locale: Locale) {
        arabic = isArabic(locale)
        korean = false
    }

    fun isArabic(locale: Locale): Boolean = locale.language == "ar"

    val name: String get() = if (arabic) "Arabic" else "English"
    val tag: String get() = if (arabic) "ar" else "en"
    val locale: Locale get() = Locale.forLanguageTag(tag)
}

/** Legacy second arguments remain in older call sites but are never shown: only Arabic and English are supported. */
fun tr(en: String, legacyKo: String): String = when {
    Lang.arabic -> ArabicStrings.translate(en) ?: en
    // Deprecated compatibility path is only used by legacy JVM tests. Lang.update never enables Korean in the app.
    Lang.korean -> legacyKo
    else -> en
}
