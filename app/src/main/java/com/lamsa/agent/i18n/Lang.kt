package com.lamsa.agent.i18n

import android.content.Context
import android.os.LocaleList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** English is the default app language; Arabic is the optional secondary UI locale (AR | EN). */
object Lang {
    private const val PREFS = "lamsa_ui_locale_prefs"
    private const val KEY_LOCALE = "ui_locale"

    var arabic: Boolean by mutableStateOf(isArabic(Locale.getDefault()))

    /** True while no in-app override is set and the UI follows the system locale. */
    var followSystem: Boolean by mutableStateOf(true)

    @Deprecated("Korean locale was removed; English is the default.")
    var korean: Boolean
        get() = false
        set(_) {}

    @Deprecated("French locale was removed; English is the default.")
    var french: Boolean
        get() = false
        set(_) {}

    fun loadPersistedLocale(context: Context) {
        val saved = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LOCALE, null)
        when (saved) {
            "ar" -> {
                arabic = true
                followSystem = false
            }
            "en" -> {
                arabic = false
                followSystem = false
            }
            else -> {
                followSystem = true
                arabic = isArabic(Locale.getDefault())
            }
        }
    }

    /** Switches ONLY Lamsa's in-app UI language immediately and persists it without touching phone locale. */
    fun setUiLanguage(context: Context, useArabic: Boolean) {
        arabic = useArabic
        followSystem = false
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCALE, if (useArabic) "ar" else "en")
            .apply()
    }

    /** Clears the in-app override: the UI follows the system locale (falling back to English). */
    fun setFollowSystem(context: Context) {
        followSystem = true
        arabic = isArabic(Locale.getDefault())
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOCALE, "system")
            .apply()
    }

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

@Deprecated("Use tr(en); legacy Korean strings are no longer used.")
fun tr(en: String, @Suppress("UNUSED_PARAMETER") legacy: String): String = tr(en)
