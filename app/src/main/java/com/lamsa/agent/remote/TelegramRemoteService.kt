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
import com.lamsa.agent.app.TurnKind
import com.lamsa.agent.app.TurnRouter
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.model.InputItem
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
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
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
    private val history = java.util.Collections.synchronizedList(mutableListOf<InputItem>())
    private var lastRequest = ""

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
                    val pressed = item["callback_query"]?.jsonObject
                    if (pressed != null) {
                        onButton(token, pressed)
                        continue
                    }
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
        val command = text.substringBefore(' ').lowercase()
        val argument = text.substringAfter(' ', "").trim()
        when {
            command == "/start" || command == "/help" -> say(token, chatId, tr(
                "Just talk to me. To run something on the phone: /do the task, or press the Run button.\n" +
                    "/new new chat\n/stop stop the task\n/status what is running",
                "كلّمني عادي. للتنفيذ على الهاتف: /do ثم المهمة، أو اضغط زر «نفّذ».\n" +
                    "/new محادثة جديدة\n/stop إيقاف المهمة\n/status ما الذي يعمل",
            ))
            command == "/new" -> {
                conversation = null
                history.clear()
                lastRequest = ""
                say(token, chatId, tr("New chat.", "محادثة جديدة."))
            }
            command == "/stop" -> {
                withContext(Dispatchers.Main) { runner.stop() }
                say(token, chatId, tr("Stopped.", "أوقفت المهمة."))
            }
            command == "/status" -> say(
                token,
                chatId,
                if (!runner.running.value) tr("Idle.", "لا توجد مهمة تعمل.")
                else tr("Working on: ${runner.currentTask.value}", "أعمل على: ${runner.currentTask.value}") +
                    runner.liveSteps.value.takeLast(3).joinToString("") { "\n• ${it.text}" },
            )
            command == "/do" && argument.isNotEmpty() -> start(token, chatId, argument)
            command == "/do" || text in RUN_WORDS ->
                if (lastRequest.isEmpty()) say(token, chatId, tr("Tell me the task first.", "اكتب لي المهمة أولاً."))
                else start(token, chatId, lastRequest)
            else -> chat(token, chatId, text)
        }
    }

    /** Talks without touching the phone; a request that looks like a task gets a Run button. */
    private suspend fun chat(token: String, chatId: Long, text: String) {
        val runnable = TurnRouter.route(text) == TurnKind.WORK
        if (runnable) lastRequest = text
        history += InputItem.UserText(text)
        typing(token, chatId)
        val answer = try {
            AppGraph.runner.chatReply(history.toList(), CHAT_INSTRUCTIONS, http)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "chat reply failed: ${e.javaClass.simpleName}")
            null
        }
        if (answer.isNullOrBlank()) {
            if (history.isNotEmpty()) history.removeAt(history.lastIndex)
            say(token, chatId, tr("The model did not answer. Check the provider in the app.", "لم يرد النموذج. تحقق من المزود في التطبيق."))
            return
        }
        history += InputItem.AssistantText(answer)
        while (history.size > HISTORY_SIZE) history.removeAt(0)
        say(token, chatId, answer, runButton = runnable)
    }

    private suspend fun onButton(token: String, query: JsonObject) {
        val chatId = query["message"]?.jsonObject?.get("chat")?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull ?: return
        query["id"]?.jsonPrimitive?.contentOrNull?.let { id ->
            runCatching { call(token, "answerCallbackQuery", buildJsonObject { put("callback_query_id", id) }) }
        }
        if (chatId != TelegramRemoteStore.ownerChat(this)) return
        if (query["data"]?.jsonPrimitive?.contentOrNull == RUN_DATA && lastRequest.isNotEmpty()) {
            start(token, chatId, lastRequest)
        }
    }

    private suspend fun start(token: String, chatId: Long, text: String) {
        val runner = AppGraph.runner
        if (runner.running.value) {
            say(token, chatId, tr(
                "A task is still running: ${runner.currentTask.value}\nSend /stop to end it first.",
                "ما زالت مهمة تعمل: ${runner.currentTask.value}\nأرسل /stop لإنهائها أولاً.",
            ))
            return
        }
        val started = withContext(Dispatchers.Main) { runner.send(conversation, text, Source.REMOTE, quiet = true) }
        if (!started) {
            say(token, chatId, tr("Could not start the task.", "تعذّر بدء المهمة."))
            return
        }
        lastRequest = ""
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
            val answer = last?.takeIf { it.role == MessageRole.ASSISTANT }?.text?.takeIf { it.isNotBlank() }
                ?: tr("The task ended without a reply.", "انتهت المهمة دون رد.")
            history += InputItem.UserText(text)
            history += InputItem.AssistantText(answer)
            say(token, chatId, answer)
        }
    }

    private fun typing(token: String, chatId: Long) {
        runCatching {
            call(token, "sendChatAction", buildJsonObject {
                put("chat_id", chatId)
                put("action", "typing")
            })
        }
    }

    private fun say(token: String, chatId: Long, text: String, runButton: Boolean = false) {
        // Telegram rejects messages over 4096 characters.
        val parts = text.chunked(4000)
        parts.forEachIndexed { index, part ->
            runCatching {
                call(token, "sendMessage", buildJsonObject {
                    put("chat_id", chatId)
                    put("text", part)
                    if (runButton && index == parts.lastIndex) {
                        putJsonObject("reply_markup") {
                            putJsonArray("inline_keyboard") {
                                addJsonArray {
                                    addJsonObject {
                                        put("text", tr("▶ Run it on the phone", "▶ نفّذ على الهاتف"))
                                        put("callback_data", RUN_DATA)
                                    }
                                }
                            }
                        }
                    }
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
        private const val HISTORY_SIZE = 24
        private const val RUN_DATA = "run"
        private val RUN_WORDS = setOf("نفذ", "نفّذ", "نفذها", "نفّذها", "ابدأ", "ابدا", "run", "do it")
        private const val CHAT_INSTRUCTIONS =
            "You are Lamsa, the user's assistant, chatting with them on Telegram. Reply in their language, warmly and " +
                "briefly. In this chat you cannot act on the phone: when they want something done, say what you would " +
                "do and that they can press Run or send /do. Never claim something was done."

        /** Sends [text] to the paired chat, if the bot is on. Used by the proactive watch. */
        suspend fun notifyOwner(context: Context, text: String) = withContext(Dispatchers.IO) {
            val chat = TelegramRemoteStore.ownerChat(context)
            if (!TelegramRemoteStore.enabled(context) || chat == 0L) return@withContext
            val token = AppGraph.settings.readSecret(TelegramRemoteStore.TOKEN_KEY)
            if (token.isNullOrBlank()) return@withContext
            val body = buildJsonObject {
                put("chat_id", chat)
                put("text", text.take(4000))
            }
            val request = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendMessage")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            // The URL carries the token: a failure is dropped without logging it.
            runCatching { AppGraph.http.newCall(request).execute().close() }
            Unit
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TelegramRemoteService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TelegramRemoteService::class.java))
        }
    }
}
