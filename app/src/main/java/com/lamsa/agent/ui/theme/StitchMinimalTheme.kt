package com.lamsa.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Google Stitch-inspired minimalist color & motion tokens for Lamsa Pocket OS.
 */
object StitchColors {
    // Light Mode
    val LightBackground = Color(0xFFF9F9FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightPrimary = Color(0xFF5C3BFE)
    val LightText = Color(0xFF1A1A1A)
    val LightSubtleText = Color(0xFF5E6270)
    val LightBorder = Color(0xFFE6E6EE)

    // Dark Mode
    val DarkBackground = Color(0xFF121212)
    val DarkSurface = Color(0xFF1E1E1E)
    val DarkPrimary = Color(0xFF8C7BFF)
    val DarkText = Color(0xFFF5F5F5)
    val DarkSubtleText = Color(0xFFA6A6B2)
    val DarkBorder = Color(0xFF2D2D36)
}

object StitchMotion {
    const val FAST_MS = 200
    const val STANDARD_MS = 250
    const val EMPHASIZED_MS = 300
}

private val StitchMinimalLightScheme = lightColorScheme(
    primary = StitchColors.LightPrimary,
    onPrimary = Color.White,
    background = StitchColors.LightBackground,
    onBackground = StitchColors.LightText,
    surface = StitchColors.LightSurface,
    onSurface = StitchColors.LightText,
    onSurfaceVariant = StitchColors.LightSubtleText,
    outline = StitchColors.LightBorder,
)

private val StitchMinimalDarkScheme = darkColorScheme(
    primary = StitchColors.DarkPrimary,
    onPrimary = Color(0xFF121212),
    background = StitchColors.DarkBackground,
    onBackground = StitchColors.DarkText,
    surface = StitchColors.DarkSurface,
    onSurface = StitchColors.DarkText,
    onSurfaceVariant = StitchColors.DarkSubtleText,
    outline = StitchColors.DarkBorder,
)

@Composable
fun StitchMinimalTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) StitchMinimalDarkScheme else StitchMinimalLightScheme,
        content = content,
    )
}
