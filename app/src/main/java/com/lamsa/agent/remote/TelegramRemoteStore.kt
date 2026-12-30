package com.lamsa.agent.remote

import android.content.Context

/**
 * Non-secret state of the Telegram remote. The bot token lives in SettingsStore's encrypted secrets
 * under [TOKEN_KEY]; only the paired chat and the on/off switch are kept here.
 */
object TelegramRemoteStore {
    const val TOKEN_KEY = "telegram_remote_bot_token"
    private const val PREFS = "telegram_remote"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean("enabled", false)
    fun setEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean("enabled", value).apply()

    /** The only chat whose messages run the agent; 0 until paired. */
    fun ownerChat(context: Context): Long = prefs(context).getLong("owner", 0L)
    fun setOwnerChat(context: Context, chatId: Long) = prefs(context).edit().putLong("owner", chatId).apply()

    fun pairingCode(context: Context): String = prefs(context).getString("code", "").orEmpty()
    fun setPairingCode(context: Context, code: String) = prefs(context).edit().putString("code", code).apply()
}
