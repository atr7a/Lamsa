package com.lamsa.agent.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.ui.theme.LamsaGeometricMark
import com.lamsa.agent.ui.theme.LamsaStitchPalette

enum class StitchDrawerDestination(
    val id: String,
    val labelEn: String,
    val labelAr: String,
) {
    PROJECTS("projects", "Projects", "المشاريع"),
    MCP_HUB("mcp_hub", "MCP Hub", "مركز MCP"),
    SETTINGS("settings", "Settings", "الإعدادات"),
}

enum class StitchIconGlyph {
    PLUS,
    MICROPHONE,
    SEND,
    MENU,
    FOLDER,
    HUB,
    SLIDERS,
}

/**
 * Crisp 24dp minimalist line-art icons rendered directly on Canvas (no bloated icon packs).
 */
@Composable
fun StitchLineIcon(
    glyph: StitchIconGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            StitchIconGlyph.PLUS -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.5f, h * 0.78f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.5f), Offset(w * 0.78f, h * 0.5f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.MICROPHONE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.36f, h * 0.16f),
                    size = Size(w * 0.28f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                val arc = Path().apply {
                    moveTo(w * 0.24f, h * 0.48f)
                    cubicTo(w * 0.24f, h * 0.74f, w * 0.76f, h * 0.74f, w * 0.76f, h * 0.48f)
                }
                drawPath(arc, tint, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.5f, h * 0.84f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.SEND -> {
                val arrow = Path().apply {
                    moveTo(w * 0.5f, h * 0.78f)
                    lineTo(w * 0.5f, h * 0.24f)
                    moveTo(w * 0.28f, h * 0.44f)
                    lineTo(w * 0.5f, h * 0.22f)
                    lineTo(w * 0.72f, h * 0.44f)
                }
                drawPath(arrow, tint, style = stroke)
            }
            StitchIconGlyph.MENU -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.32f), Offset(w * 0.8f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.72f), Offset(w * 0.8f, h * 0.72f), stroke.width, StrokeCap.Round)
            }
            StitchIconGlyph.FOLDER -> {
                val folder = Path().apply {
                    moveTo(w * 0.16f, h * 0.28f)
                    lineTo(w * 0.42f, h * 0.28f)
                    lineTo(w * 0.50f, h * 0.38f)
                    lineTo(w * 0.84f, h * 0.38f)
                    lineTo(w * 0.84f, h * 0.76f)
                    lineTo(w * 0.16f, h * 0.76f)
                    close()
                }
                drawPath(folder, tint, style = stroke)
            }
            StitchIconGlyph.HUB -> {
                drawCircle(tint, w * 0.10f, Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.24f, h * 0.26f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.76f, h * 0.26f), style = stroke)
                drawCircle(tint, w * 0.08f, Offset(w * 0.5f, h * 0.80f), style = stroke)
                drawLine(tint, Offset(w * 0.30f, h * 0.32f), Offset(w * 0.43f, h * 0.43f), stroke.width)
                drawLine(tint, Offset(w * 0.70f, h * 0.32f), Offset(w * 0.57f, h * 0.43f), stroke.width)
                drawLine(tint, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.5f, h * 0.72f), stroke.width)
            }
            StitchIconGlyph.SLIDERS -> {
                drawLine(tint, Offset(w * 0.2f, h * 0.32f), Offset(w * 0.8f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.68f), Offset(w * 0.8f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawCircle(tint, w * 0.09f, Offset(w * 0.38f, h * 0.32f), style = stroke)
                drawCircle(tint, w * 0.09f, Offset(w * 0.64f, h * 0.68f), style = stroke)
            }
        }
    }
}

/**
 * Minimalist floating glassmorphism bottom input bar with `+`, `Microphone`, and `Send`.
 */
@Composable
fun StitchFloatingInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onSendClick: () -> Unit,
    arabic: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val canSend = value.isNotBlank()
    val sendBg by animateColorAsState(
        targetValue = if (canSend) colors.primary else colors.surfaceVariant,
        animationSpec = tween(durationMillis = LamsaStitchPalette.MOTION_DURATION_MS),
        label = "stitchSendBg",
    )
    val sendTint by animateColorAsState(
        targetValue = if (canSend) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = LamsaStitchPalette.MOTION_DURATION_MS),
        label = "stitchSendTint",
    )
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(shape)
            .background(colors.surface.copy(alpha = 0.88f))
            .border(1.dp, colors.outline.copy(alpha = 0.75f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onAttachClick),
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.PLUS, tint = colors.onSurfaceVariant)
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = if (arabic) "اسأل لمسة أو اكتب / للمهارات..." else "Ask Lamsa or type / for skills...",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onVoiceClick),
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.MICROPHONE, tint = colors.onSurfaceVariant)
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(sendBg)
                .clickable(enabled = canSend) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSendClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            StitchLineIcon(glyph = StitchIconGlyph.SEND, tint = sendTint)
        }
    }
}

/**
 * Clean Stitch-inspired navigation side drawer (Projects, MCP Hub, Settings).
 */
@Composable
fun StitchNavigationDrawerContent(
    activeWorkspaceName: String,
    autonomyModeLabel: String,
    selectedDestination: StitchDrawerDestination?,
    onSelectDestination: (StitchDrawerDestination) -> Unit,
    arabic: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(280.dp)
            .background(colors.surface)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LamsaGeometricMark(size = 28.dp, tint = colors.primary)
            Text(
                text = if (arabic) "لمسة" else "Lamsa",
                color = colors.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = activeWorkspaceName,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = autonomyModeLabel,
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outline),
        )

        StitchDrawerDestination.entries.forEach { dest ->
            val selected = dest == selectedDestination
            val glyph = when (dest) {
                StitchDrawerDestination.PROJECTS -> StitchIconGlyph.FOLDER
                StitchDrawerDestination.MCP_HUB -> StitchIconGlyph.HUB
                StitchDrawerDestination.SETTINGS -> StitchIconGlyph.SLIDERS
            }
            val itemShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(itemShape)
                    .background(if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelectDestination(dest) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StitchLineIcon(
                    glyph = glyph,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                )
                Text(
                    text = if (arabic) dest.labelAr else dest.labelEn,
                    color = if (selected) colors.primary else colors.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "Pocket OS & Coding Agent",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
