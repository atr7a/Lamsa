package com.lamsa.agent.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lamsa.agent.R
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.Source
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Lets the owner drive the agent from their own Telegram bot (Bot API long polling, no server of ours).
 * Only the chat that sent the pairing code is served. Runs use [Source.REMOTE], so anything that needs
 * a confirmation still waits for it on the phone.
 */
class TelegramRemoteService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var poller: Job? = null
    private var reporter: Job? = null
    private var conversation: Long? = null

    /** A client of its own: stopping a run cancels every call on the app's shared client. */
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION_ID, notification(), type)
            else startForeground(NOTIFICATION_ID, notification())
        } catch (e: Exception) {
            Log.w(TAG, "cannot run in the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!TelegramRemoteStore.enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (poller?.isActive != true) poller = scope.launch { poll() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun poll() {
        var offset = 0L
        while (scope.isActive) {
            try {
                val token = AppGraph.settings.readSecret(TelegramRemoteStore.TOKEN_KEY)
                if (token.isNullOrBlank()) {
                    stopSelf()
                    return
                }
                val reply = call(token, "getUpdates", buildJsonObject {
                    put("offset", offset)
                    put("timeout", 50)
                })
                for (update in reply?.get("result")?.jsonArray.orEmpty()) {
                    val item = update.jsonObject
                    offset = (item["update_id"]?.jsonPrimitive?.longOrNull ?: continue) + 1
                    val message = item["message"]?.jsonObject ?: continue
                    val chat = message["chat"]?.jsonObject ?: continue
                    if (chat["type"]?.jsonPrimitive?.contentOrNull != "private") continue
                    val chatId = chat["id"]?.jsonPrimitive?.longOrNull ?: continue
                    val text = message["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (text.isNotEmpty()) handle(token, chatId, text)
                }
                if (reply == null) delay(RETRY_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The request URL carries the token, so only the error's type is logged.
                Log.w(TAG, "poll failed: ${e.javaClass.simpleName}")
                delay(RETRY_MS)
            }
        }
    }

    private suspend fun handle(token: String, chatId: Long, text: String) {
        val owner = TelegramRemoteStore.ownerChat(this)
        if (owner == 0L) {
            val code = TelegramRemoteStore.pairingCode(this)
            if (code.isNotEmpty() && text == "/pair $code") {
                TelegramRemoteStore.setOwnerChat(this, chatId)
                TelegramRemoteStore.setPairingCode(this, "")
                say(token, chatId, tr("Paired. Send me a task.", "تم الربط. أرسل لي مهمة."))
            }
            return
        }
        if (chatId != owner) return
        val runner = AppGraph.runner
        when (text.substringBefore(' ').lowercase()) {
            "/start", "/help" -> say(token, chatId, tr(
                "Send any task.\n/new new chat\n/stop stop the task\n/status what is running",
                "أرسل أي مهمة.\n/new محادثة جديدة\n/stop إيقاف المهمة\n/status ما الذي يعمل",
            ))
            "/new" -> {
                conversation = null
                say(token, chatId, tr("New chat.", "محادثة جديدة."))
            }
            "/stop" -> {
                withContext(Dispatchers.Main) { runner.stop() }
                say(token, chatId, tr("Stopped.", "أوقفت المهمة."))
            }
            "/status" -> say(
                token,
                chatId,
                if (!runner.running.value) tr("Idle.", "لا توجد مهمة تعمل.")
                else tr("Working on: ${runner.currentTask.value}", "أعمل على: ${runner.currentTask.value}") +
                    runner.liveSteps.value.takeLast(3).joinToString("") { "\n• ${it.text}" },
            )
            else -> start(token, chatId, text)
        }
    }

    private suspend fun start(token: String, chatId: Long, text: String) {
        val runner = AppGraph.runner
        if (runner.running.value) {
            val steered = withContext(Dispatchers.Main) { runner.steer(text) }
            say(token, chatId, if (steered) tr("Added to the running task.", "أضفتها إلى المهمة الجارية.") else tr("Busy, try again shortly.", "أنا مشغول، حاول بعد قليل."))
            return
        }
        val started = withContext(Dispatchers.Main) { runner.send(conversation, text, Source.REMOTE, quiet = true) }
        if (!started) {
            say(token, chatId, tr("Could not start the task.", "تعذّر بدء المهمة."))
            return
        }
        say(token, chatId, tr("On it…", "أعمل عليها…"))
        reporter?.cancel()
        reporter = scope.launch {
            val waiting = launch {
                runner.chatGate.card.first { it != null }
                say(token, chatId, tr("I need your approval on the phone.", "أحتاج موافقتك من الهاتف."))
            }
            runner.running.first { !it }
            waiting.cancel()
            val id = runner.activeConversation.value ?: return@launch
            conversation = id
            val last = AppGraph.chats.messages(id).first().lastOrNull()
            val answer = last?.takeIf { it.role == MessageRole.ASSISTANT }?.text
            say(token, chatId, answer?.takeIf { it.isNotBlank() } ?: tr("The task ended without a reply.", "انتهت المهمة دون رد."))
        }
    }

    private fun say(token: String, chatId: Long, text: String) {
        // Telegram rejects messages over 4096 characters.
        text.chunked(4000).forEach { part ->
            runCatching {
                call(token, "sendMessage", buildJsonObject {
                    put("chat_id", chatId)
                    put("text", part)
                })
            }
        }
    }

    private fun call(token: String, method: String, body: JsonObject): JsonObject? {
        val request = Request.Builder()
            .url("https://api.telegram.org/bot$token/$method")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null
            else Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, tr("Telegram remote", "التحكم من تيليغرام"), NotificationManager.IMPORTANCE_LOW),
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lamsa)
            .setContentTitle(tr("Lamsa remote is on", "التحكم عن بعد مفعّل"))
            .setContentText(tr("Waiting for your Telegram messages", "بانتظار رسائلك من تيليغرام"))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "TelegramRemote"
        private const val CHANNEL_ID = "lamsa_telegram_remote"
        private const val NOTIFICATION_ID = 4207
        private const val RETRY_MS = 5_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TelegramRemoteService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TelegramRemoteService::class.java))
        }
    }
}
