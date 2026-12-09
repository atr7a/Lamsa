package com.lamsa.agent.voice.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.models.BestModelPurpose
import com.lamsa.agent.models.BestModelResolver
import com.lamsa.agent.ui.MainActivity
import com.lamsa.agent.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * The live voice session as a microphone foreground service: the notification says the mic is open and
 * carries a Stop action. The model is resolved at start ([BestModelPurpose.LIVE_VOICE], bidiGenerateContent
 * only, never hardcoded), transcripts of each turn are written to the conversation, and tool calls run
 * through [LiveToolBridge] (the chat's own deny-by-default executor).
 */
class LiveVoiceService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: LiveVoiceEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (engine == null) begin(intent?.getLongExtra(EXTRA_CONVERSATION, -1L)?.takeIf { it >= 0 })
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("Live voice"), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = notification(tr("Lamsa is listening — its mic is open"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun begin(conversation: Long?) {
        scope.launch {
            val conv = conversation ?: runCatching { AppGraph.chats.createConversation(tr("Live voice")) }.getOrNull()
            val mode = runCatching { AppGraph.settings.authMode.first() }.getOrDefault(AuthMode.CHATGPT)
            val apiKey = runCatching { AppGraph.settings.providerKey(AuthMode.GEMINI).first() }.getOrDefault("")
            if (mode == AuthMode.GEMINI && apiKey.isNotBlank()) {
                beginRealtime(conv, apiKey)
            } else {
                // Every other provider (and Gemini without a bidi model): the listen → ask → speak loop over
                // the chat's own pipeline, so live voice is never tied to one account or one key.
                LoopVoiceEngine(this@LiveVoiceService, conv).start()
            }
        }
    }

    private suspend fun beginRealtime(conv: Long?, apiKey: String) {
        val resolver = BestModelResolver(fetch = { url -> fetchModelList(url, apiKey) })
        val outcome = resolver.best(apiKey, BestModelPurpose.LIVE_VOICE)
        val model = outcome.model
        if (model == null) {
            // No bidi model on the account: the universal loop answers instead of failing.
            LoopVoiceEngine(this@LiveVoiceService, conv).start()
            return
        }
        val bridge = LiveToolBridge(this@LiveVoiceService)
        val e = LiveVoiceEngine(
            context = this@LiveVoiceService,
            http = AppGraph.http,
            onToolCall = { call -> bridge.dispatch(call) },
            onTurn = { user, reply -> writeTurn(conv, user, reply) },
        )
        e.conversationId = conv
        e.frameSource = { com.lamsa.agent.vision.live.VisionFeed.latest() }
        engine = e
        e.start(apiKey, model)
    }

    private fun fail(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
        stopSelf()
    }

    private suspend fun writeTurn(conversation: Long?, user: String, reply: String) {
        val id = conversation ?: return
        runCatching {
            if (user.isNotBlank()) AppGraph.chats.addMessage(id, MessageRole.USER, user)
            if (reply.isNotBlank()) AppGraph.chats.addMessage(id, MessageRole.ASSISTANT, reply)
        }
    }

    private suspend fun fetchModelList(url: String, apiKey: String): String =
        withRetries {
            val request = okhttp3.Request.Builder().url(url).header("x-goog-api-key", apiKey).build()
            AppGraph.http.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                response.body?.string().orEmpty()
            }
        }

    private inline fun <T> withRetries(times: Int = 2, block: () -> T): T {
        var last: Exception? = null
        repeat(times) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("fetch failed")
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lamsa)
            .setContentTitle(tr("Lamsa is listening"))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    MainActivity.screenIntent(this, com.lamsa.agent.notify.AppScreen.HOME),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .addAction(
                NotificationCompat.Action(
                    0,
                    tr("Stop"),
                    PendingIntent.getService(
                        this,
                        1,
                        Intent(this, LiveVoiceService::class.java).setAction(ACTION_STOP),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ),
            )
            .build()

    override fun onDestroy() {
        engine?.stop()
        engine = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "live_voice"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "com.lamsa.agent.live.STOP"
        private const val EXTRA_CONVERSATION = "com.lamsa.agent.extra.LIVE_CONVERSATION"

        /** Opens the live session over the conversation (a new one when null). Call from the foreground only. */
        fun start(context: Context, conversationId: Long?) {
            val intent = Intent(context, LiveVoiceService::class.java)
                .putExtra(EXTRA_CONVERSATION, conversationId ?: -1L)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
