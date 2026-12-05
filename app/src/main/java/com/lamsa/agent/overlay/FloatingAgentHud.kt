package com.lamsa.agent.overlay

import com.lamsa.agent.core.ExecutionPath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

enum class HudExecutionMode {
    DIRECT_INTERNAL_ONE_STEP,
    HYBRID_INTENT_PLUS_TAP,
    VISUAL_SCREEN_CONTROL,
}

data class FloatingHudState(
    val visible: Boolean = false,
    val paused: Boolean = false,
    val takeoverRequested: Boolean = false,
    val cancelled: Boolean = false,
    val mode: HudExecutionMode = HudExecutionMode.DIRECT_INTERNAL_ONE_STEP,
    val currentStepLabel: String = "",
)

/**
 * Floating HUD state controller & Pause/Resume coordinator:
 * clearly distinguishes Direct Internal 1-step execution from Visual Screen Control,
 * and exposes Pause / Resume / Human Takeover / Cancel controls.
 */
class FloatingAgentHudController {
    private val _state = MutableStateFlow(FloatingHudState())
    val state: StateFlow<FloatingHudState> = _state.asStateFlow()

    fun showStep(path: ExecutionPath, label: String) {
        val mode = when (path) {
            ExecutionPath.DIRECT_INTERNAL -> HudExecutionMode.DIRECT_INTERNAL_ONE_STEP
            ExecutionPath.HYBRID_INTENT_PLUS_TAP -> HudExecutionMode.HYBRID_INTENT_PLUS_TAP
            ExecutionPath.GUI_VISION -> HudExecutionMode.VISUAL_SCREEN_CONTROL
        }
        _state.value = _state.value.copy(
            visible = true,
            cancelled = false,
            mode = mode,
            currentStepLabel = label,
        )
    }

    fun pause() {
        _state.value = _state.value.copy(paused = true)
    }

    fun resume() {
        _state.value = _state.value.copy(paused = false, takeoverRequested = false)
    }

    fun requestManualTakeover() {
        _state.value = _state.value.copy(paused = true, takeoverRequested = true)
    }

    fun cancel() {
        _state.value = _state.value.copy(paused = false, cancelled = true, visible = false)
    }

    fun dismiss() {
        _state.value = FloatingHudState()
    }

    /** Suspends the agent loop cleanly while the user has paused or taken over manually. */
    suspend fun awaitIfPaused() {
        if (_state.value.paused && !_state.value.cancelled) {
            _state.first { !it.paused || it.cancelled }
        }
    }

    companion object {
        fun modeBadge(mode: HudExecutionMode, arabic: Boolean = false): String = when (mode) {
            HudExecutionMode.DIRECT_INTERNAL_ONE_STEP ->
                if (arabic) "تنفيذ داخلي مباشر (خطوة واحدة)" else "Direct Internal (1-Step)"
            HudExecutionMode.HYBRID_INTENT_PLUS_TAP ->
                if (arabic) "قفز مباشر بـ Intent + نقرة" else "Hybrid Intent + Tap"
            HudExecutionMode.VISUAL_SCREEN_CONTROL ->
                if (arabic) "تنفيذ بصري على الشاشة" else "Visual Screen Control"
        }
    }
}
