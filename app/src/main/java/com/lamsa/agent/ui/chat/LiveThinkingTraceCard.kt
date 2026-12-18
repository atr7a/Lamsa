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
import com.lamsa.agent.app.RunCompletionStatus
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.app.ExecutionKind
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.chat.StepState
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Compact live execution bar that expands on tap:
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
    val hasContent = session.isActive || session.traceBeats.isNotEmpty() || steps.isNotEmpty()
    if (!hasContent) return

    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showAllEvents by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(session.completionStatus) {
        if (session.completionStatus == RunCompletionStatus.SUCCEEDED) expanded = false
        if (session.completionStatus == RunCompletionStatus.FAILED) expanded = true
    }

    LaunchedEffect(session.isActive, session.startedAtMs) {
        while (session.isActive) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
        nowMs = System.currentTimeMillis()
    }

    val elapsedSec = session.elapsedMs(nowMs) / 1000.0
    val timerText = String.format(Locale.US, "%.1fs", elapsedSec)
    val shape = RoundedCornerShape(16.dp)
    val liveRunningBeats = session.traceBeats.count {
        it is TraceBeat.Call && it.status == com.lamsa.agent.app.ToolBadgeStatus.RUNNING
    }
    val liveRunningSteps = steps.count { it.state == StepState.RUNNING }
    val activeCount = maxOf(session.activeCallCount, liveRunningBeats, liveRunningSteps)
    val headerLabel = when {
        session.isActive && activeCount > 0 -> tr(
            "Working · $activeCount active · $timerText",
            "جارٍ العمل · $activeCount نشط · $timerText",
        )
        session.isActive -> tr(
            "Working · $timerText",
            "جارٍ العمل · $timerText",
        )
        session.completionStatus == RunCompletionStatus.CANCELLED -> tr("Cancelled · ${elapsedSec.toLong()}s", "أُوقف · ${elapsedSec.toLong()}ث")
        session.completionStatus == RunCompletionStatus.FAILED -> tr("Failed · ${elapsedSec.toLong()}s", "فشل · ${elapsedSec.toLong()}ث")
        else -> tr("Done · ${elapsedSec.toLong()}s", "تم · ${elapsedSec.toLong()}ث")
    }

    val fullCopyText = remember(headerLabel, session.traceBeats, steps) {
        session.traceBeats.mapNotNull { beat ->
            when (beat) {
                is TraceBeat.Note -> null
                is TraceBeat.Call -> {
                    val result = when {
                        beat.status == com.lamsa.agent.app.ToolBadgeStatus.RUNNING -> tr("Running", "قيد التنفيذ")
                        beat.status == com.lamsa.agent.app.ToolBadgeStatus.SUCCEEDED -> tr("Succeeded", "نجح")
                        beat.status == com.lamsa.agent.app.ToolBadgeStatus.BLOCKED -> tr("Blocked", "محظور")
                        beat.status == com.lamsa.agent.app.ToolBadgeStatus.CANCELLED -> tr("Cancelled", "أُلغي")
                        beat.status == com.lamsa.agent.app.ToolBadgeStatus.DECLINED -> tr("Declined", "رُفض")
                        else -> tr("Failed", "فشل")
                    }
                    "${formatEventTime(beat.timestampMs)} · ${toolActivityLabel(beat.tool)}${if (beat.status == com.lamsa.agent.app.ToolBadgeStatus.RUNNING) "" else " · ${beat.ms}ms"} · $result"
                }
            }
        }.joinToString("\n").ifEmpty {
            buildString {
                if (steps.isNotEmpty()) steps.forEach { appendLine("• ${it.text}") }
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
                val (icon, tint) = when (session.completionStatus) {
                    RunCompletionStatus.CANCELLED -> PuIcons.Close to c.textSub
                    RunCompletionStatus.FAILED -> PuIcons.Alert to c.danger
                    else -> PuIcons.Check to c.success
                }
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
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
                            if (session.traceBeats.size > 5) {
                                TraceActionPill(
                                    label = if (showAllEvents) tr("Show latest five", "عرض آخر خمسة") else tr("Show all activity", "عرض كل الأنشطة"),
                                    onClick = { showAllEvents = !showAllEvents },
                                    modifier = Modifier.testTag("toggle_all_activity_button"),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                session.traceBeats.takeLast(if (showAllEvents) 24 else 5).forEach { beat ->
                                    when (beat) {
                                        is TraceBeat.Note -> Unit
                                        is TraceBeat.Call -> {
                                            val status = when {
                                                beat.status == com.lamsa.agent.app.ToolBadgeStatus.RUNNING -> tr("Running", "قيد التنفيذ")
                                                beat.status == com.lamsa.agent.app.ToolBadgeStatus.SUCCEEDED -> tr("Succeeded", "نجح")
                                                beat.status == com.lamsa.agent.app.ToolBadgeStatus.BLOCKED -> tr("Blocked", "محظور")
                                                beat.status == com.lamsa.agent.app.ToolBadgeStatus.CANCELLED -> tr("Cancelled", "أُلغي")
                                                beat.status == com.lamsa.agent.app.ToolBadgeStatus.DECLINED -> tr("Declined", "رُفض")
                                                else -> tr("Failed", "فشل")
                                            }
                                            Text(
                                                text = "${formatEventTime(beat.timestampMs)} · ${toolActivityLabel(beat.tool)}${if (beat.status == com.lamsa.agent.app.ToolBadgeStatus.RUNNING) "" else " · ${beat.ms}ms"} · $status",
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = c.textSub,
                                            )
                                            beat.detailRef?.let { detail ->
                                                val terminal = detail.kind == ExecutionKind.TERMINAL
                                                if (terminal && (!detail.command.isNullOrBlank() || detail.exitCode != null)) {
                                                    Column(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(c.text.copy(alpha = 0.06f))
                                                            .border(1.dp, c.lineSoft, RoundedCornerShape(10.dp))
                                                            .padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        if (!detail.cwd.isNullOrBlank()) {
                                                            Text(
                                                                text = detail.cwd,
                                                                style = MonoStyle,
                                                                fontSize = 10.5.sp,
                                                                color = c.textSub,
                                                            )
                                                        }
                                                        if (!detail.command.isNullOrBlank()) {
                                                            Text(
                                                                text = "\u2066$ ${detail.command}\u2069",
                                                                style = MonoStyle,
                                                                fontSize = 11.sp,
                                                                color = c.text,
                                                            )
                                                        }
                                                        val streams = buildString {
                                                            if (!detail.stdout.isNullOrBlank()) append(detail.stdout)
                                                            if (!detail.stderr.isNullOrBlank()) {
                                                                if (isNotEmpty()) append('\n')
                                                                append(detail.stderr)
                                                            }
                                                        }.trim()
                                                        if (streams.isNotBlank()) {
                                                            Text(
                                                                text = streams,
                                                                style = MonoStyle,
                                                                fontSize = 11.sp,
                                                                lineHeight = 16.sp,
                                                                color = c.text2,
                                                            )
                                                        }
                                                        Text(
                                                            text = if (detail.cancelled) {
                                                                tr("Cancelled", "أُلغي")
                                                            } else if (detail.timedOut) {
                                                                tr("Timed out", "انتهت المهلة")
                                                            } else if (detail.exitCode != null) {
                                                                tr("Exit code ${detail.exitCode}", "رمز الخروج ${detail.exitCode}")
                                                            } else {
                                                                tr("Exit code unavailable", "رمز الخروج غير متاح")
                                                            },
                                                            style = MonoStyle,
                                                            fontSize = 10.5.sp,
                                                            color = if (detail.cancelled || detail.timedOut || (detail.exitCode ?: 0) != 0) c.danger else c.success,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (steps.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    steps.takeLast(12).forEach { step ->
                                        Text(
                                            text = "• ${step.text} · ${step.state.name.lowercase()}",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = c.textSub,
                                        )
                                    }
                                }
                            }
                        }
                        if (session.isActive && session.traceBeats.isEmpty()) {
                            Text(
                                text = session.phaseLabel.ifBlank {
                                    tr("Working on your request…", "جارٍ العمل على طلبك…")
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

private fun formatEventTime(timestampMs: Long): String =
    if (timestampMs <= 0L) "--:--" else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))

internal fun toolActivityLabel(rawName: String): String {
    val name = rawName.substringAfterLast("__").replace('-', '_').lowercase()
    val labels = mapOf(
        "workspace_create_project" to ("Create project" to "إنشاء مشروع"),
        "workspace_projects" to ("List projects" to "عرض المشاريع"),
        "workspace_list" to ("List project files" to "عرض ملفات المشروع"),
        "workspace_read" to ("Read project file" to "قراءة ملف المشروع"),
        "workspace_write" to ("Write project file" to "كتابة ملف المشروع"),
        "workspace_search" to ("Search project files" to "البحث في ملفات المشروع"),
        "terminal_run" to ("Run terminal command" to "تشغيل أمر طرفية"),
        "terminal_session_open" to ("Open terminal session" to "فتح جلسة طرفية"),
        "terminal_session_send" to ("Send terminal input" to "إرسال أمر للطرفية"),
        "git_status" to ("Check Git status" to "فحص حالة Git"),
        "git_diff" to ("Review code changes" to "مراجعة تغييرات الشيفرة"),
        "git_commit" to ("Create Git commit" to "إنشاء حفظ في Git"),
        "task_queue_update" to ("Update task list" to "تحديث قائمة المهام"),
        "artifact_build_zip" to ("Build project archive" to "إنشاء أرشيف المشروع"),
        "web_search" to ("Search the web" to "البحث على الويب"),
        "search_files" to ("Find files" to "العثور على ملفات"),
        "list_dir" to ("List folder contents" to "عرض محتويات المجلد"),
    )
    val label = labels[name] ?: ("Agent action" to "إجراء الوكيل")
    return tr(label.first, label.second)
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
