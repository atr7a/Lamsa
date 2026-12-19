package com.lamsa.agent.app

import android.content.Context
import com.lamsa.agent.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val tagName: String,
    val releaseNotes: String,
    val downloadUrl: String = UpdateChecker.LATEST_APK_URL,
    val htmlUrl: String = UpdateChecker.LATEST_RELEASE_PAGE,
)

/**
 * Lightweight, non-blocking GitHub Releases update checker using existing OkHttp and org.json.
 * Fails silently when offline or when the response cannot be parsed.
 */
object UpdateChecker {
    const val LATEST_RELEASE_API = "https://api.github.com/repos/atr7a/Lamsa/releases/latest"
    const val LATEST_APK_URL = "https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk"
    const val LATEST_RELEASE_PAGE = "https://github.com/atr7a/Lamsa/releases/latest"

    private const val PREFS_NAME = "lamsa_updates"
    private const val KEY_SKIPPED_VERSION = "skipped_version"

    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkForUpdate(
        context: Context,
        currentVersion: String = BuildConfig.VERSION_NAME,
        client: OkHttpClient = defaultClient,
    ): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Lamsa-Agent/$currentVersion")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                parseUpdateIfNewer(body, currentVersion)
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseUpdateIfNewer(jsonBody: String, currentVersion: String): UpdateInfo? {
        return try {
            val obj = JSONObject(jsonBody)
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return null
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isEmpty() || compareSemver(tag, currentVersion) <= 0) return null
            val notes = obj.optString("body", "").trim().take(1200)
            val htmlUrl = obj.optString("html_url", LATEST_RELEASE_PAGE).ifBlank { LATEST_RELEASE_PAGE }
            UpdateInfo(
                tagName = tag,
                releaseNotes = notes,
                downloadUrl = LATEST_APK_URL,
                htmlUrl = htmlUrl,
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Compares two semantic version strings (e.g. "v0.3.0" vs "0.2.8").
     * Returns > 0 if [remote] is newer than [current], 0 if equal, < 0 if older.
     */
    internal fun compareSemver(remote: String, current: String): Int {
        val rParts = parseVersionSegments(remote)
        val cParts = parseVersionSegments(current)
        if (rParts.isEmpty() || cParts.isEmpty()) return 0
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    private fun parseVersionSegments(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').mapNotNull { it.trim().toIntOrNull() }
    }

    fun skippedVersion(context: Context): String? {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SKIPPED_VERSION, null)
            ?.takeIf { it.isNotBlank() }
    }

    fun skipVersion(context: Context, tagName: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SKIPPED_VERSION, tagName.trim())
            .apply()
    }
}
