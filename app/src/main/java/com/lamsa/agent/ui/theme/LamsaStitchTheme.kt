package com.lamsa.agent.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Google Stitch-inspired minimalist color palette for Lamsa (Light & Dark modes).
 */
object LamsaStitchPalette {
    // Light Mode
    val LightBackground = Color(0xFFF9F9FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightPrimary = Color(0xFF5C3BFE)
    val LightText = Color(0xFF1A1A1A)
    val LightTextMuted = Color(0xFF6B6B76)
    val LightBorder = Color(0xFFE6E6EE)

    // Dark Mode
    val DarkBackground = Color(0xFF121212)
    val DarkSurface = Color(0xFF1E1E1E)
    val DarkPrimary = Color(0xFF8C7BFF)
    val DarkText = Color(0xFFF5F5F5)
    val DarkTextMuted = Color(0xFFA3A3B0)
    val DarkBorder = Color(0xFF2D2D35)

    // Motion constants (200-300ms subtle transitions)
    const val MOTION_DURATION_MS = 240
}

val LamsaStitchLightColorScheme = lightColorScheme(
    primary = LamsaStitchPalette.LightPrimary,
    onPrimary = Color.White,
    background = LamsaStitchPalette.LightBackground,
    onBackground = LamsaStitchPalette.LightText,
    surface = LamsaStitchPalette.LightSurface,
    onSurface = LamsaStitchPalette.LightText,
    surfaceVariant = Color(0xFFF1F1F6),
    onSurfaceVariant = LamsaStitchPalette.LightTextMuted,
    outline = LamsaStitchPalette.LightBorder,
)

val LamsaStitchDarkColorScheme = darkColorScheme(
    primary = LamsaStitchPalette.DarkPrimary,
    onPrimary = Color(0xFF121212),
    background = LamsaStitchPalette.DarkBackground,
    onBackground = LamsaStitchPalette.DarkText,
    surface = LamsaStitchPalette.DarkSurface,
    onSurface = LamsaStitchPalette.DarkText,
    surfaceVariant = Color(0xFF26262C),
    onSurfaceVariant = LamsaStitchPalette.DarkTextMuted,
    outline = LamsaStitchPalette.DarkBorder,
)

object LamsaStitchTypography {
    val codeTextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp,
    )

    val materialTypography = Typography(
        headlineSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 28.sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
    )
}

@Composable
fun LamsaStitchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) LamsaStitchDarkColorScheme else LamsaStitchLightColorScheme,
        typography = LamsaStitchTypography.materialTypography,
        content = content,
    )
}

/**
 * Minimalist geometric "L" mark resembling an abstract touch / beam of light.
 */
@Composable
fun LamsaGeometricMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(modifier = modifier.size(size)) {
        val strokePx = this.size.minDimension * 0.11f
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.28f, this@Canvas.size.height * 0.18f)
            lineTo(this@Canvas.size.width * 0.28f, this@Canvas.size.height * 0.74f)
            lineTo(this@Canvas.size.width * 0.76f, this@Canvas.size.height * 0.74f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(
            color = tint,
            radius = strokePx * 0.65f,
            center = Offset(this.size.width * 0.72f, this.size.height * 0.28f),
        )
    }
}
