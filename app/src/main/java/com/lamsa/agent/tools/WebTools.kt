package com.lamsa.agent.tools

import com.lamsa.agent.core.runEventLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URLEncoder
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val WEB_SEARCH_PROVIDER_MISSING = "لا يوجد مزوّد بحث مفعّل — أضف مفتاحاً في الإعدادات"

interface WebSearchProvider {
    fun search(query: String, maxResults: Int = 6, apiBaseUrl: String? = null): String
}

class DuckDuckGoWebSearchProvider(private val http: OkHttpClient) : WebSearchProvider {
    override fun search(query: String, maxResults: Int, apiBaseUrl: String?): String {
        if (query.isBlank()) return "ERROR: Empty search query."
        val base = apiBaseUrl ?: "https://api.duckduckgo.com/"
        return runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "${base.trimEnd('/')}/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "LamsaAndroid/0.5 (public text search)")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return "ERROR: Web search HTTP ${response.code}: ${errorPreview(body)}"
                }
                val json = JSONObject(body)
                val lines = mutableListOf<String>()
                val heading = json.optString("Heading")
                val abstractText = json.optString("AbstractText")
                val abstractUrl = json.optString("AbstractURL")
                if (abstractText.isNotBlank()) {
                    lines.add("$heading: $abstractText\nSOURCE: $abstractUrl")
                }
                val related = json.optJSONArray("RelatedTopics")
                if (related != null) {
                    for (index in 0 until minOf(related.length(), maxResults.coerceIn(1, 10))) {
                        val item = related.optJSONObject(index) ?: continue
                        val text = item.optString("Text")
                        val firstUrl = item.optString("FirstURL")
                        if (text.isNotBlank()) lines.add("• $text — $firstUrl")
                    }
                }
                if (lines.isEmpty()) "OK: No instant results for '$query'." else "OK: ${lines.joinToString("\n")}"
            }
        }.getOrElse { error ->
            "ERROR: Web search failed (${errorKind(error)}): ${errorDetail(error)}"
        }
    }
}

data class WebFetchOutcome(
    val output: String,
    val sourceUrl: String? = null,
)

class WebFetchTool(private val http: OkHttpClient) {
    suspend fun fetch(
        url: String,
        format: String = "markdown",
        timeoutSeconds: Int = 15,
        maxChars: Int = 6000,
    ): WebFetchOutcome = withContext(Dispatchers.IO) {
        val source = url.trim()
        val parsed = source.toHttpUrlOrNull()
        if (parsed == null || (parsed.scheme != "http" && parsed.scheme != "https")) {
            return@withContext WebFetchOutcome("ERROR: url must be a valid http:// or https:// URL")
        }
        val normalizedFormat = format.trim().lowercase()
        if (normalizedFormat !in setOf("markdown", "text", "html")) {
            return@withContext WebFetchOutcome("ERROR: format must be markdown, text, or html", source)
        }
        val timeout = timeoutSeconds.coerceIn(1, 30)
        val request = Request.Builder()
            .url(parsed)
            .header("Accept", "text/html,text/plain,application/xhtml+xml")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .get()
            .build()
        try {
            val response = withTimeout(timeout * 1_000L) { http.newCall(request).enqueueSuspend() }
            response.use { resp ->
                val finalUrl = resp.request.url.toString()
                if (!resp.isSuccessful) {
                    val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    return@withContext WebFetchOutcome(
                        "ERROR: HTTP ${resp.code} fetching $finalUrl: ${errorPreview(body)}",
                        finalUrl,
                    )
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val path = resp.request.url.encodedPath.lowercase()
                if (isBinary(contentType, path)) {
                    return@withContext WebFetchOutcome(
                        "ERROR: binary media is not supported for webfetch: $finalUrl",
                        finalUrl,
                    )
                }
                val bytes = resp.body?.byteStream()?.let { readBounded(it, MAX_BODY_BYTES + 1) } ?: ByteArray(0)
                if (bytes.size > MAX_BODY_BYTES) {
                    return@withContext WebFetchOutcome("ERROR: response exceeds ${MAX_BODY_BYTES} bytes: $finalUrl", finalUrl)
                }
                if (looksBinary(bytes)) {
                    return@withContext WebFetchOutcome("ERROR: response is not textual content: $finalUrl", finalUrl)
                }
                val body = bytes.toString(Charsets.UTF_8)
                val cleaned = when (normalizedFormat) {
                    "html" -> body
                    "text" -> htmlText(body, finalUrl)
                    else -> htmlMarkdown(body, finalUrl)
                }
                val limited = cleaned.trim().take(maxChars.coerceIn(500, 16_000))
                WebFetchOutcome(
                    "OK: HTTP ${resp.code} fetched $finalUrl (${limited.length} chars)\nSOURCE: $finalUrl\n$limited",
                    finalUrl,
                )
            }
        } catch (error: TimeoutCancellationException) {
            WebFetchOutcome("ERROR: timeout after ${timeout}s fetching $source", source)
        } catch (error: SocketTimeoutException) {
            WebFetchOutcome("ERROR: timeout after ${timeout}s fetching $source", source)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SSLException) {
            WebFetchOutcome("ERROR: TLS failed fetching $source: ${errorDetail(error)}", source)
        } catch (error: IOException) {
            WebFetchOutcome("ERROR: network failed fetching $source (${errorKind(error)}): ${errorDetail(error)}", source)
        } catch (error: Exception) {
            WebFetchOutcome("ERROR: fetch failed (${errorKind(error)}): ${errorDetail(error)}", source)
        }
    }

    private fun readBounded(stream: InputStream, maximum: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var remaining = maximum
        while (remaining > 0) {
            val count = stream.read(buffer, 0, minOf(buffer.size, remaining))
            if (count < 0) break
            output.write(buffer, 0, count)
            remaining -= count
        }
        return output.toByteArray()
    }

    private suspend fun Call.enqueueSuspend(): Response = suspendCancellableCoroutine { continuation ->
        val call = this
        continuation.invokeOnCancellation { call.cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    continuation.resumeWithException(error)
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resume(response)
                }
            },
        )
    }

    private fun htmlText(body: String, source: String): String {
        if (!looksHtml(body)) return body
        val document = Jsoup.parse(body, source)
        document.select("script, style, nav, footer, noscript, iframe").remove()
        return document.body()?.text().orEmpty()
    }

    private fun htmlMarkdown(body: String, source: String): String {
        if (!looksHtml(body)) return body
        val document = Jsoup.parse(body, source)
        document.select("script, style, nav, footer, noscript, iframe").remove()
        val title = document.title().trim()
        val text = document.body()?.text().orEmpty()
        return if (title.isNotBlank()) "# $title\n\n$text" else text
    }

    private fun looksHtml(body: String): Boolean =
        body.trimStart().startsWith("<") || body.contains(Regex("<html|<head|<body", RegexOption.IGNORE_CASE))

    private fun looksBinary(bytes: ByteArray): Boolean {
        val sample = bytes.take(8_000).toByteArray()
        if (sample.isEmpty()) return false
        var controlBytes = 0
        for (byte in sample) {
            val value = byte.toInt() and 0xff
            if (value == 0) return true
            if (value < 32 && value != 9 && value != 10 && value != 13) controlBytes++
        }
        return controlBytes > sample.size * 0.05
    }

    private fun isBinary(contentType: String, path: String): Boolean {
        if (contentType.startsWith("video/") || contentType.startsWith("audio/") || contentType.startsWith("image/")) return true
        if (contentType.startsWith("application/pdf") || contentType.startsWith("application/zip") ||
            contentType.startsWith("application/octet-stream") || contentType.startsWith("application/x-")
        ) return true
        return BINARY_EXTENSIONS.any { path.endsWith(it) }
    }

    companion object {
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024
        private val BINARY_EXTENSIONS = listOf(
            ".mp4", ".mp3", ".m4a", ".m3u8", ".webm", ".mov", ".avi", ".mkv",
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".pdf", ".zip", ".apk", ".jar",
        )
    }
}

fun webSearchSourceLinks(output: String): List<String> = output.lineSequence()
    .map { it.trim() }
    .filter { it.startsWith("•") || it.startsWith("SOURCE:") }
    .flatMap { runEventLinks(it) }
    .distinct()
    .toList()

internal fun errorKind(error: Throwable): String = when (error) {
    is SocketTimeoutException -> "timeout"
    is SSLException -> "TLS"
    is IOException -> "network"
    else -> error::class.simpleName ?: "error"
}

internal fun errorDetail(error: Throwable): String =
    error.message?.trim()?.take(300)?.ifBlank { null } ?: error::class.simpleName ?: "unknown error"

internal fun errorPreview(body: String): String {
    val clean = body.trim().replace(Regex("https?://\\S+"), "[link]")
    return clean.take(240).ifBlank { "empty response body" }
}
