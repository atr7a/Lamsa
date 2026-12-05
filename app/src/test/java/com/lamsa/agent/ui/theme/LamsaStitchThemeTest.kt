package com.lamsa.agent.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.lamsa.agent.ui.chat.StitchDrawerDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LamsaStitchThemeTest {

    @Test
    fun lightAndDarkPalettesMatchStitchSpecification() {
        assertEquals(Color(0xFFF9F9FB), LamsaStitchPalette.LightBackground)
        assertEquals(Color(0xFFFFFFFF), LamsaStitchPalette.LightSurface)
        assertEquals(Color(0xFF5C3BFE), LamsaStitchPalette.LightPrimary)
        assertEquals(Color(0xFF1A1A1A), LamsaStitchPalette.LightText)

        assertEquals(Color(0xFF121212), LamsaStitchPalette.DarkBackground)
        assertEquals(Color(0xFF1E1E1E), LamsaStitchPalette.DarkSurface)
        assertEquals(Color(0xFF8C7BFF), LamsaStitchPalette.DarkPrimary)
        assertEquals(Color(0xFFF5F5F5), LamsaStitchPalette.DarkText)
    }

    @Test
    fun typographyUsesMonospaceForCodeAndSubtleMotionTiming() {
        assertEquals(FontFamily.Monospace, LamsaStitchTypography.codeTextStyle.fontFamily)
        assertTrue(LamsaStitchPalette.MOTION_DURATION_MS in 200..300)
    }

    @Test
    fun drawerExposesProjectsMcpHubAndSettings() {
        val ids = StitchDrawerDestination.entries.map { it.id }
        assertEquals(listOf("projects", "mcp_hub", "settings"), ids)
    }
}
