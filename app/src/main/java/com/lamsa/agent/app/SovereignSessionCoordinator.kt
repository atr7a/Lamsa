package com.lamsa.agent.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class ToolBadgeStatus {
    RUNNING,
    SUCCEEDED,
    BLOCKED,
    FAILED,
    CANCELLED,
    DECLINED,
}

enum class RunCompletionStatus {
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

/** Real-time badge emitted whenever a native tool or MCP server tool runs during a turn. */
data class LiveToolBadgeEvent(
    val id: String,
    val toolName: String,
    val source: String,
    val status: ToolBadgeStatus,
    val detail: String = "",
    val args: String = "",
    val durationMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val detailRef: ExecutionDetail? = null,
    val command: String? = null,
    val cwd: String? = null,
    val stdout: String? = null,
    val stderr: String? = null,
    val exitCode: Int? = null,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val output: String = "",
)

data class ExecutionDetail(
    val kind: ExecutionKind,
    val command: String? = null,
    val cwd: String? = null,
    val stdout: String? = null,
    val stderr: String? = null,
    val exitCode: Int? = null,
    val path: String? = null,
    val timedOut: Boolean = false,
    val cancelled: Boolean = false,
)

enum class ExecutionKind {
    THINK,
    TERMINAL,
    FILE,
    SEARCH,
    DEVICE,
    OTHER,
}

object ToolExecutionStatusClassifier {
    private val terminalHeader = Regex("""^exit=(-?\d+)(?:\s+timedOut=(true|false))?(?:\s+cancelled=(true|false))?\s+\(\d+ms\)$""")

    fun classify(toolName: String, output: String): ToolBadgeStatus {
        val firstLine = output.lineSequence().firstOrNull().orEmpty().trim()
        if (firstLine.equals("DECLINED by user", ignoreCase = true) ||
            firstLine.equals("rejected by user", ignoreCase = true)) return ToolBadgeStatus.DECLINED
        if (firstLine.startsWith("BLOCKED:", ignoreCase = true)) return ToolBadgeStatus.BLOCKED
        if (firstLine.startsWith("ERROR:", ignoreCase = true)) return ToolBadgeStatus.FAILED
        if (firstLine.isBlank()) return ToolBadgeStatus.FAILED
        if (toolName == "terminal_run") {
            val header = terminalHeader.matchEntire(firstLine) ?: return ToolBadgeStatus.FAILED
            val code = header.groupValues[1].toIntOrNull() ?: return ToolBadgeStatus.FAILED
            if (header.groupValues[3].equals("true", ignoreCase = true)) return ToolBadgeStatus.CANCELLED
            if (header.groupValues[2].equals("true", ignoreCase = true)) return ToolBadgeStatus.FAILED
            return if (code == 0) ToolBadgeStatus.SUCCEEDED else ToolBadgeStatus.FAILED
        }
        return ToolBadgeStatus.SUCCEEDED
    }
}

sealed class TraceBeat {
    data class Note(val text: String) : TraceBeat()
    data class Call(
        val id: String,
        val tool: String,
        val args: String,
        val ms: Long,
        val ok: Boolean,
        val detailRef: ExecutionDetail? = null,
        val timestampMs: Long = System.currentTimeMillis(),
        val status: ToolBadgeStatus = when {
            ms == 0L && !ok -> ToolBadgeStatus.RUNNING
            ok -> ToolBadgeStatus.SUCCEEDED
            else -> ToolBadgeStatus.FAILED
        },
        val output: String = "",
        val source: String = "",
        val detailText: String = "",
    ) : TraceBeat()
}

object TraceBeatReducer {
    private val noteSeparators = Regex("[\\p{P}\\p{S}\\s]+")
    private val displayWhitespace = Regex("\\s+")

    fun normalizeNote(text: String): String =
        text.lowercase(Locale.ROOT).replace(noteSeparators, " ").trim()

    fun appendNoteDelta(beats: List<TraceBeat>, delta: String): List<TraceBeat> {
        if (delta.isEmpty()) return beats
        val cleanDelta = delta.replace(displayWhitespace, " ")
        if (cleanDelta.isBlank()) return beats
        val lastNoteIndex = beats.indexOfLast { it is TraceBeat.Note }
        val lastNote = beats.getOrNull(lastNoteIndex) as? TraceBeat.Note
        if (lastNote != null && lastNoteIndex == beats.lastIndex) {
            val combined = (lastNote.text + cleanDelta).replace(displayWhitespace, " ").trim()
            val previousNote = beats.subList(0, lastNoteIndex)
                .asReversed()
                .firstNotNullOfOrNull { it as? TraceBeat.Note }
            if (previousNote != null && normalizeNote(combined) == normalizeNote(previousNote.text)) return beats
            return beats.toMutableList().apply { this[lastNoteIndex] = TraceBeat.Note(combined) }
        }
        val incoming = TraceBeat.Note(cleanDelta.trim())
        if (lastNote != null && normalizeNote(lastNote.text) == normalizeNote(cleanDelta.trim())) return beats
        return beats + incoming
    }

    fun upsertCall(beats: List<TraceBeat>, call: TraceBeat.Call): List<TraceBeat> {
        val existingIndex = beats.indexOfFirst { it is TraceBeat.Call && it.id == call.id }
        return if (existingIndex < 0) {
            beats + call
        } else {
            beats.toMutableList().apply { this[existingIndex] = call }
        }
    }
}

/** Structured slash command entity displayed as a colored pill inside the composer and chat stream. */
data class ParsedSlashCommand(
    val command: String,
    val skillName: String,
    val arguments: String,
    val instructions: String,
    val badgeColorHex: Long = 0xFF6D28D9L,
    val sourceRepo: String? = null,
)

data class SovereignSessionState(
    val runId: Long? = null,
    val isActive: Boolean = false,
    val thinkingText: String = "",
    val answerPreview: String = "",
    val phaseLabel: String = "",
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long? = null,
    val completionStatus: RunCompletionStatus? = null,
    val traceBeats: List<TraceBeat> = emptyList(),
    val activeSlashCommand: ParsedSlashCommand? = null,
) {
    val activeCallCount: Int get() = traceBeats.count {
        it is TraceBeat.Call && it.status == ToolBadgeStatus.RUNNING
    }
    fun elapsedMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (startedAtMs <= 0L) return 0L
        val end = finishedAtMs ?: nowMs
        return (end - startedAtMs).coerceAtLeast(0L)
    }
}

/**
 * Coordinates live streaming thinking traces, real-time MCP/tool badges, elapsed timer state,
 * active slash command pills, and immediate stream cancellation across ChatViewModel, AgentRunner, and UI.
 */
class SovereignSessionCoordinator(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(SovereignSessionState())
    val state: StateFlow<SovereignSessionState> = _state.asStateFlow()

    @Volatile
    private var abortHook: (() -> Unit)? = null
    @Volatile
    private var abortHookRunId: Long? = null
    @Volatile
    private var expectedRunId: Long? = null

    fun registerAbortHook(runId: Long? = null, hook: (() -> Unit)?) {
        abortHook = hook
        abortHookRunId = runId
    }

    fun reserveRun(runId: Long) {
        expectedRunId = runId
        _state.value = SovereignSessionState(runId = runId)
    }

    fun startRun(slashCommand: ParsedSlashCommand? = null, initialPhase: String = "", runId: Long? = null) {
        if (runId != null && expectedRunId != runId) return
        _state.value = SovereignSessionState(
            runId = runId,
            isActive = true,
            thinkingText = "",
            answerPreview = "",
            phaseLabel = initialPhase,
            startedAtMs = clock(),
            finishedAtMs = null,
            completionStatus = null,
            activeSlashCommand = slashCommand,
        )
    }

    fun setPhase(label: String, runId: Long? = null) {
        _state.update { s -> if (!s.isActive || (runId != null && s.runId != runId)) s else s.copy(phaseLabel = label) }
    }

    fun appendThinking(delta: String, runId: Long? = null) {
        if (delta.isEmpty()) return
        _state.update { s ->
            if (runId != null && s.runId != runId) return@update s
            s.copy(
                isActive = true,
                startedAtMs = if (s.startedAtMs == 0L) clock() else s.startedAtMs,
                thinkingText = s.thinkingText + delta,
                traceBeats = TraceBeatReducer.appendNoteDelta(s.traceBeats, delta),
            )
        }
    }

    /** The model's sentence ahead of its tool calls: one note, replacing its streamed reasoning tail if equal. */
    fun addNarration(text: String, runId: Long? = null) {
        if (text.isBlank()) return
        _state.update { s ->
            if (runId != null && s.runId != runId) return@update s
            val last = s.traceBeats.lastOrNull() as? TraceBeat.Note
            if (last != null && TraceBeatReducer.normalizeNote(last.text) == TraceBeatReducer.normalizeNote(text)) s
            else s.copy(traceBeats = s.traceBeats + TraceBeat.Note(text))
        }
    }

    fun appendAnswer(delta: String, runId: Long? = null) {
        if (delta.isEmpty()) return
        _state.update { s ->
            if (runId != null && s.runId != runId) s else s.copy(answerPreview = s.answerPreview + delta)
        }
    }

    fun resetAnswerTurn(runId: Long? = null) {
        _state.update { s ->
            if (runId != null && s.runId != runId) s else s.copy(answerPreview = "")
        }
    }

    fun recordToolBadge(event: LiveToolBadgeEvent, runId: Long? = null) {
        _state.update { s ->
            if (runId != null && s.runId != runId) return@update s
            val call = TraceBeat.Call(
                id = event.id,
                tool = event.toolName,
                args = event.args,
                ms = if (event.status == ToolBadgeStatus.RUNNING) 0L else event.durationMs.coerceAtLeast(1L),
                ok = event.status == ToolBadgeStatus.SUCCEEDED,
                status = event.status,
                detailRef = event.detailRef,
                timestampMs = event.timestampMs,
                output = event.output,
                source = event.source,
                detailText = event.detail,
            )
            s.copy(traceBeats = TraceBeatReducer.upsertCall(s.traceBeats, call))
        }
    }

    fun setActiveSlashCommand(command: ParsedSlashCommand?) {
        _state.update { it.copy(activeSlashCommand = command) }
    }

    fun finishRun(
        runId: Long? = null,
        completionStatus: RunCompletionStatus = RunCompletionStatus.SUCCEEDED,
    ) {
        if (runId != null && expectedRunId != runId) return
        val now = clock()
        _state.update { s ->
            if (runId != null && s.runId != null && s.runId != runId) return@update s
            s.copy(
                isActive = false,
                phaseLabel = "",
                finishedAtMs = if (s.startedAtMs > 0L) now else s.finishedAtMs,
                completionStatus = completionStatus,
                traceBeats = s.traceBeats.map { beat ->
                    if (beat is TraceBeat.Call && beat.status == ToolBadgeStatus.RUNNING) {
                        val cancelled = completionStatus == RunCompletionStatus.CANCELLED
                        beat.copy(
                            status = if (cancelled) ToolBadgeStatus.CANCELLED else ToolBadgeStatus.FAILED,
                            output = beat.output.ifBlank {
                                beat.detailText.ifBlank { "Run ended before the tool returned." }
                            },
                        )
                    } else {
                        beat
                    }
                },
            )
        }
        if (runId == null || abortHookRunId == runId) {
            abortHook = null
            abortHookRunId = null
        }
        if (runId == null || expectedRunId == runId) expectedRunId = null
    }

    fun abortImmediately(runId: Long? = null) {
        if (runId == null || abortHookRunId == null || abortHookRunId == runId) abortHook?.invoke()
        _state.update { state ->
            if (runId != null && state.runId != runId) return@update state
            state.copy(
                traceBeats = state.traceBeats.map { beat ->
                    if (beat is TraceBeat.Call && beat.status == ToolBadgeStatus.RUNNING) {
                        beat.copy(
                            status = ToolBadgeStatus.CANCELLED,
                            output = beat.output.ifBlank {
                                beat.detailText.ifBlank { "Run stopped before the tool returned." }
                            },
                        )
                    } else {
                        beat
                    }
                },
            )
        }
        finishRun(runId, RunCompletionStatus.CANCELLED)
    }

    fun clear() {
        abortHook = null
        abortHookRunId = null
        expectedRunId = null
        _state.value = SovereignSessionState()
    }
}
