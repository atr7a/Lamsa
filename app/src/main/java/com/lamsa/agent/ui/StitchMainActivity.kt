package com.lamsa.agent.ui

import android.os.Bundle
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lamsa.agent.app.StitchPreferencesStore
import com.lamsa.agent.ui.chat.StitchPocketOsScreen
import com.lamsa.agent.ui.theme.LamsaStitchTheme

/**
 * Single Official Launcher Activity for Lamsa Pocket OS (Google Stitch Minimalist UI).
 * Persists Dark/Light theme, Flow/Ask mode, API keys, SAF Workspace, and Long-Term Memory
 * directly without bouncing into legacy onboarding or old screens.
 */
class StitchMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefsStore = StitchPreferencesStore(this)
        setContent {
            var dark by remember { mutableStateOf(prefsStore.load().darkTheme) }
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
                    prefsStore = prefsStore,
                    darkTheme = dark,
                    onToggleDarkTheme = { next ->
                        dark = next
                        prefsStore.saveDarkTheme(next)
                    },
                )
            }
        }
    }
}
