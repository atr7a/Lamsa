package com.lamsa.agent.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.R
import com.lamsa.agent.i18n.Lang
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class SplashParticle(
    val angleRad: Float,
    val startRadiusDp: Float,
    val sizeDp: Float,
    val color: Color,
)

/**
 * Animated entry screen shown immediately on app launch while preferences load.
 * Glowing violet particles converge toward the center as the Lamsa icon and wordmark
 * assemble smoothly from dispersed positions.
 */
@Composable
fun LamsaSplashScreen(
    dark: Boolean,
    onAnimationComplete: () -> Unit,
) {
    val bgColor = if (dark) Color(0xFF080513) else Color(0xFFF6F4FF)
    val textColor = if (dark) Color(0xFFF7F2FF) else Color(0xFF151026)
    val subColor = if (dark) Color(0xFFB6A9D6) else Color(0xFF554973)
    val primaryGlow = if (dark) Color(0xFFA855F7) else Color(0xFF7829E8)
    val accentGlow = if (dark) Color(0xFFC084FC) else Color(0xFFA855F7)
    val deepGlow = if (dark) Color(0xFF7C3AED) else Color(0xFF5B19BC)
    val trackColor = if (dark) Color(0xFF1F1538) else Color(0xFFEDE8FF)

    val converge = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.42f) }
    val logoRotation = remember { Animatable(-22f) }
    val logoAlpha = remember { Animatable(0f) }
    val letters = remember { listOf("L", "a", "m", "s", "a") }
    val letterProgress = remember { letters.map { Animatable(0f) } }
    val subtitleAlpha = remember { Animatable(0f) }

    val particles = remember(dark) {
        val count = 12
        List(count) { i ->
            val angle = (i * (360f / count) + (i % 2) * 14f) * (PI.toFloat() / 180f)
            val radius = 125f + (i % 3) * 34f
            val size = 3.5f + (i % 3) * 2.1f
            val color = when (i % 3) {
                0 -> primaryGlow
                1 -> accentGlow
                else -> deepGlow
            }
            SplashParticle(angle, radius, size, color)
        }
    }

    val infinite = rememberInfiniteTransition(label = "splash_glow")
    val pulse by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer",
    )

    LaunchedEffect(Unit) {
        launch {
            converge.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
        }
        launch {
            delay(100)
            logoAlpha.animateTo(1f, tween(340))
        }
        launch {
            delay(100)
            logoScale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch {
            delay(100)
            logoRotation.animateTo(
                0f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            )
        }
        letters.indices.forEach { idx ->
            launch {
                delay(280L + idx * 70L)
                letterProgress[idx].animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
        }
        launch {
            delay(680)
            subtitleAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
        delay(1480)
        onAnimationComplete()
    }

    // Scattered offsets so "Lamsa" letters visibly assemble into place
    val startOffsets = remember {
        listOf(
            Pair(-26f, -18f),
            Pair(-10f, 22f),
            Pair(0f, -24f),
            Pair(12f, 20f),
            Pair(26f, -16f),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        // Ambient radial aurora glow + converging particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f - 24.dp.toPx())
            val maxHaloRadius = 190.dp.toPx() * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = if (dark) 0.34f else 0.20f),
                        accentGlow.copy(alpha = if (dark) 0.14f else 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = maxHaloRadius,
                ),
                radius = maxHaloRadius,
                center = center,
            )

            // Converging luminous particles
            val p = converge.value
            val particleAlpha = (1f - p * 0.72f).coerceIn(0f, 1f) * if (dark) 0.92f else 0.75f
            particles.forEach { sp ->
                val dist = sp.startRadiusDp.dp.toPx() * (1f - p * 0.92f)
                val twist = (1f - p) * 0.55f
                val px = center.x + cos(sp.angleRad + twist) * dist
                val py = center.y + sin(sp.angleRad + twist) * dist
                drawCircle(
                    color = sp.color.copy(alpha = particleAlpha),
                    radius = sp.sizeDp.dp.toPx() * (1f - p * 0.35f),
                    center = Offset(px, py),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Glowing rounded glass icon
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .scale(logoScale.value)
                    .rotate(logoRotation.value)
                    .alpha(logoAlpha.value)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(accentGlow.copy(alpha = 0.85f), deepGlow.copy(alpha = 0.4f), primaryGlow.copy(alpha = 0.9f)),
                        ),
                        shape = RoundedCornerShape(26.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.lamsa_logo),
                    contentDescription = "Lamsa",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.height(22.dp))

            // Wordmark letters assembling into place (always LTR for "Lamsa")
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    letters.forEachIndexed { idx, ch ->
                        val t = letterProgress[idx].value
                        val (dx, dy) = startOffsets[idx]
                        Text(
                            text = ch,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (idx == 0) accentGlow else textColor,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.graphicsLayer {
                                alpha = t.coerceIn(0f, 1f)
                                translationX = dx * (1f - t) * density
                                translationY = dy * (1f - t) * density
                                val s = 0.72f + 0.28f * t
                                scaleX = s
                                scaleY = s
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = if (Lang.arabic) "لمسة · وكيلك الذكي" else "Your Smart Agent",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = subColor,
                modifier = Modifier.alpha(subtitleAlpha.value),
            )

            Spacer(Modifier.height(28.dp))

            // Minimal glowing shimmer bar
            Canvas(
                modifier = Modifier
                    .width(92.dp)
                    .height(4.dp)
                    .alpha(subtitleAlpha.value),
            ) {
                drawLine(
                    color = trackColor,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round,
                )
                val segW = size.width * 0.38f
                val startX = (size.width + segW) * shimmer - segW
                val clampedStart = startX.coerceIn(0f, size.width)
                val clampedEnd = (startX + segW).coerceIn(0f, size.width)
                if (clampedEnd > clampedStart) {
                    drawLine(
                        brush = Brush.horizontalGradient(listOf(deepGlow, primaryGlow, accentGlow)),
                        start = Offset(clampedStart, size.height / 2f),
                        end = Offset(clampedEnd, size.height / 2f),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
