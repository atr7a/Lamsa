package com.lamsa.agent.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.ThemeMode
import com.lamsa.agent.ui.chat.StitchPocketOsScreen
import com.lamsa.agent.ui.theme.LamsaStitchTheme

/**
 * Primary Launcher Activity for Lamsa Pocket OS (Google Stitch Minimalist UI).
 * Opens directly into Dark Charcoal/Violet (#121212 / #8C7BFF) unless Light mode is explicitly set,
 * while preserving 1-tap access to [MainActivity] for Classic Agent Settings, API Keys, and Connectors.
 */
class StitchMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val loadedTheme by AppGraph.themeMode.collectAsState()
            val dark = loadedTheme != ThemeMode.LIGHT
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            LamsaStitchTheme(darkTheme = dark) {
                StitchPocketOsScreen(
                    onOpenClassicSettings = {
                        startActivity(Intent(this@StitchMainActivity, MainActivity::class.java))
                    },
                )
            }
        }
    }
}
