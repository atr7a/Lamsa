package com.lamsa.agent.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Compact live thinking bar that expands on tap:
 * - Starts compact (`expanded = false`) and opens on tap
 * - Real-time phase label + elapsed timer (`0.0s`) + active tool count
 * - Native text selection (`SelectionContainer`) plus Copy and Copy All buttons
 * - Instant Stop button wired to cancel the active call
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveThinkingTraceCard(
    session: SovereignSessionState,
    onStop: () -> Unit,
    steps: List<StepLog> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val hasContent = session.isActive || session.thinkingText.isNotBlank() || session.toolBadges.isNotEmpty() || steps.isNotEmpty()
    if (!hasContent) return

    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val dedupedSteps = steps.filter { step ->
        session.toolBadges.none { it.toolName.isNotEmpty() && step.text.contains(it.toolName) }
    }

    LaunchedEffect(session.isActive, session.startedAtMs) {
        while (session.isActive) {
            nowMs = System.currentTimeMillis()
            delay(200L)
        }
        nowMs = System.currentTimeMillis()
    }

    val elapsedSec = session.elapsedMs(nowMs) / 1000.0
    val timerText = String.format(Locale.US, "%.1fs", elapsedSec)
    val shape = RoundedCornerShape(16.dp)
    val thinkingClean = session.thinkingText.trim()

    val headerLabel = when {
        session.isActive && session.phaseLabel.isNotBlank() && thinkingClean.isEmpty() && session.toolBadges.isEmpty() ->
            "${session.phaseLabel} · $timerText"
        session.isActive ->
            tr("Thinking live · $timerText", "تفكير حي · $timerText")
        else ->
            tr("Thought for $timerText", "فكّر لمدة $timerText")
    }

    val fullCopyText = remember(headerLabel, thinkingClean, steps, session.toolBadges) {
        buildString {
            appendLine(headerLabel)
            if (steps.isNotEmpty()) {
                appendLine()
                appendLine(tr("Steps:", "الخطوات:"))
                steps.forEach { appendLine("• ${it.text}") }
            }
            if (session.toolBadges.isNotEmpty()) {
                appendLine()
                appendLine(tr("Tools:", "الأدوات:"))
                session.toolBadges.forEach { b ->
                    appendLine("- ${b.source} · ${b.toolName} (${b.status.name.lowercase()}, ${b.durationMs}ms)")
                }
            }
            if (thinkingClean.isNotEmpty()) {
                appendLine()
                appendLine(tr("Reasoning:", "التفكير:"))
                appendLine(thinkingClean)
            }
        }.trim()
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.liveBg)
            .border(1.dp, c.liveBorder, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("live_thinking_header")
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (session.isActive) {
                AgentDot()
            } else {
                Icon(PuIcons.Check, contentDescription = null, tint = c.success, modifier = Modifier.size(16.dp))
            }
            Text(
                text = headerLabel,
                modifier = Modifier.weight(1f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.liveText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.toolBadges.isNotEmpty()) {
                Text(
                    text = tr("${session.toolBadges.size} tools", "${session.toolBadges.size} أدوات"),
                    style = MonoStyle,
                    fontSize = 11.5.sp,
                    color = c.liveText.copy(alpha = 0.8f),
                )
            }
            if (session.isActive) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.dangerSoft)
                        .testTag("stop_thinking_button")
                        .clickable(role = Role.Button, onClick = onStop)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        tr("Stop", "إيقاف"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.danger,
                    )
                }
            }
            Icon(
                if (expanded) PuIcons.ChevronUp else PuIcons.ChevronDown,
                contentDescription = if (expanded) tr("Collapse thinking", "طي التفكير") else tr("Expand thinking", "فتح التفكير"),
                tint = c.textSub,
                modifier = Modifier.size(16.dp),
            )
        }

        AnimatedVisibility(visible = expanded, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val copyPayload = thinkingClean.ifEmpty {
                        steps.joinToString("\n") { "• ${it.text}" }.ifEmpty { headerLabel }
                    }
                    TraceActionPill(
                        label = tr("Copy", "نسخ"),
                        onClick = { copyToClipboard(context, copyPayload) },
                        modifier = Modifier.testTag("copy_thinking_button"),
                    )
                    TraceActionPill(
                        label = tr("Copy all", "نسخ الكل"),
                        onClick = { copyToClipboard(context, fullCopyText) },
                        modifier = Modifier.testTag("copy_all_thinking_button"),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        tr("Long-press text to select", "اضغط مطولاً للتحديد"),
                        fontSize = 11.sp,
                        color = c.textSub,
                    )
                }

                SelectionContainer {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (steps.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(PuIcons.Step, contentDescription = null, tint = c.textSub, modifier = Modifier.size(15.dp))
                                Text(
                                    tr("Working · ${steps.last().text}", "العمل · ${steps.last().text}"),
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.text2,
                                )
                                Text(
                                    tr("${steps.size} steps", "${steps.size} خطوات"),
                                    style = MonoStyle,
                                    fontSize = 11.sp,
                                    color = c.textSub,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                dedupedSteps.takeLast(12).forEach { step ->
                                    Text(
                                        text = "• ${step.text}",
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = c.textSub,
                                    )
                                }
                            }
                        }

                        if (session.toolBadges.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                session.toolBadges.forEach { badge ->
                                    ToolBadgeChip(badge)
                                }
                            }
                        }

                        LiveDomainsPanel(
                            steps = steps,
                            badges = session.toolBadges,
                            runStartedAtMs = session.startedAtMs,
                        )

                        if (thinkingClean.isNotEmpty()) {
                            Text(
                                text = thinkingClean,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                color = c.text2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.surface.copy(alpha = 0.65f))
                                    .padding(10.dp),
                            )
                        } else if (session.isActive && session.toolBadges.isEmpty()) {
                            Text(
                                text = session.phaseLabel.ifBlank {
                                    tr("Streaming reasoning and tool calls…", "جارٍ بث التفكير واستدعاء الأدوات…")
                                },
                                fontSize = 12.5.sp,
                                color = c.textSub,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Post-reply compact bar holding the saved thinking trace with SelectionContainer + Copy / Copy All. */
@Composable
fun SavedThinkingBar(
    thinkingTrace: String,
    steps: List<StepLog> = emptyList(),
    answerText: String = "",
    modifier: Modifier = Modifier,
) {
    val clean = thinkingTrace.trim()
    if (clean.isEmpty()) return
    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable(clean.hashCode()) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val fullText = remember(clean, steps, answerText) {
        buildString {
            if (steps.isNotEmpty()) {
                appendLine(tr("Steps:", "الخطوات:"))
                steps.forEach { appendLine("• ${it.text}") }
                appendLine()
            }
            appendLine(tr("Reasoning:", "التفكير:"))
            appendLine(clean)
            if (answerText.isNotBlank()) {
                appendLine()
                appendLine(tr("Reply:", "الرد:"))
                appendLine(answerText.trim())
            }
        }.trim()
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.liveBg)
            .border(1.dp, c.liveBorder, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .testTag("saved_thinking_header")
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(PuIcons.Check, contentDescription = null, tint = c.success, modifier = Modifier.size(15.dp))
            Text(
                text = tr("Thinking trace", "سجل التفكير"),
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.liveText,
            )
            Icon(
                if (expanded) PuIcons.ChevronUp else PuIcons.ChevronDown,
                contentDescription = if (expanded) tr("Collapse thinking", "طي التفكير") else tr("Expand thinking", "فتح التفكير"),
                tint = c.textSub,
                modifier = Modifier.size(16.dp),
            )
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TraceActionPill(
                        label = tr("Copy", "نسخ"),
                        onClick = { copyToClipboard(context, clean) },
                        modifier = Modifier.testTag("copy_saved_thinking_button"),
                    )
                    TraceActionPill(
                        label = tr("Copy all", "نسخ الكل"),
                        onClick = { copyToClipboard(context, fullText) },
                        modifier = Modifier.testTag("copy_all_saved_thinking_button"),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        tr("Long-press text to select", "اضغط مطولاً للتحديد"),
                        fontSize = 11.sp,
                        color = c.textSub,
                    )
                }
                SelectionContainer {
                    Text(
                        text = clean,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = c.text2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface.copy(alpha = 0.65f))
                            .padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TraceActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    Box(
        modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.text,
        )
    }
}

@Composable
private fun ToolBadgeChip(badge: LiveToolBadgeEvent) {
    val c = pu
    val (dotColor, bgColor, textColor) = when (badge.status) {
        ToolBadgeStatus.RUNNING -> Triple(c.accent, c.accentSoft, c.accentText)
        ToolBadgeStatus.SUCCEEDED -> Triple(c.success, c.surface, c.text)
        ToolBadgeStatus.BLOCKED -> Triple(Color(0xFFD97706), Color(0x22D97706), Color(0xFFB45309))
        ToolBadgeStatus.FAILED -> Triple(c.danger, c.dangerSoft, c.danger)
    }
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, dotColor.copy(alpha = 0.35f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
        Text(
            // LTR-isolated (U2066..U2069) so Latin tool names never shatter inside an RTL line.
            text = "\u2066${badge.source} · ${badge.toolName}\u2069",
            style = MonoStyle,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge.durationMs > 0L && badge.status != ToolBadgeStatus.RUNNING) {
            Spacer(Modifier.width(2.dp))
            Text(
                text = "\u2066${badge.durationMs}ms\u2069",
                style = MonoStyle,
                fontSize = 10.5.sp,
                color = c.textSub,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
