package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.RunCompletionStatus
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.chat.NOTE_STEP
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.chat.StepState
import com.lamsa.agent.core.LoopStopReason
import com.lamsa.agent.core.RunEvent
import com.lamsa.agent.core.RunEventKind
import com.lamsa.agent.core.RunEventStatus
import com.lamsa.agent.core.runEventKindForTool
import com.lamsa.agent.core.runEventLinks
import com.lamsa.agent.core.runEventDomains
import com.lamsa.agent.core.runEventTitle

fun stepLogsToRunEvents(steps: List<StepLog>): List<RunEvent> = steps.mapIndexed { index, step ->
    val kind = if (step.toolName == NOTE_STEP) RunEventKind.REASON else if (step.toolName.isBlank()) RunEventKind.TASK else runEventKindForTool(step.toolName)
    val status = when (step.state) {
        StepState.RUNNING, StepState.PENDING -> RunEventStatus.RUNNING
        StepState.SUCCESS -> if (step.output.isNullOrBlank()) RunEventStatus.FAILED else RunEventStatus.OK
        StepState.WARNING, StepState.FAILED, StepState.CANCELLED, StepState.DECLINED -> RunEventStatus.FAILED
    }
    RunEvent(
        id = step.id.ifBlank { "step-${step.startedAtMs ?: index}-${step.toolName.ifBlank { index.toString() }}" },
        kind = kind,
        title = runEventTitle(kind, step.toolName),
        subtitle = step.text,
        status = status,
        output = when {
            step.state == StepState.RUNNING || step.state == StepState.PENDING -> null
            !step.output.isNullOrBlank() -> step.output
            else -> "No output returned."
        },
        domains = step.domains,
        links = step.links,
        timestampMs = step.startedAtMs ?: step.endedAtMs ?: 0L,
        step = index + 1,
        phase = "step",
        request = step.text,
    )
}

fun sessionStateToRunEvents(session: SovereignSessionState): List<RunEvent> {
    if (session.traceBeats.isEmpty()) return stepLogsToRunEvents(emptyList())
    val events = mutableListOf<RunEvent>()
    session.traceBeats.forEachIndexed { index, beat ->
        when (beat) {
            is TraceBeat.Note -> if (beat.text.isNotBlank()) {
                events += RunEvent(
                    id = "note-$index",
                    kind = RunEventKind.REASON,
                    title = runEventTitle(RunEventKind.REASON),
                    subtitle = null,
                    status = RunEventStatus.OK,
                    output = beat.text,
                    timestampMs = session.startedAtMs,
                    step = index + 1,
                    phase = "thought",
                )
            }
            is TraceBeat.Call -> {
                val kind = runEventKindForTool(beat.tool)
                val status = when (beat.status) {
                    ToolBadgeStatus.RUNNING -> RunEventStatus.RUNNING
                    ToolBadgeStatus.SUCCEEDED -> RunEventStatus.OK
                    ToolBadgeStatus.BLOCKED,
                    ToolBadgeStatus.FAILED,
                    ToolBadgeStatus.CANCELLED,
                    ToolBadgeStatus.DECLINED,
                    -> RunEventStatus.FAILED
                }
                val terminalOutput = listOfNotNull(beat.detailRef?.stdout, beat.detailRef?.stderr)
                    .joinToString("\n").ifBlank { null }
                val output = when {
                    beat.status == ToolBadgeStatus.RUNNING -> null
                    beat.output.isNotBlank() -> beat.output
                    terminalOutput != null -> terminalOutput
                    beat.detailText.isNotBlank() -> beat.detailText
                    else -> null
                }
                val links = runEventLinks(beat.args, beat.detailRef?.path)
                events += RunEvent(
                    id = "badge-${beat.id}",
                    kind = kind,
                    title = runEventTitle(kind, beat.tool),
                    subtitle = listOfNotNull(
                        beat.source.ifBlank { null },
                        beat.args.ifBlank { null },
                    ).joinToString(" · "),
                    status = status,
                    output = if (status == RunEventStatus.RUNNING) null else output ?: "No output returned.",
                    domains = runEventDomains(links),
                    links = links,
                    timestampMs = beat.timestampMs,
                    step = index + 1,
                    phase = "tool",
                    request = listOfNotNull(
                        beat.args.ifBlank { null },
                        beat.detailRef?.path,
                        beat.detailRef?.command,
                    ).joinToString("\n").ifBlank { null },
                )
            }
        }
    }
    return events
}

fun sessionStopReason(session: SovereignSessionState): LoopStopReason? = when (session.completionStatus) {
    RunCompletionStatus.SUCCEEDED -> LoopStopReason.COMPLETED
    RunCompletionStatus.FAILED -> LoopStopReason.FAILED
    RunCompletionStatus.CANCELLED -> LoopStopReason.CANCELLED
    null -> null
}
