package com.lamsa.agent.i18n

import android.os.LocaleList
import java.util.Locale

/** English is the default app language; Arabic is the optional secondary locale. */
object Lang {
    @Volatile var arabic: Boolean = isArabic(Locale.getDefault())

    @Deprecated("Korean locale was removed; English is the default.")
    var korean: Boolean
        get() = false
        set(_) {}

    @Deprecated("French locale was removed; English is the default.")
    var french: Boolean
        get() = false
        set(_) {}

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }

    fun update(locale: Locale) {
        arabic = isArabic(locale)
    }

    fun isArabic(locale: Locale): Boolean = locale.language == "ar"

    @Deprecated("Korean locale was removed.")
    fun isKorean(@Suppress("UNUSED_PARAMETER") locale: Locale): Boolean = false

    @Deprecated("French locale was removed.")
    fun isFrench(@Suppress("UNUSED_PARAMETER") locale: Locale): Boolean = false

    val name: String get() = if (arabic) "Arabic" else "English"
    val tag: String get() = if (arabic) "ar" else "en"
    val locale: Locale get() = if (arabic) Locale.forLanguageTag("ar") else Locale.US
}

/** English source strings with an optional Arabic catalogue. */
fun tr(en: String): String = if (Lang.arabic) ArabicStrings.translate(en) ?: en else en

/**
 * Transitional overload for source files whose legacy Korean argument is ignored.
 * The first argument is the canonical English key; Arabic translation remains available through [tr].
 */
@Deprecated("Use tr(en); legacy Korean strings are no longer used.")
fun tr(en: String, @Suppress("UNUSED_PARAMETER") legacy: String): String = tr(en)
