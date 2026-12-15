package com.lamsa.agent.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ToolBadgeStatus {
    RUNNING,
    SUCCEEDED,
    BLOCKED,
    FAILED,
}

/** Real-time badge emitted whenever a native tool or MCP server tool runs during a turn. */
data class LiveToolBadgeEvent(
    val id: String,
    val toolName: String,
    val source: String,
    val status: ToolBadgeStatus,
    val detail: String = "",
    val durationMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
)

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
    val isActive: Boolean = false,
    val thinkingText: String = "",
    val answerPreview: String = "",
    val phaseLabel: String = "",
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long? = null,
    val toolBadges: List<LiveToolBadgeEvent> = emptyList(),
    val activeSlashCommand: ParsedSlashCommand? = null,
) {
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

    fun registerAbortHook(hook: (() -> Unit)?) {
        abortHook = hook
    }

    fun startRun(slashCommand: ParsedSlashCommand? = null, initialPhase: String = "") {
        _state.value = SovereignSessionState(
            isActive = true,
            thinkingText = "",
            answerPreview = "",
            phaseLabel = initialPhase,
            startedAtMs = clock(),
            finishedAtMs = null,
            toolBadges = emptyList(),
            activeSlashCommand = slashCommand,
        )
    }

    fun setPhase(label: String) {
        _state.update { s -> if (!s.isActive) s else s.copy(phaseLabel = label) }
    }

    fun appendThinking(delta: String) {
        if (delta.isEmpty()) return
        _state.update { s ->
            s.copy(
                isActive = true,
                startedAtMs = if (s.startedAtMs == 0L) clock() else s.startedAtMs,
                thinkingText = s.thinkingText + delta,
            )
        }
    }

    fun appendAnswer(delta: String) {
        if (delta.isEmpty()) return
        _state.update { s -> s.copy(answerPreview = s.answerPreview + delta) }
    }

    fun resetAnswerTurn() {
        _state.update { s -> s.copy(answerPreview = "") }
    }

    fun recordToolBadge(event: LiveToolBadgeEvent) {
        _state.update { s ->
            val idx = s.toolBadges.indexOfFirst { it.id == event.id }
            val updated = if (idx >= 0) {
                s.toolBadges.toMutableList().apply { this[idx] = event }
            } else {
                s.toolBadges + event
            }
            s.copy(toolBadges = updated.takeLast(24))
        }
    }

    fun setActiveSlashCommand(command: ParsedSlashCommand?) {
        _state.update { it.copy(activeSlashCommand = command) }
    }

    fun finishRun() {
        val now = clock()
        _state.update { s ->
            if (!s.isActive) s else s.copy(isActive = false, phaseLabel = "", finishedAtMs = now)
        }
        abortHook = null
    }

    fun abortImmediately() {
        abortHook?.invoke()
        finishRun()
    }

    fun clear() {
        abortHook = null
        _state.value = SovereignSessionState()
    }
}
