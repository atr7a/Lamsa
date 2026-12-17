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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Compact live thinking bar that expands on tap:
 * - Starts compact (`expanded = false`) and opens on tap
 * - Real-time phase label + elapsed timer (`0.0s`) + active tool count
 * - Native text selection (`SelectionContainer`) plus one trace-copy action
 * - Instant Stop button wired to cancel the active call
 */
@Composable
fun LiveThinkingTraceCard(
    session: SovereignSessionState,
    onStop: () -> Unit,
    steps: List<StepLog> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val hasContent = session.isActive || session.thinkingText.isNotBlank() || session.traceBeats.isNotEmpty() || steps.isNotEmpty()
    if (!hasContent) return

    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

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

    val headerLabel = if (session.isActive) {
        tr("Executing · ${session.traceBeats.count { it is TraceBeat.Call }} · $timerText", "تنفيذ · ${session.traceBeats.count { it is TraceBeat.Call }} · $timerText")
    } else {
        tr("Done · ${elapsedSec.toLong()}s", "تم · ${elapsedSec.toLong()}ث")
    }

    val fullCopyText = remember(headerLabel, session.traceBeats, thinkingClean, steps) {
        session.traceBeats.joinToString("\n") { beat ->
            when (beat) {
                is TraceBeat.Note -> beat.text
                is TraceBeat.Call -> {
                    val result = when {
                        beat.ms == 0L && !beat.ok -> tr("Running", "قيد التنفيذ")
                        beat.ok -> tr("Succeeded", "نجح")
                        else -> tr("Failed", "فشل")
                    }
                    "${beat.tool}${if (beat.ms == 0L && !beat.ok) "" else " · ${beat.ms}ms"} · $result"
                }
            }
        }.ifEmpty {
            buildString {
                if (steps.isNotEmpty()) steps.forEach { appendLine("• ${it.text}") }
                if (thinkingClean.isNotEmpty()) appendLine(thinkingClean)
                if (isEmpty()) append(headerLabel)
            }.trim()
        }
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
                    TraceActionPill(
                        label = tr("Copy trace", "نسخ سجل التنفيذ"),
                        onClick = { copyToClipboard(context, fullCopyText) },
                        modifier = Modifier.testTag("copy_thinking_button"),
                    )
                    Spacer(Modifier.weight(1f))
                }

                SelectionContainer {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (session.traceBeats.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                session.traceBeats.takeLast(24).forEach { beat ->
                                    when (beat) {
                                        is TraceBeat.Note -> Text(
                                            text = beat.text,
                                            fontSize = 12.5.sp,
                                            lineHeight = 19.sp,
                                            color = c.text2,
                                        )
                                        is TraceBeat.Call -> {
                                            val status = when {
                                                beat.ms == 0L && !beat.ok -> tr("Running", "قيد التنفيذ")
                                                beat.ok -> tr("Succeeded", "نجح")
                                                else -> tr("Failed", "فشل")
                                            }
                                            Text(
                                                text = "\u2066${beat.tool}\u2069${if (beat.ms == 0L && !beat.ok) "" else " · ${beat.ms}ms"} · $status",
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = c.textSub,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            if (steps.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    steps.takeLast(12).forEach { step ->
                                        Text(
                                            text = "• ${step.text}",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = c.textSub,
                                        )
                                    }
                                }
                            }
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
                            }
                        }
                        if (session.isActive && session.traceBeats.isEmpty()) {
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

/** Post-reply compact bar holding the saved trace with one copy action. */
@Composable
fun SavedThinkingBar(
    thinkingTrace: String,
    steps: List<StepLog> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val clean = thinkingTrace.trim()
    if (clean.isEmpty()) return
    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable(clean.hashCode()) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val fullText = remember(clean, steps) {
        buildString {
            if (steps.isNotEmpty()) {
                appendLine(tr("Steps:", "الخطوات:"))
                steps.forEach { appendLine("• ${it.text}") }
                appendLine()
            }
            appendLine(tr("Reasoning:", "التفكير:"))
            appendLine(clean)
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
                        label = tr("Copy trace", "نسخ سجل التنفيذ"),
                        onClick = { copyToClipboard(context, fullText.ifEmpty { clean }) },
                        modifier = Modifier.testTag("copy_saved_thinking_button"),
                    )
                    Spacer(Modifier.weight(1f))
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
