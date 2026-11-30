package com.phoneuse.skills

import com.phoneuse.coding.readUpTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Downloads a SKILL.md for preview. Nothing is saved or run here; redirects are refused. */
object SkillDownload {
    suspend fun fetch(client: OkHttpClient, link: String): String? = withContext(Dispatchers.IO) {
        val url = SkillSource.rawUrl(link) ?: return@withContext null
        runCatching {
            client.newBuilder().followRedirects(false).followSslRedirects(false).build()
                .newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val limit = SkillParser.MAX_CHARS * 4
                    val bytes = response.body.byteStream().readUpTo(limit + 1)
                    if (bytes.size > limit) null else String(bytes, Charsets.UTF_8)
                }
        }.getOrNull()
    }
}
