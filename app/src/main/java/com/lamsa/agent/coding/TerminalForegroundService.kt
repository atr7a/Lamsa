package com.lamsa.agent.coding

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Optional, opt-in Foreground Service for long-running terminal commands.
 * Keeps a persistent notification with an immediate Stop/Cancel action and
 * never restarts or auto-re-executes interrupted commands after process death.
 */
class TerminalForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                onStopRequested?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty().ifBlank { "session" }
                val commandSummary = intent?.getStringExtra(EXTRA_COMMAND_SUMMARY).orEmpty().ifBlank { "Running command" }
                ensureChannel()
                startForeground(NOTIFICATION_ID, buildNotification(sessionId, commandSummary))
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Lamsa Terminal",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Optional foreground notification for active terminal sessions"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(sessionId: String, commandSummary: String): Notification {
        val stopIntent = Intent(this, TerminalForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val safeSummary = LiveTerminalSession.redactSecrets(commandSummary).take(120)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Lamsa Terminal ($sessionId)")
            .setContentText(safeSummary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "lamsa_terminal_fgs"
        const val NOTIFICATION_ID = 4108
        const val ACTION_START = "com.lamsa.agent.coding.TERMINAL_FGS_START"
        const val ACTION_STOP = "com.lamsa.agent.coding.TERMINAL_FGS_STOP"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_COMMAND_SUMMARY = "command_summary"
        private const val STOP_REQUEST_CODE = 4109

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        fun startIfOptedIn(
            context: Context,
            optedIn: Boolean,
            sessionId: String,
            commandSummary: String,
            onStop: (() -> Unit)? = null,
        ) {
            if (!optedIn) return
            onStopRequested = onStop
            val intent = Intent(context, TerminalForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_COMMAND_SUMMARY, LiveTerminalSession.redactSecrets(commandSummary))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            onStopRequested = null
            context.stopService(Intent(context, TerminalForegroundService::class.java))
        }
    }
}
