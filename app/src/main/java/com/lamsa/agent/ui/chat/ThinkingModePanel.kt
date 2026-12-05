package com.lamsa.agent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.ui.theme.LamsaNeonColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ThinkingUiState(
    val thinkingEnabled: Boolean = true,
    val isStreamingThoughts: Boolean = false,
    val expanded: Boolean = true,
    val thoughtLines: List<String> = emptyList(),
    val elapsedMs: Long = 0L,
)

/**
 * Controls the Thinking toggle button and live reasoning trace shown above assistant responses.
 */
class ThinkingStateController {
    private val _state = MutableStateFlow(ThinkingUiState())
    val state: StateFlow<ThinkingUiState> = _state.asStateFlow()

    fun toggleThinkingEnabled() {
        _state.value = _state.value.copy(thinkingEnabled = !_state.value.thinkingEnabled)
    }

    fun toggleExpanded() {
        _state.value = _state.value.copy(expanded = !_state.value.expanded)
    }

    fun startThinking() {
        _state.value = _state.value.copy(
            isStreamingThoughts = true,
            thoughtLines = emptyList(),
            elapsedMs = 0L,
        )
    }

    fun appendThought(line: String, elapsedMs: Long = _state.value.elapsedMs) {
        if (line.isBlank()) return
        _state.value = _state.value.copy(
            thoughtLines = _state.value.thoughtLines + line.trim(),
            elapsedMs = elapsedMs,
        )
    }

    fun finishThinking(totalElapsedMs: Long) {
        _state.value = _state.value.copy(
            isStreamingThoughts = false,
            elapsedMs = totalElapsedMs,
        )
    }
}

@Composable
fun ThinkingToggleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    arabic: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val bg = if (enabled) LamsaNeonColors.NeonViolet.copy(alpha = 0.25f) else LamsaNeonColors.GlassCard
    val border = if (enabled) LamsaNeonColors.NeonLavender else LamsaNeonColors.GlassBorder
    val label = if (arabic) "✦ التفكير" else "✦ Thinking"
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) LamsaNeonColors.TextPrimary else LamsaNeonColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun LiveThinkingTraceCard(
    state: ThinkingUiState,
    onToggleExpand: () -> Unit,
    arabic: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (!state.thinkingEnabled || (state.thoughtLines.isEmpty() && !state.isStreamingThoughts)) return
    val shape = RoundedCornerShape(18.dp)
    val secs = String.format(java.util.Locale.US, "%.1fs", state.elapsedMs / 1000.0)
    val header = when {
        state.isStreamingThoughts && arabic -> "✦ جاري التفكير والتحليل..."
        state.isStreamingThoughts -> "✦ Thinking..."
        arabic -> "✦ خطوات التفكير ($secs)"
        else -> "✦ Thought process ($secs)"
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LamsaNeonColors.GlassCard)
            .border(1.dp, LamsaNeonColors.NeonViolet.copy(alpha = 0.45f), shape)
            .clickable(onClick = onToggleExpand)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = header,
                color = LamsaNeonColors.NeonLavender,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (state.expanded) "▲" else "▼",
                color = LamsaNeonColors.TextSecondary,
                fontSize = 11.sp,
            )
        }
        if (state.expanded) {
            state.thoughtLines.forEachIndexed { idx, line ->
                Text(
                    text = "${idx + 1}. $line",
                    color = LamsaNeonColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}
