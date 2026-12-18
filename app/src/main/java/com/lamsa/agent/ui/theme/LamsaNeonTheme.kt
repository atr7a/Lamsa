package com.lamsa.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Lamsa Neon-Violet Dark Glass color tokens and gradients.
 * Includes both dark and light surface palettes aligned with the drawer & live-execution spec.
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

    // Canonical PDF spec tokens (dark)
    val SpecDarkBg = Color(0xFF080811)
    val SpecDarkSecondary = Color(0xFF10101D)
    val SpecDarkCard = Color(0xFF151326)
    val SpecDarkElevated = Color(0xFF1C1732)
    val SpecPrimaryViolet = Color(0xFF9333EA)
    val SpecElectricViolet = Color(0xFFB34DFF)
    val SpecSoftViolet = Color(0xFFC9A5FF)
    val SpecDarkText = Color(0xFFF7F4FF)
    val SpecDarkMuted = Color(0xFFAAA5BB)

    // Canonical PDF spec tokens (light)
    val SpecLightBg = Color(0xFFF7F4FF)
    val SpecLightSecondary = Color(0xFFEFE9FF)
    val SpecLightCard = Color(0xCCFFFFFF)
    val SpecLightElectric = Color(0xFF7E22CE)
    val SpecLightSoft = Color(0xFFA78BFA)
    val SpecLightText = Color(0xFF1B1233)
    val SpecLightMuted = Color(0xFF6B6485)

    val primaryGradient: Brush = Brush.horizontalGradient(
        colors = listOf(NeonIndigo, NeonViolet, NeonLavender),
    )

    val cardGlowBorder: Brush = Brush.linearGradient(
        colors = listOf(NeonViolet.copy(alpha = 0.65f), GlassBorder, NeonLavender.copy(alpha = 0.45f)),
    )
}

private val LamsaDarkColorScheme = darkColorScheme(
    primary = LamsaNeonColors.SpecPrimaryViolet,
    onPrimary = Color.White,
    secondary = LamsaNeonColors.SpecSoftViolet,
    onSecondary = LamsaNeonColors.SpecDarkBg,
    tertiary = LamsaNeonColors.SpecElectricViolet,
    background = LamsaNeonColors.SpecDarkBg,
    onBackground = LamsaNeonColors.SpecDarkText,
    surface = LamsaNeonColors.SpecDarkSecondary,
    onSurface = LamsaNeonColors.SpecDarkText,
    surfaceVariant = LamsaNeonColors.SpecDarkCard,
    onSurfaceVariant = LamsaNeonColors.SpecDarkMuted,
    outline = LamsaNeonColors.GlassBorder,
)

private val LamsaLightColorScheme = lightColorScheme(
    primary = LamsaNeonColors.SpecPrimaryViolet,
    onPrimary = Color.White,
    secondary = LamsaNeonColors.SpecLightSoft,
    onSecondary = LamsaNeonColors.SpecLightText,
    tertiary = LamsaNeonColors.SpecLightElectric,
    background = LamsaNeonColors.SpecLightBg,
    onBackground = LamsaNeonColors.SpecLightText,
    surface = LamsaNeonColors.SpecLightSecondary,
    onSurface = LamsaNeonColors.SpecLightText,
    surfaceVariant = LamsaNeonColors.SpecLightCard,
    onSurfaceVariant = LamsaNeonColors.SpecLightMuted,
    outline = LamsaNeonColors.SpecLightSoft.copy(alpha = 0.45f),
)

@Composable
fun LamsaNeonTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) LamsaDarkColorScheme else LamsaLightColorScheme,
        content = content,
    )
}
