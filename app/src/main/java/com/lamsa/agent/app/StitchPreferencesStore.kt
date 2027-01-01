package com.lamsa.agent.app

import android.content.Context
import android.content.SharedPreferences
import com.lamsa.agent.core.SovereignExecutionMode

/**
 * Persistent settings store for Lamsa Stitch UI backed by SharedPreferences.
 * Persists Flow/Plan/Ask mode, Dark/Light theme, selected SAF workspace, and custom API settings
 * reliably across app restarts.
 */
data class StitchPersistedSettings(
    val executionMode: SovereignExecutionMode = SovereignExecutionMode.FLOW,
    val darkTheme: Boolean = true,
    val activeProjectName: String = "Lamsa",
    val activeProjectUri: String = "",
    val customBaseUrl: String = "",
    val customApiKey: String = "",
    val customModelId: String = "",
)

class StitchPreferencesStore(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun load(): StitchPersistedSettings {
        val modeName = prefs.getString(KEY_MODE, SovereignExecutionMode.FLOW.name)
        val mode = SovereignExecutionMode.entries.firstOrNull { it.name == modeName }
            ?: SovereignExecutionMode.FLOW
        return StitchPersistedSettings(
            executionMode = mode,
            darkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
            activeProjectName = prefs.getString(KEY_PROJECT_NAME, "Lamsa") ?: "Lamsa",
            activeProjectUri = prefs.getString(KEY_PROJECT_URI, "") ?: "",
            customBaseUrl = prefs.getString(KEY_BASE_URL, "") ?: "",
            customApiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            customModelId = prefs.getString(KEY_MODEL_ID, "") ?: "",
        )
    }

    fun saveExecutionMode(mode: SovereignExecutionMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
    }

    fun saveDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
    }

    fun saveWorkspace(name: String, uri: String) {
        prefs.edit()
            .putString(KEY_PROJECT_NAME, name)
            .putString(KEY_PROJECT_URI, uri)
            .apply()
    }

    fun saveApiConfig(baseUrl: String, apiKey: String, modelId: String) {
        prefs.edit()
            .putString(KEY_BASE_URL, baseUrl.trim())
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_MODEL_ID, modelId.trim())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "lamsa_stitch_prefs_v1"
        private const val KEY_MODE = "execution_mode"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_PROJECT_NAME = "project_name"
        private const val KEY_PROJECT_URI = "project_uri"
        private const val KEY_BASE_URL = "custom_base_url"
        private const val KEY_API_KEY = "custom_api_key"
        private const val KEY_MODEL_ID = "custom_model_id"
    }
}
