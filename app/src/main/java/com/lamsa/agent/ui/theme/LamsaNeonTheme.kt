package com.lamsa.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Lamsa Neon-Violet Dark Glass color tokens and gradients.
 */
object LamsaNeonColors {
    val ObsidianBg = Color(0xFF0B0816)
    val SurfaceDark = Color(0xFF120E24)
    val GlassCard = Color(0xFF1A152E)
    val GlassBorder = Color(0xFF312852)
    val NeonViolet = Color(0xFF8B5CF6)
    val NeonIndigo = Color(0xFF6366F1)
    val NeonLavender = Color(0xFFC084FC)
    val SoftGlow = Color(0xFF6D28D9)
    val TextPrimary = Color(0xFFF8F7FF)
    val TextSecondary = Color(0xFFB8B0D3)
    val SuccessMint = Color(0xFF34D399)

    val primaryGradient: Brush = Brush.horizontalGradient(
        colors = listOf(NeonIndigo, NeonViolet, NeonLavender),
    )

    val cardGlowBorder: Brush = Brush.linearGradient(
        colors = listOf(NeonViolet.copy(alpha = 0.65f), GlassBorder, NeonLavender.copy(alpha = 0.45f)),
    )
}

private val LamsaDarkColorScheme = darkColorScheme(
    primary = LamsaNeonColors.NeonViolet,
    onPrimary = Color.White,
    secondary = LamsaNeonColors.NeonLavender,
    onSecondary = LamsaNeonColors.ObsidianBg,
    tertiary = LamsaNeonColors.NeonIndigo,
    background = LamsaNeonColors.ObsidianBg,
    onBackground = LamsaNeonColors.TextPrimary,
    surface = LamsaNeonColors.SurfaceDark,
    onSurface = LamsaNeonColors.TextPrimary,
    surfaceVariant = LamsaNeonColors.GlassCard,
    onSurfaceVariant = LamsaNeonColors.TextSecondary,
    outline = LamsaNeonColors.GlassBorder,
)

@Composable
fun LamsaNeonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LamsaDarkColorScheme,
        content = content,
    )
}
