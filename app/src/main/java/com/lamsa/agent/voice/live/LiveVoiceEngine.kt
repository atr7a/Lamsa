package com.lamsa.agent.voice.live

import android.content.Context
import android.util.Base64
import com.lamsa.agent.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * The live voice session: a BidiGenerateContent socket with the mic streaming up and the answer streaming
 * down. Reconnects with [LiveBackoff] (reset on each live session); a barge-in empties the answer buffer so
 * the model stops mid-word; each finished turn reports its transcript to [onTurn] (written to the chat by
 * the caller). The model name arrives resolved ([com.lamsa.agent.models.BestModelPurpose.LIVE_VOICE]) and no
 * language is forced. The API key lives only in the socket URL and is never logged.
 */
class LiveVoiceEngine(
    private val context: Context,
    private val http: OkHttpClient,
    private val onToolCall: suspend (LiveServerEvent.ToolCall) -> String,
    private val onTurn: suspend (userText: String, replyText: String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(LiveVoiceState())
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private var ws: WebSocket? = null
    private var audio = LiveAudio()
    private var session = 0
    private val running = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)

    /** The conversation the transcripts go to; set by the caller before [start]. */
    var conversationId: Long? = null

    /**
     * The newest live-camera frame (JPEG ≤ 768 px) when a camera session is on; streamed up one per second
     * while live. Null source or null frame — nothing is sent, the session stays voice-only.
     */
    var frameSource: (() -> ByteArray?)? = null

    fun start(apiKey: String, model: String) {
        if (!running.compareAndSet(false, true)) return
        stopped.set(false)
        _state.value = LiveVoiceState(phase = LivePhase.CONNECTING)
        scope.launch { connectLoop(apiKey, model) }
    }

    /** Ends the session for good: marks the audio stream, closes the socket and releases the mic. */
    fun stop() {
        if (!running.compareAndSet(true, false)) {
            stopped.set(true)
            return
        }
        stopped.set(true)
        _state.value = reduceLive(_state.value, LiveEvent.Stop)
        runCatching { ws?.send(LiveProtocol.audioStreamEnd()) }
        runCatching { ws?.close(1000, "bye") }
        ws = null
        audio.close()
    }

    /** Sends typed text into the session as a user turn. */
    fun sendText(text: String) {
        val t = text.trim()
        if (t.isNotEmpty()) runCatching { ws?.send(LiveProtocol.textTurn(t)) }
    }

    private suspend fun connectLoop(apiKey: String, model: String) {
        var attempt = 0
        while (running.get()) {
            if (attempt > 0) {
                val wait = LiveBackoff.delayMs(attempt) + Random.nextLong(250L)
                withContext(Dispatchers.Default) { delay(wait) }
                if (!running.get()) return
            }
            val id = ++session
            dialOnce(apiKey, model, id)
            if (_state.value.phase == LivePhase.LIVE) attempt = 0 else attempt++
        }
    }

    private suspend fun dialOnce(apiKey: String, model: String, id: Int) {
        val request = Request.Builder()
            .url(LiveProtocol.url(apiKey))
            .header("Origin", "https://generativelanguage.googleapis.com")
            .build()
        val entered = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val socket = http.newWebSocket(request, Listener(id, model, entered))
        ws = socket
        // A dial that never completes must not hold the loop: give it half a minute, then drop it.
        val ok = withContext(Dispatchers.Default) {
            runCatching { kotlinx.coroutines.withTimeout(30_000L) { entered.await() } }.getOrDefault(false)
        }
        if (!ok && running.get()) {
            socket.cancel()
            if (id == session) _state.value = reduceLive(_state.value, LiveEvent.Dropped("no setup"))
        }
    }

    private inner class Listener(
        private val id: Int,
        private val model: String,
        private val entered: kotlinx.coroutines.CompletableDeferred<Boolean>,
    ) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (id != session) return
            webSocket.send(LiveProtocol.setup(model))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (id != session || !running.get()) return
            val events = runCatching { parseServerEvents(text) }.getOrDefault(listOf(LiveServerEvent.Unknown))
            for (event in events) handle(event)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (id != session) return
            audio.close()
            entered.complete(false)
            if (running.get()) _state.value = reduceLive(_state.value, LiveEvent.Dropped(t.message))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (id != session) return
            audio.close()
            entered.complete(false)
            if (running.get()) _state.value = reduceLive(_state.value, LiveEvent.Dropped(reason))
        }

        private fun handle(event: LiveServerEvent) {
            when (event) {
                LiveServerEvent.SetupComplete -> {
                    entered.complete(true)
                    val opened = audio.open(context)
                    if (!opened) {
                        _state.value = reduceLive(_state.value, LiveEvent.Failed(tr("Live voice needs the microphone permission")))
                        stop()
                        return
                    }
                    _state.value = reduceLive(_state.value, LiveEvent.Ready)
                    pumpMic(id)
                    pumpFrames(id)
                }
                is LiveServerEvent.Audio -> scope.launch {
                    val pcm = runCatching {
                        Base64.decode(event.base64, Base64.DEFAULT)
                    }.getOrDefault(ByteArray(0))
                    withContext(Dispatchers.Default) { audio.play(pcm) }
                }
                is LiveServerEvent.Text -> _state.value = reduceLive(_state.value, LiveEvent.ReplyHeard(event.text))
                LiveServerEvent.BargeIn -> {
                    audio.flushOutput()
                    _state.value = reduceLive(_state.value, LiveEvent.BargeIn)
                }
                is LiveServerEvent.InputTranscript -> _state.value = reduceLive(_state.value, LiveEvent.UserHeard(event.text))
                is LiveServerEvent.OutputTranscript -> _state.value = reduceLive(_state.value, LiveEvent.ReplyHeard(event.text))
                LiveServerEvent.TurnComplete -> {
                    val user = _state.value.userText
                    val reply = _state.value.replyText
                    _state.value = reduceLive(_state.value, LiveEvent.TurnDone(user, reply))
                    if (user.isNotBlank() || reply.isNotBlank()) {
                        scope.launch {
                            runCatching { onTurn(user.trim(), reply.trim()) }
                        }
                    }
                }
                is LiveServerEvent.ToolCall -> scope.launch {
                    val output = runCatching { onToolCall(event) }.getOrDefault("ERROR: tool failed")
                    runCatching { ws?.send(LiveProtocol.toolResponse(event.callId, event.name, output)) }
                }
                is LiveServerEvent.GoAway -> Unit
                is LiveServerEvent.ServerError -> {
                    entered.complete(false)
                    _state.value = reduceLive(_state.value, LiveEvent.Failed(event.message))
                    stop()
                }
                LiveServerEvent.Unknown -> Unit
            }
        }
    }

    /** The mic pump: 100 ms chunks up the socket until the session moves on or the engine stops. */
    private fun pumpMic(id: Int) {
        scope.launch {
            val buf = ByteArray(LiveAudio.CHUNK_MS * LiveProtocol.INPUT_SAMPLE_RATE / 1000 * 2)
            while (running.get() && id == session && isActive && _state.value.phase == LivePhase.LIVE) {
                val n = withContext(Dispatchers.Default) { audio.read(buf) }
                if (n <= 0) {
                    delay(20)
                    continue
                }
                val b64 = Base64.encodeToString(buf.copyOf(n), Base64.NO_WRAP)
                if (!runCatching { ws?.send(LiveProtocol.mediaChunk(b64)) ?: false }.getOrDefault(false)) break
            }
        }
    }

    /** The camera pump: one frame per second up the socket while a live camera session feeds [frameSource]. */
    private fun pumpFrames(id: Int) {
        scope.launch {
            while (running.get() && id == session && isActive && _state.value.phase == LivePhase.LIVE) {
                val frame = frameSource?.invoke()
                if (frame != null) {
                    val b64 = Base64.encodeToString(frame, Base64.NO_WRAP)
                    runCatching { ws?.send(LiveProtocol.imageChunk(b64)) }
                }
                delay(1_000L)
            }
        }
    }
}
