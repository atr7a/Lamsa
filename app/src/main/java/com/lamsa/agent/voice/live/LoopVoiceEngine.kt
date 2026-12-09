package com.lamsa.agent.voice.live

import android.content.Context
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.Source
import com.lamsa.agent.app.voiceLanguageNow
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.vision.live.VisionFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

/**
 * The universal live voice: a continuous listen → ask → speak loop over the chat's normal pipeline, so it
 * works with every provider the app talks to (ChatGPT, API key, Claude, Grok, compatible servers — not only
 * Gemini's realtime socket). The user speaks, the question runs like a typed one ([Source.APP]), and the
 * newest answer is read aloud with the app's own reader. The loop is half-duplex: while the answer is being
 * read the mic rests, so the reader is never heard as a question. When the live camera is on, the user's
 * spoken question goes with the newest frame attached (one frame, through the normal attachment path).
 */
class LoopVoiceEngine(
    private val context: Context,
    private var conversationId: Long?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(LiveVoiceState())
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)
    private var recognizer: com.lamsa.agent.voice.VoiceRecognizer? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        _state.value = LiveVoiceState(phase = LivePhase.LIVE)
        recognizer = com.lamsa.agent.voice.VoiceRecognizer(
            context,
            onText = { text -> onUserText(text) },
            onPartial = { partial ->
                if (partial.isNotBlank()) _state.value = _state.value.copy(userText = partial)
            },
            onInterrupted = {},
            onAudioActivity = {},
        )
        listen()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        recognizer?.destroy()
        recognizer = null
        com.lamsa.agent.app.ReadAloud.stop()
        _state.value = reduceLive(_state.value, LiveEvent.Stop)
    }

    private fun listen() {
        if (!running.get()) return
        scope.launch {
            val language = runCatching { AppGraph.voiceLanguageNow() }.getOrDefault(com.lamsa.agent.app.VoiceLanguage.SYSTEM)
            val tag = com.lamsa.agent.voice.speechLanguageTag(language, Locale.getDefault())
            _state.value = _state.value.copy(replyText = "", userText = "")
            recognizer?.start(tag)
        }
    }

    private fun onUserText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || !running.get()) return
        scope.launch {
            val conv = conversationId ?: runCatching { AppGraph.chats.createConversation(tr("Live voice")) }.getOrNull()
            if (conv == null) return@launch
            conversationId = conv
            _state.value = _state.value.copy(userText = clean)
            val lastId = runCatching { AppGraph.chats.messages(conv).first().maxOfOrNull { it.id } ?: 0L }.getOrDefault(0L)
            val attachments = frameAttachment()
            val launched = runCatching {
                AppGraph.runner.send(conv, clean, Source.APP, attachments)
            }.getOrDefault(false)
            if (!launched) {
                speak(tr("I could not start that — try again"))
                return@launch
            }
            val reply = awaitReply(conv, lastId)
            _state.value = _state.value.copy(replyText = reply ?: "", userText = "")
            if (reply.isNullOrBlank()) {
                listen()
            } else {
                speak(reply)
            }
        }
    }

    /** Waits for a newer assistant message (the run's reply); up to [REPLY_TIMEOUT_MS], then gives up quietly. */
    private suspend fun awaitReply(conv: Long, lastId: Long): String? = try {
        withTimeout(REPLY_TIMEOUT_MS) {
            AppGraph.chats.messages(conv).first { list ->
                list.any { it.id > lastId && it.role == MessageRole.ASSISTANT }
            }.last { it.id > lastId && it.role == MessageRole.ASSISTANT }.text
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** The newest live-camera frame as a one-frame attachment (a copy through the normal path, declared). */
    private suspend fun frameAttachment(): List<Attachment> {
        val jpeg = VisionFeed.latest() ?: return emptyList()
        return runCatching {
            val dir = File(context.filesDir, com.lamsa.agent.chat.AttachmentFiles.DIR).apply { mkdirs() }
            val file = File(dir, "live-${System.currentTimeMillis()}.jpg")
            file.writeBytes(jpeg)
            listOf(Attachment.image(file.name))
        }.getOrDefault(emptyList())
    }

    private fun speak(text: String) {
        scope.launch {
            val language = runCatching { AppGraph.voiceLanguageNow() }.getOrDefault(VoiceLangDefault)
            com.lamsa.agent.app.ReadAloud.speak(context, text, language.tag ?: Locale.getDefault().toLanguageTag())
            com.lamsa.agent.app.ReadAloud.speaking.first { !it }
            delay(200)
            listen()
        }
    }

    companion object {
        private const val REPLY_TIMEOUT_MS = 180_000L
        private val VoiceLangDefault = com.lamsa.agent.app.VoiceLanguage.SYSTEM
    }
}
