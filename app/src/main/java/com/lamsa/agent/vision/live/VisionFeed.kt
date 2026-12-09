package com.lamsa.agent.vision.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * The one in-memory frame the live camera session keeps: every new frame overwrites the last, so there is
 * never a queue, a history or a recording. Consumers ([com.lamsa.agent.voice.live.LiveVoiceEngine], the
 * universal loop) read [latest] — a JPEG already scaled to the policy's size.
 */
object VisionFeed {
    private val frame = AtomicReference<ByteArray?>(null)
    private val _active = MutableStateFlow(false)

    /** True while a live camera session holds the camera. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun latest(): ByteArray? = frame.get()

    fun put(jpeg: ByteArray) = frame.set(jpeg)

    fun clear() = frame.set(null)

    /** Whether anything consumes frames right now (the chat is in front); drives the frame rate. */
    fun consumers(): Boolean = com.lamsa.agent.app.AppGraph.uiVisible.value

    internal fun setActive(on: Boolean) {
        _active.value = on
        if (!on) clear()
    }
}
