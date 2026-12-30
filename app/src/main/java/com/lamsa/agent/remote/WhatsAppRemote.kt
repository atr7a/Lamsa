package com.lamsa.agent.remote

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.Source
import com.lamsa.agent.app.TurnKind
import com.lamsa.agent.app.TurnRouter
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.model.InputItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Talks with the owner over WhatsApp with no server: it reads the notification of one paired contact (usually the
 * owner's second number) and answers through the notification's own reply box. Groups are never answered. The
 * contact pairs by sending a code, and anything that sends, pays or deletes is still approved on the phone.
 */
object WhatsAppRemote {
    private const val TAG = "WhatsAppRemote"
    private const val PREFS = "whatsapp_remote"
    private const val HISTORY_SIZE = 24
    private val PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val history = mutableListOf<InputItem>()
    private var lastSeen = 0L
    private var lastRequest = ""
    private val http = OkHttpClient.Builder().readTimeout(70, TimeUnit.SECONDS).build()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun contact(context: Context) = prefs(context).getString("contact", "").orEmpty()
    fun pairingCode(context: Context) = prefs(context).getString("code", "").orEmpty()

    fun turnOn(context: Context) {
        val code = (100000 + SecureRandom().nextInt(900000)).toString()
        prefs(context).edit().putBoolean("enabled", true).putString("code", code).putString("contact", "").apply()
    }

    fun turnOff(context: Context) {
        prefs(context).edit().clear().apply()
        history.clear()
        lastRequest = ""
    }

    fun onNotification(context: Context, sbn: StatusBarNotification) {
        if (sbn.packageName !in PACKAGES || !enabled(context)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) ?: return
        val message = style.messages.lastOrNull() ?: return
        // A message with no sender is our own reply echoed back.
        if (message.person == null) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = message.text?.toString()?.trim().orEmpty()
        if (title.isEmpty() || text.isEmpty()) return
        val reply = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                if (message.timestamp <= lastSeen) return@withLock
                lastSeen = message.timestamp
                try {
                    handle(app, title, text) { send(app, reply, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "reply failed: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private suspend fun handle(context: Context, title: String, text: String, say: (String) -> Unit) {
        val owner = contact(context)
        if (owner.isEmpty()) {
            val code = pairingCode(context)
            if (code.isNotEmpty() && text == "/pair $code") {
                prefs(context).edit().putString("contact", title).putString("code", "").apply()
                say(tr("Paired. Talk to me here.", "تم الربط. كلّمني من هنا."))
            }
            return
        }
        if (title != owner) return
        val runner = AppGraph.runner
        val argument = if (text.startsWith("/do ")) text.removePrefix("/do ").trim() else ""
        when {
            text == "/stop" -> {
                withContext(Dispatchers.Main) { runner.stop() }
                say(tr("Stopped.", "أوقفت المهمة."))
            }
            argument.isNotEmpty() || text in setOf("نفذ", "نفّذ", "نفذها", "نفّذها", "run") -> {
                val task = argument.ifEmpty { lastRequest }
                if (task.isEmpty()) return say(tr("Tell me the task first.", "اكتب لي المهمة أولاً."))
                val started = !runner.running.value &&
                    withContext(Dispatchers.Main) { runner.send(null, task, Source.REMOTE, quiet = true) }
                if (!started) return say(tr("Busy. Send /stop or try again shortly.", "أنا مشغول. أرسل /stop أو حاول بعد قليل."))
                lastRequest = ""
                say(tr("On it… approvals wait on the phone.", "أعمل عليها… الموافقات تكون على الهاتف."))
                runner.running.first { !it }
                val id = runner.activeConversation.value ?: return
                val last = AppGraph.chats.messages(id).first().lastOrNull()
                say(last?.takeIf { it.role == MessageRole.ASSISTANT }?.text?.takeIf { it.isNotBlank() }
                    ?: tr("The task ended without a reply.", "انتهت المهمة دون رد."))
            }
            else -> {
                if (TurnRouter.route(text) == TurnKind.WORK) lastRequest = text
                history += InputItem.UserText(text)
                val answer = runner.chatReply(history.toList(), INSTRUCTIONS, http)
                if (answer.isNullOrBlank()) {
                    history.removeAt(history.lastIndex)
                    return say(tr("The model did not answer. Check the provider in the app.", "لم يرد النموذج. تحقق من المزود في التطبيق."))
                }
                history += InputItem.AssistantText(answer)
                while (history.size > HISTORY_SIZE) history.removeAt(0)
                say(answer)
            }
        }
    }

    private fun send(context: Context, action: Notification.Action, text: String) {
        val inputs: Array<RemoteInput> = action.remoteInputs ?: return
        val results = Bundle()
        inputs.forEach { results.putCharSequence(it.resultKey, text.take(4000)) }
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, results)
        try {
            action.actionIntent.send(context, 0, intent)
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "reply box is gone")
        }
    }

    private const val INSTRUCTIONS =
        "You are Lamsa, the user's assistant, chatting with them on WhatsApp. Reply in their language, warmly and " +
            "briefly, in plain text. In this chat you cannot act on the phone: when they want something done, say what " +
            "you would do and that they can send نفّذ or /do. Never claim something was done."
}
