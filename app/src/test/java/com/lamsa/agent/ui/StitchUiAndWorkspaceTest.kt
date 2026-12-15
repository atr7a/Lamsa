package com.lamsa.agent.ui

import androidx.compose.ui.graphics.toArgb
import com.lamsa.agent.ui.chat.StitchDrawerDestination
import com.lamsa.agent.ui.theme.StitchColors
import com.lamsa.agent.ui.theme.StitchMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchUiAndWorkspaceTest {
    @Test
    fun stitchThemeDefinesExactMinimalLightAndDarkPalettes() {
        assertEquals(0xFFF8FBFF.toInt(), StitchColors.LightBackground.toArgb())
        assertEquals(0xFF0284C7.toInt(), StitchColors.LightPrimary.toArgb())
        assertEquals(0xFF121212.toInt(), StitchColors.DarkBackground.toArgb())
        assertEquals(0xFF8C7BFF.toInt(), StitchColors.DarkPrimary.toArgb())
        assertTrue(StitchMotion.STANDARD_MS in 200..300)
    }

    @Test
    fun stitchDrawerIncludesProjectsMcpHubAndSettings() {
        val names = StitchDrawerDestination.entries.map { it.labelEn }
        assertTrue(names.contains("Projects"))
        assertTrue(names.contains("MCP Hub"))
        assertTrue(names.contains("Settings"))
    }
}
