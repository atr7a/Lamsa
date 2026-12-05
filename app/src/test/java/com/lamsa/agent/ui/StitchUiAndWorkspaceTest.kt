package com.lamsa.agent.ui

import com.lamsa.agent.ui.chat.StitchDrawerDestination
import com.lamsa.agent.ui.theme.StitchColors
import com.lamsa.agent.ui.theme.StitchMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchUiAndWorkspaceTest {
    @Test fun stitchThemeDefinesExactMinimalLightAndDarkPalettes() {
        assertEquals(0xFFF9F9FB.toInt(), StitchColors.LightBackground.value.shr(32).toInt())
        assertEquals(0xFF5C3BFE.toInt(), StitchColors.LightPrimary.value.shr(32).toInt())
        assertEquals(0xFF121212.toInt(), StitchColors.DarkBackground.value.shr(32).toInt())
        assertEquals(0xFF8C7BFF.toInt(), StitchColors.DarkPrimary.value.shr(32).toInt())
        assertTrue(StitchMotion.STANDARD_MS in 200..300)
    }

    @Test fun stitchDrawerIncludesProjectsMcpHubAndSettings() {
        val names = StitchDrawerDestination.entries.map { it.labelEn }
        assertTrue(names.contains("Projects"))
        assertTrue(names.contains("MCP Hub"))
        assertTrue(names.contains("Settings"))
    }
}
