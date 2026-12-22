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
import com.lamsa.agent.app.ExecutionKind
import com.lamsa.agent.app.RunCompletionStatus
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.chat.StepState
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import java.util.Locale

private const val MAX_PREVIEW_LINES = 8

private sealed class TraceRowItem {
    data class Note(val id: String, val text: String) : TraceRowItem()
    data class SingleCall(val call: TraceBeat.Call) : TraceRowItem()
    data class DeviceGroup(val id: String, val calls: List<TraceBeat.Call>) : TraceRowItem()
}

/**
 * Compact collapsible live thinking indicator:
 * - Default collapsed single line (e.g. "Inspecting device · 3 steps · 4.1s" -> "Done · 4s").
 * - Stop stays in the composer; the trace card is a read-only inspection surface.
 * - Deduplicates calls by `callId` and groups consecutive device-inspection calls.
 * - Tapping a step reveals 3 layers only: concise app-derived summary, mono command,
 *   and first 8 output lines with "More" (or full raw output when [showRawToolOutput] is true).
 */
@Composable
fun LiveThinkingTraceCard(
    session: SovereignSessionState,
    onStop: () -> Unit = {},
    steps: List<StepLog> = emptyList(),
    showRawToolOutput: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Deduplicate calls strictly by callId keeping latest status/details in first-seen order.
    val uniqueCalls = remember(session.traceBeats) { deduplicateCalls(session.traceBeats) }
    val latestNote = remember(session.traceBeats) {
        session.traceBeats.filterIsInstance<TraceBeat.Note>()
            .map { it.text.trim() }
            .lastOrNull { it.isNotBlank() }
    }
    // Keep thought notes and tool calls in the order the agent emitted them. Tool-call status
    // updates replace the original row in place; they never create a second timeline entry.
    val timelineBeats = remember(session.traceBeats) { deduplicateTraceBeats(session.traceBeats) }
    val hasContent = session.isActive || uniqueCalls.isNotEmpty() || latestNote != null || steps.isNotEmpty()
    if (!hasContent) return

    val c = pu
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(session.runId) {
        expanded = false
    }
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
    val timerText = String.format(Locale.US, "%.1f", elapsedSec)
    val doneSec = elapsedSec.toLong()
    val groupedRows = remember(timelineBeats, session.runId) { groupTraceBeats(timelineBeats, session.runId) }
    val activeIntentLabel = remember(uniqueCalls, session.phaseLabel, latestNote) {
        val activeCall = uniqueCalls.lastOrNull { it.status == ToolBadgeStatus.RUNNING }
        when {
            activeCall != null && isDeviceInspectionCall(activeCall) -> tr("Inspecting device", "فحص الجهاز")
            activeCall != null -> toolActivityLabel(activeCall.tool)
            session.phaseLabel.isNotBlank() -> session.phaseLabel
            !latestNote.isNullOrBlank() -> latestNote.take(56)
            else -> tr("Working", "جارٍ العمل")
        }
    }

    // Keep the live header focused on the current activity. A tool-call count is
    // not the same thing as a user-visible task-step count, so do not present it as one.
    val headerLabel = when {
        session.isActive -> tr(
            "$activeIntentLabel · ${timerText}s",
            "$activeIntentLabel · ${timerText}ث",
        )
        session.completionStatus == RunCompletionStatus.CANCELLED -> tr("Cancelled · ${doneSec}s", "أُوقف · ${doneSec}ث")
        session.completionStatus == RunCompletionStatus.FAILED -> tr("Failed · ${doneSec}s", "فشل · ${doneSec}ث")
        else -> tr("Done · ${doneSec}s", "تم · ${doneSec}ث")
    }

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface.copy(alpha = 0.72f))
            .border(1.dp, c.lineSoft, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .testTag("live_thinking_header")
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            }
            Text(
                text = headerLabel,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = c.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                if (expanded) PuIcons.ChevronUp else PuIcons.ChevronDown,
                contentDescription = if (expanded) tr("Collapse trace", "طي سجل التنفيذ") else tr("Expand trace", "فتح سجل التنفيذ"),
                tint = c.textSub,
                modifier = Modifier.size(15.dp),
            )
        }

        AnimatedVisibility(visible = expanded, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))

                if (groupedRows.isNotEmpty()) {
                    groupedRows.forEach { row ->
                        when (row) {
                            is TraceRowItem.Note -> TraceNoteRow(row)
                            is TraceRowItem.SingleCall -> TraceStepRow(
                                call = row.call,
                                showRawToolOutput = showRawToolOutput,
                                onCopy = { text -> copyToClipboard(context, text) },
                            )
                            is TraceRowItem.DeviceGroup -> DeviceGroupRow(
                                group = row,
                                showRawToolOutput = showRawToolOutput,
                                onCopy = { text -> copyToClipboard(context, text) },
                            )
                        }
                    }
                } else if (steps.isNotEmpty()) {
                    steps.takeLast(12).forEach { step ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = step.text,
                                modifier = Modifier.weight(1f),
                                fontSize = 12.5.sp,
                                color = c.text2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (step.state) {
                                    StepState.RUNNING -> tr("Running", "جارٍ")
                                    StepState.SUCCESS -> tr("Done", "نجح")
                                    StepState.FAILED -> tr("Failed", "فشل")
                                    StepState.CANCELLED -> tr("Cancelled", "أُلغي")
                                    StepState.DECLINED -> tr("Declined", "رُفض")
                                    StepState.WARNING -> tr("Warning", "تنبيه")
                                    StepState.PENDING -> tr("Pending", "بالانتظار")
                                },
                                fontSize = 11.sp,
                                color = if (step.state == StepState.FAILED) c.danger else c.textSub,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceGroupRow(
    group: TraceRowItem.DeviceGroup,
    showRawToolOutput: Boolean,
    onCopy: (String) -> Unit,
) {
    val c = pu
    var groupOpen by rememberSaveable(group.id) { mutableStateOf(false) }
    val totalMs = group.calls.sumOf { it.ms }
    val anyRunning = group.calls.any { it.status == ToolBadgeStatus.RUNNING }
    val anyFailed = group.calls.any { it.status == ToolBadgeStatus.FAILED || it.status == ToolBadgeStatus.BLOCKED }
    val badgeText = when {
        anyRunning -> tr("Running", "جارٍ")
        anyFailed -> tr("Failed", "فشل")
        totalMs > 0L -> "${totalMs}ms"
        else -> tr("Done", "نجح")
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.bg.copy(alpha = 0.4f))
            .border(1.dp, c.lineSoft, RoundedCornerShape(8.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { groupOpen = !groupOpen }
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = tr(
                    "Device inspection (${group.calls.size})",
                    "فحص الجهاز (${group.calls.size})",
                ),
                modifier = Modifier.weight(1f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = badgeText,
                style = MonoStyle,
                fontSize = 11.sp,
                color = if (anyFailed) c.danger else c.textSub,
            )
            Icon(
                if (groupOpen) PuIcons.ChevronUp else PuIcons.ChevronDown,
                contentDescription = null,
                tint = c.textSub,
                modifier = Modifier.size(14.dp),
            )
        }
        AnimatedVisibility(visible = groupOpen, enter = expandVertically(), exit = shrinkVertically()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                group.calls.forEach { call ->
                    TraceStepRow(
                        call = call,
                        showRawToolOutput = showRawToolOutput,
                        onCopy = onCopy,
                    )
                }
            }
        }
    }
}

@Composable
private fun TraceStepRow(
    call: TraceBeat.Call,
    showRawToolOutput: Boolean,
    onCopy: (String) -> Unit,
) {
    val c = pu
    var open by rememberSaveable(call.id) { mutableStateOf(false) }
    var showFullOutput by rememberSaveable(call.id) { mutableStateOf(false) }

    val detail = call.detailRef
    val commandText = detail?.command?.trim().orEmpty()
    val rawStreams = remember(detail?.stdout, detail?.stderr) {
        buildString {
            if (!detail?.stdout.isNullOrBlank()) append(detail?.stdout)
            if (!detail?.stderr.isNullOrBlank()) {
                if (isNotEmpty()) append('\n')
                append(detail?.stderr)
            }
        }.trim()
    }
    val actionTitle = remember(call.tool, commandText) {
        arabicStepVerb(call.tool, commandText)
    }
    val metricOrStatus = when {
        call.status == ToolBadgeStatus.RUNNING -> tr("Running", "جارٍ")
        call.status == ToolBadgeStatus.FAILED -> tr("Failed", "فشل")
        call.status == ToolBadgeStatus.BLOCKED -> tr("Blocked", "محظور")
        call.status == ToolBadgeStatus.CANCELLED -> tr("Cancelled", "أُلغي")
        call.status == ToolBadgeStatus.DECLINED -> tr("Declined", "رُفض")
        call.ms > 0L -> "${call.ms}ms"
        else -> tr("Done", "نجح")
    }
    val summarySentence = remember(call.tool, commandText, rawStreams, call.status, detail?.exitCode) {
        deriveStepSummary(call, commandText, rawStreams)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) { open = !open }
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = actionTitle,
                modifier = Modifier.weight(1f),
                fontSize = 12.5.sp,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metricOrStatus,
                style = MonoStyle,
                fontSize = 11.sp,
                color = when (call.status) {
                    ToolBadgeStatus.FAILED, ToolBadgeStatus.BLOCKED -> c.danger
                    ToolBadgeStatus.SUCCEEDED -> c.textSub
                    else -> c.textSub
                },
            )
        }

        AnimatedVisibility(visible = open, enter = expandVertically(), exit = shrinkVertically()) {
            SelectionContainer {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.text.copy(alpha = 0.045f))
                        .border(1.dp, c.lineSoft, RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Layer 1: App-derived concise result sentence.
                    Text(
                        text = summarySentence,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = c.text2,
                    )

                    // Layer 2: Small monospace real command (when present).
                    if (commandText.isNotBlank()) {
                        Text(
                            text = commandText,
                            style = MonoStyle,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                            color = c.textSub,
                        )
                    }

                    // Layer 3: Output capped at 8 lines unless "More" or showRawToolOutput is enabled.
                    if (rawStreams.isNotBlank()) {
                        val lines = remember(rawStreams) { rawStreams.lines() }
                        val expandAll = showRawToolOutput || showFullOutput || lines.size <= MAX_PREVIEW_LINES
                        val visibleText = remember(lines, expandAll) {
                            if (expandAll) rawStreams else lines.take(MAX_PREVIEW_LINES).joinToString("\n")
                        }
                        Text(
                            text = visibleText,
                            style = MonoStyle,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                            color = c.text2,
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!showRawToolOutput && lines.size > MAX_PREVIEW_LINES) {
                                TraceActionPill(
                                    label = if (showFullOutput) tr("Less", "أقل") else tr("More (${lines.size - MAX_PREVIEW_LINES})", "المزيد (${lines.size - MAX_PREVIEW_LINES})"),
                                    onClick = { showFullOutput = !showFullOutput },
                                    modifier = Modifier.testTag("trace_step_more_button"),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TraceActionPill(
                                label = tr("Copy step", "نسخ الخطوة"),
                                onClick = {
                                    val payload = buildString {
                                        if (commandText.isNotBlank()) appendLine(commandText)
                                        append(rawStreams)
                                    }.trim()
                                    onCopy(payload)
                                },
                                modifier = Modifier.testTag("trace_step_copy_button"),
                            )
                        }
                    } else if (commandText.isNotBlank()) {
                        Row(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.weight(1f))
                            TraceActionPill(
                                label = tr("Copy command", "نسخ الأمر"),
                                onClick = { onCopy(commandText) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TraceNoteRow(note: TraceRowItem.Note) {
    val c = pu
    var expanded by rememberSaveable(note.id) { mutableStateOf(false) }
    val long = note.text.length > 140
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(c.accentSoft.copy(alpha = 0.28f))
            .clickable(role = Role.Button, enabled = long, onClick = { expanded = !expanded })
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.padding(top = 5.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accentText),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = note.text,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = c.text2,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (long) {
                Text(
                    text = if (expanded) tr("Show less", "عرض أقل") else tr("Expand note", "توسيع الملاحظة"),
                    fontSize = 10.5.sp,
                    color = c.accentText,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

internal fun deduplicateTraceBeats(beats: List<TraceBeat>): List<TraceBeat> {
    val output = mutableListOf<TraceBeat>()
    val callPositions = HashMap<String, Int>()
    beats.forEach { beat ->
        when (beat) {
            is TraceBeat.Note -> if (beat.text.isNotBlank()) output += beat
            is TraceBeat.Call -> {
                val position = callPositions[beat.id]
                if (position == null) {
                    callPositions[beat.id] = output.size
                    output += beat
                } else {
                    output[position] = beat
                }
            }
        }
    }
    return output
}

private fun groupTraceBeats(beats: List<TraceBeat>, runId: Long?): List<TraceRowItem> {
    val output = mutableListOf<TraceRowItem>()
    val pendingDevice = mutableListOf<TraceBeat.Call>()
    var noteIndex = 0

    fun flushDevice() {
        if (pendingDevice.size >= 2) {
            output += TraceRowItem.DeviceGroup("dev_${pendingDevice.first().id}", pendingDevice.toList())
        } else if (pendingDevice.size == 1) {
            output += TraceRowItem.SingleCall(pendingDevice.first())
        }
        pendingDevice.clear()
    }

    beats.forEach { beat ->
        when (beat) {
            is TraceBeat.Note -> {
                flushDevice()
                output += TraceRowItem.Note("${runId ?: 0L}_${noteIndex++}", beat.text)
            }
            is TraceBeat.Call -> {
                if (isDeviceInspectionCall(beat)) {
                    pendingDevice += beat
                } else {
                    flushDevice()
                    output += TraceRowItem.SingleCall(beat)
                }
            }
        }
    }
    flushDevice()
    return output
}

internal fun deduplicateCalls(beats: List<TraceBeat>): List<TraceBeat.Call> {
    val ordered = LinkedHashMap<String, TraceBeat.Call>()
    beats.forEach { beat ->
        if (beat is TraceBeat.Call) {
            ordered[beat.id] = beat
        }
    }
    return ordered.values.toList()
}

private fun groupTraceCalls(calls: List<TraceBeat.Call>): List<TraceRowItem> {
    val out = mutableListOf<TraceRowItem>()
    val pendingDevice = mutableListOf<TraceBeat.Call>()

    fun flushDevice() {
        if (pendingDevice.size >= 2) {
            out += TraceRowItem.DeviceGroup(
                id = "dev_${pendingDevice.first().id}",
                calls = pendingDevice.toList(),
            )
        } else if (pendingDevice.size == 1) {
            out += TraceRowItem.SingleCall(pendingDevice.first())
        }
        pendingDevice.clear()
    }

    calls.forEach { call ->
        if (isDeviceInspectionCall(call)) {
            pendingDevice += call
        } else {
            flushDevice()
            out += TraceRowItem.SingleCall(call)
        }
    }
    flushDevice()
    return out
}

internal fun isDeviceInspectionCall(call: TraceBeat.Call): Boolean {
    val name = call.tool.substringAfterLast("__").lowercase(Locale.ROOT)
    val cmd = call.detailRef?.command?.lowercase(Locale.ROOT).orEmpty()
    if (name.startsWith("device_") || name.startsWith("android_")) return true
    if (call.detailRef?.kind == ExecutionKind.DEVICE) return true
    if (name == "terminal_run" || call.detailRef?.kind == ExecutionKind.TERMINAL) {
        return cmd.contains("dumpsys") ||
            cmd.contains("pm list") ||
            cmd.contains("settings get") ||
            cmd.contains("getprop") ||
            cmd.contains("wm size") ||
            cmd.contains("wm density") ||
            cmd.contains("am start")
    }
    return false
}

internal fun arabicStepVerb(rawTool: String, command: String): String {
    val cmd = command.lowercase(Locale.ROOT)
    if (cmd.contains("dumpsys power")) return tr("Read power state", "قرأت حالة الطاقة")
    if (cmd.contains("dumpsys battery")) return tr("Read battery level", "قرأت حالة البطارية")
    if (cmd.contains("pm list")) return tr("Listed installed apps", "قرأت قائمة التطبيقات")
    if (cmd.contains("settings get")) return tr("Read system setting", "قرأت إعداد النظام")
    if (cmd.contains("getprop")) return tr("Read device properties", "قرأت خصائص الجهاز")
    if (cmd.contains("am start")) return tr("Opened system screen", "فتحت شاشة النظام")
    return toolActivityLabel(rawTool)
}

internal fun deriveStepSummary(call: TraceBeat.Call, command: String, rawOutput: String): String {
    val cmd = command.lowercase(Locale.ROOT)
    val detail = call.detailRef
    if (call.status == ToolBadgeStatus.CANCELLED || detail?.cancelled == true) {
        return tr("Step was cancelled.", "أُلغيت هذه الخطوة.")
    }
    if (detail?.timedOut == true) {
        return tr("Step timed out before finishing.", "انتهت مهلة الخطوة قبل اكتمالها.")
    }
    if (call.status == ToolBadgeStatus.DECLINED) {
        return tr("Execution was declined.", "رُفض تنفيذ هذه الخطوة.")
    }
    if (call.status == ToolBadgeStatus.BLOCKED) {
        return tr("Blocked by active policy or mode.", "حُظرت بواسطة السياسة أو الوضع الحالي.")
    }
    if (cmd.contains("dumpsys battery") || cmd.contains("dumpsys power")) {
        val levelRegex = Regex("(?:level|capacity)\\s*[:=]\\s*(\\d{1,3})", RegexOption.IGNORE_CASE)
        val level = levelRegex.find(rawOutput)?.groupValues?.get(1)
        val charging = rawOutput.contains("AC powered: true", ignoreCase = true) ||
            rawOutput.contains("USB powered: true", ignoreCase = true) ||
            rawOutput.contains("status: 2", ignoreCase = true)
        if (level != null) {
            return if (charging) {
                tr("Battery is $level% and charging.", "المستوى $level٪ والجهاز موصول بالشاحن.")
            } else {
                tr("Battery is $level%.", "مستوى البطارية $level٪.")
            }
        }
    }
    if (cmd.contains("pm list")) {
        val count = rawOutput.lineSequence().count { it.trimStart().startsWith("package:") }
        if (count > 0) {
            return tr("Found $count visible packages.", "عدد الحزم الظاهرة $count.")
        }
    }
    if (detail?.exitCode != null) {
        return if (detail.exitCode == 0) {
            tr("Completed cleanly (exit 0).", "اكتملت بنجاح (رمز الخروج 0).")
        } else {
            tr("Finished with exit code ${detail.exitCode}.", "انتهت برمز خروج ${detail.exitCode}.")
        }
    }
    val firstLine = rawOutput.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
    if (!firstLine.isNullOrBlank()) {
        return firstLine.take(120)
    }
    return when (call.status) {
        ToolBadgeStatus.RUNNING -> tr("Running…", "قيد التنفيذ…")
        ToolBadgeStatus.SUCCEEDED -> tr("Completed.", "تم التنفيذ.")
        else -> tr("Did not succeed.", "لم تكتمل الخطوة.")
    }
}

internal fun toolActivityLabel(rawName: String): String {
    val name = rawName.substringAfterLast("__").replace('-', '_').lowercase(Locale.ROOT)
    val labels = mapOf(
        "workspace_create_project" to ("Create project" to "إنشاء مشروع"),
        "workspace_projects" to ("List projects" to "عرض المشاريع"),
        "workspace_list" to ("List project files" to "عرض ملفات المشروع"),
        "workspace_read" to ("Read project file" to "قراءة ملف المشروع"),
        "workspace_write" to ("Write project file" to "كتابة ملف المشروع"),
        "workspace_search" to ("Search project files" to "البحث في ملفات المشروع"),
        "terminal_run" to ("Run command" to "تشغيل أمر"),
        "terminal_session_open" to ("Open terminal session" to "فتح جلسة طرفية"),
        "terminal_session_send" to ("Send terminal input" to "إرسال أمر للطرفية"),
        "git_status" to ("Check Git status" to "فحص حالة Git"),
        "git_diff" to ("Review changes" to "مراجعة التغييرات"),
        "git_commit" to ("Commit changes" to "حفظ التغييرات"),
        "task_queue_update" to ("Update tasks" to "تحديث قائمة المهام"),
        "artifact_build_zip" to ("Build archive" to "إنشاء أرشيف المشروع"),
        "web_search" to ("Search web" to "البحث على الويب"),
        "search_files" to ("Find files" to "العثور على ملفات"),
        "list_dir" to ("List folder" to "عرض محتويات المجلد"),
        "telegram_vault_status" to ("Check Telegram Vault" to "فحص خزنة تيليغرام"),
        "telegram_list_files" to ("Find cloud files" to "البحث عن ملفات سحابية"),
        "telegram_delete_file" to ("Delete cloud file" to "حذف ملف سحابي"),
        "telegram_store_file" to ("Upload cloud file" to "رفع ملف إلى السحابة"),
        "telegram_download_file" to ("Download cloud file" to "تنزيل ملف من السحابة"),
        "telegram_backup_app" to ("Back up Lamsa" to "نسخ لمسة احتياطياً"),
        "telegram_sync_now" to ("Sync Telegram Vault" to "مزامنة خزنة تيليغرام"),
        "telegram_restore_app" to ("Restore Lamsa" to "استعادة لمسة"),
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
            .heightIn(min = 28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(c.surface)
            .border(1.dp, c.lineSoft, RoundedCornerShape(7.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.text,
        )
    }
}
