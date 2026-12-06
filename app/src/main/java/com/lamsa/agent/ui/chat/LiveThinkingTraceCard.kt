package com.lamsa.agent.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.mcp.BadgeStatus
import com.lamsa.agent.mcp.LiveToolBadgeEvent

data class LiveReasoningUiState(
    val isThinkingActive: Boolean = false,
    val thinkingText: String = "",
    val elapsedSeconds: Double = 0.0,
    val activeToolBadges: List<LiveToolBadgeEvent> = emptyList(),
    val autoCollapseWhenDone: Boolean = true,
)

/**
 * Live thinking & MCP activity card inspired by modern reasoning traces:
 * - Shows live timer and streaming reasoning steps
 * - Displays real-time MCP / tool invocation pills (`MCP · Context7`, `Drive · Lamsa Backups`, `Tool · Open-Meteo`)
 * - Collapses into a clean summary pill when finished and expands on tap
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveThinkingTraceCard(
    state: LiveReasoningUiState,
    onStopStream: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val hasContent = state.thinkingText.isNotBlank() || state.activeToolBadges.isNotEmpty() || state.isThinkingActive
    if (!hasContent) return

    var expanded by remember(state.isThinkingActive) {
        mutableStateOf(state.isThinkingActive || !state.autoCollapseWhenDone)
    }

    val accent = Color(0xFF8B5CF6)
    val surfaceBg = Color(0xFF161324)
    val borderCol = Color(0xFF342954)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .clickable { expanded = !expanded },
        color = surfaceBg,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (state.isThinkingActive) accent else Color(0xFF10B981)),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val headerLabel = if (state.isThinkingActive) {
                        "Thinking • ${String.format("%.1fs", state.elapsedSeconds)}"
                    } else {
                        "Thought for ${String.format("%.1fs", state.elapsedSeconds)} • ${state.activeToolBadges.size} tools/MCP"
                    }
                    Text(
                        text = headerLabel,
                        color = Color(0xFFE9D5FF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.isThinkingActive && onStopStream != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF3B1522))
                                .clickable { onStopStream() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "Stop",
                                color = Color(0xFFFDA4AF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (expanded) "▲" else "▼",
                        color = Color(0xFFC4B5FD),
                        fontSize = 12.sp,
                    )
                }
            }

            if (state.activeToolBadges.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.activeToolBadges.forEach { badge ->
                        val (chipBg, chipFg, statusMark) = when (badge.status) {
                            BadgeStatus.RUNNING -> Triple(Color(0xFF281D45), Color(0xFFD8B4FE), "⟳")
                            BadgeStatus.COMPLETED -> Triple(Color(0xFF112C24), Color(0xFF6EE7B7), "✓")
                            BadgeStatus.DENIED -> Triple(Color(0xFF332411), Color(0xFFFCD34D), "⊘")
                            BadgeStatus.FAILED -> Triple(Color(0xFF36151B), Color(0xFFFCA5A5), "✕")
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(chipBg)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$statusMark ${badge.sourceLabel}: ${badge.actionSummary}",
                                color = chipFg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = expanded && state.thinkingText.isNotBlank()) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0E0C18))
                            .padding(10.dp),
                    ) {
                        Text(
                            text = state.thinkingText,
                            color = Color(0xFFC7C2D9),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Distinct command badge pill for `/` slash invocations so the user clearly sees
 * that `/skill` was parsed as an explicit structured command rather than plain chat text.
 */
@Composable
fun SlashCommandBadgePill(
    commandToken: String,
    isActiveExecution: Boolean = true,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (isActiveExecution) Color(0xFF4C1D95) else Color(0xFF2E1065)
    val borderColor = Color(0xFFA78BFA)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "⚡ $commandToken",
            color = Color(0xFFF5F3FF),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onDismiss != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "×",
                color = Color(0xFFE9D5FF),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onDismiss() }
                    .padding(horizontal = 3.dp),
            )
        }
    }
}
