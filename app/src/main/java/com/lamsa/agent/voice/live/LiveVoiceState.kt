package com.lamsa.agent.voice.live

/**
 * The live-voice session's state and events, pure so they are testable: [LiveVoiceEngine] feeds the events,
 * the UI only draws [LiveVoiceState]. A turn is one exchange: what was heard (input transcription) and what
 * was answered (output transcription / model text), both reported by the server — never guessed.
 */
enum class LivePhase { IDLE, CONNECTING, LIVE, RECONNECTING, ERROR }

data class LiveVoiceState(
    val phase: LivePhase = LivePhase.IDLE,
    /** The model is currently speaking (output audio is being written). */
    val speaking: Boolean = false,
    /** What was heard of the user in this turn, so far. */
    val userText: String = "",
    /** What the model answered in this turn, so far. */
    val replyText: String = "",
    val error: String? = null,
    /** Reconnect attempts since the last live session (resets on [LiveEvent.Ready]). */
    val attempt: Int = 0,
) {
    /** True while the session owns the mic (connecting, live, or waiting to reconnect). */
    val active: Boolean get() = phase == LivePhase.CONNECTING || phase == LivePhase.LIVE || phase == LivePhase.RECONNECTING
}

sealed interface LiveEvent {
    /** The socket is being opened. */
    data object Dialing : LiveEvent

    /** Setup accepted: audio flows both ways from now on. */
    data object Ready : LiveEvent

    /** The model's turn was interrupted (barge-in): its audio is dropped. */
    data object BargeIn : LiveEvent

    /** Input transcription of the user's speech, as far as heard. */
    data class UserHeard(val text: String) : LiveEvent

    /** Output transcription or model text of the answer, so far. */
    data class ReplyHeard(val text: String) : LiveEvent

    /** A turn ended; [userText] and [replyText] are the finished texts of it. */
    data class TurnDone(val userText: String, val replyText: String) : LiveEvent

    /** The socket dropped; a reconnect with backoff follows. */
    data class Dropped(val reason: String?) : LiveEvent

    /** A non-recoverable failure (bad key, no model, no permission). */
    data class Failed(val reason: String) : LiveEvent

    /** The user stopped the session. */
    data object Stop : LiveEvent
}

fun reduceLive(state: LiveVoiceState, event: LiveEvent): LiveVoiceState = when (event) {
    LiveEvent.Dialing -> LiveVoiceState(phase = LivePhase.CONNECTING, attempt = state.attempt)
    LiveEvent.Ready -> LiveVoiceState(phase = LivePhase.LIVE)
    LiveEvent.BargeIn -> if (state.phase == LivePhase.LIVE) state.copy(speaking = false) else state
    is LiveEvent.UserHeard -> if (state.phase == LivePhase.LIVE) state.copy(userText = append(state.userText, event.text)) else state
    is LiveEvent.ReplyHeard -> if (state.phase == LivePhase.LIVE) state.copy(replyText = append(state.replyText, event.text)) else state
    is LiveEvent.TurnDone -> LiveVoiceState(phase = LivePhase.LIVE, userText = "", replyText = "")
    is LiveEvent.Dropped -> state.copy(phase = LivePhase.RECONNECTING, speaking = false, attempt = state.attempt + 1)
    is LiveEvent.Failed -> LiveVoiceState(phase = LivePhase.ERROR, error = event.reason, attempt = 0)
    LiveEvent.Stop -> LiveVoiceState()
}

private fun append(soFar: String, next: String): String =
    when {
        next.isBlank() -> soFar
        soFar.isBlank() -> next.trim()
        soFar.endsWith(next.trim()) -> soFar
        else -> "$soFar ${next.trim()}"
    }

/**
 * Reconnect delay after the nth drop: 1s, 2s, 4s, … capped at [CAP_MS]; 0 for a first dial. Pure, so the
 * schedule is tested; jitter is added by the caller.
 */
object LiveBackoff {
    const val BASE_MS = 1_000L
    const val CAP_MS = 30_000L

    fun delayMs(attempt: Int, base: Long = BASE_MS, cap: Long = CAP_MS): Long =
        if (attempt <= 0) 0L else (base shl (attempt - 1).coerceAtMost(20)).coerceAtMost(cap)
}
