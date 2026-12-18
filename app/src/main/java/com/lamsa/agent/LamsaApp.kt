package com.lamsa.agent

import android.app.Application
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.Lang
import org.osmdroid.config.Configuration
import java.io.File

class LamsaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.loadPersistedLocale(this)
        updateLanguage(resources.configuration)
        // OSM tile policy: identify the app; keep tiles in the cache dir (no storage permission needed).
        Configuration.getInstance().apply {
            userAgentValue = "Lamsa/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        AppGraph.init(this)
        com.lamsa.agent.understand.UnderstandScheduler.ensureSweep(this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLanguage(newConfig)
    }

    /** A per-app language (Android 13+) wins: a configuration change can carry the system's languages instead. */
    private fun updateLanguage(config: android.content.res.Configuration) {
        val perApp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            getSystemService(android.app.LocaleManager::class.java).applicationLocales
        } else {
            android.os.LocaleList.getEmptyLocaleList()
        }
        Lang.update(if (perApp.isEmpty) config.locales else perApp)
        com.lamsa.agent.i18n.Region.update(android.content.res.Resources.getSystem().configuration.locales)
    }
}
