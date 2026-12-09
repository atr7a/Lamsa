package com.lamsa.agent.vision.live

/**
 * Pure policy of the live camera session, testable: how a frame is sized and how often one is taken. The
 * session is a glance, never a recording: one in-memory frame at a time, no [ImageCapture], no disk.
 */
object LiveVisionPolicy {
    /** The longest side of a sent frame; smaller means faster upload and blurrier text. */
    const val MAX_DIM = 768

    /** JPEG quality: readable text at a fraction of the bytes. */
    const val QUALITY = 65

    /** One frame per second while someone is listening (a live voice session or the chat in front). */
    const val ACTIVE_INTERVAL_MS = 1_000L

    /** Four seconds while nobody consumes frames — the badge is on, the phone is not asked for more. */
    const val IDLE_INTERVAL_MS = 4_000L

    /**
     * Scaled dimensions that keep [width] x [height] inside [MAX_DIM] on the longest side, never upscaled.
     */
    fun scaled(width: Int, height: Int, maxDim: Int = MAX_DIM): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= maxDim || longest <= 0) return width to height
        val scale = maxDim.toFloat() / longest
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }

    /** The gap between frames: fast while a consumer listens, slow while only the badge is on. */
    fun intervalMs(consumerActive: Boolean): Long =
        if (consumerActive) ACTIVE_INTERVAL_MS else IDLE_INTERVAL_MS
}

/** The live session's phases, pure like the voice session's. */
enum class LiveVisionPhase { IDLE, STARTING, LIVE, ERROR }

data class LiveVisionState(
    val phase: LiveVisionPhase = LiveVisionPhase.IDLE,
    val error: String? = null,
    /** Frames captured this session (in memory, overwritten — a count, not a recording). */
    val frames: Long = 0,
)
