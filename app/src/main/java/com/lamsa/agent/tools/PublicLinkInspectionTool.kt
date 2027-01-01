package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

/** Reads only official public metadata and captions; it never fetches media bytes or page-player streams. */
class PublicLinkInspectionTool(
    private val http: OkHttpClient = OkHttpClient(),
    private val youtubeBaseUrl: String = "https://www.youtube.com",
    private val tiktokBaseUrl: String = "https://www.tiktok.com",
    private val graphBaseUrl: String = "https://graph.facebook.com/v22.0",
) : ToolModule {
    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            TOOL_YOUTUBE,
            "Read a YouTube watch or youtu.be URL using YouTube's public watch metadata and caption endpoints. Returns text only; it never downloads or views video/audio.",
            schema(required = listOf("url"), props = mapOf("url" to prop("string", "YouTube watch or youtu.be URL."))),
        ),
        ToolSpec(
            TOOL_SOCIAL,
            "Read public Facebook, Instagram, or TikTok post text using the platform's official oEmbed API only. No login, page scraping, media download, or visual inspection.",
            schema(required = listOf("url"), props = mapOf("url" to prop("string", "Public post URL."))),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val rawUrl = args["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (rawUrl.isBlank()) return ToolResult(error("url is required"), null, null, null)
        return ToolResult(inspect(name, rawUrl), null, null, null)
    }

    suspend fun inspect(name: String, rawUrl: String): String = withContext(Dispatchers.IO) {
        when (name.trim().lowercase()) {
            TOOL_YOUTUBE -> inspectYoutube(rawUrl)
            TOOL_SOCIAL -> inspectSocial(rawUrl)
            else -> "ERROR: unknown tool $name"
        }
    }

    private fun inspectYoutube(rawUrl: String): String {
        val source = rawUrl.toHttpUrlOrNull() ?: return error("Invalid URL.")
        val videoId = youtubeVideoId(source) ?: return error("Use a YouTube watch or youtu.be URL.")
        val pageUrl = youtubeBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegment("watch")
            ?.addQueryParameter("v", videoId)
            ?.build() ?: return error("YouTube endpoint is invalid.")
        val page = requestText(pageUrl) ?: return error("YouTube did not return public text for $rawUrl.")
        val initial = findJsonObject(page, "ytInitialPlayerResponse")
            ?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val details = initial?.get("videoDetails")?.let { runCatching { it.jsonObject }.getOrNull() }
        val doc = Jsoup.parse(page, pageUrl.toString())
        val title = details?.string("title")
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        val channel = details?.string("author")
            ?: doc.selectFirst("meta[itemprop=author]")?.attr("content").orEmpty()
        val description = details?.string("shortDescription")
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content").orEmpty()
        val transcript = getTranscript(initial, pageUrl.host)
        val metadata = buildString {
            appendLine("SOURCE: $rawUrl")
            appendLine("العنوان: ${title.ifBlank { "غير متاح" }}")
            appendLine("القناة: ${channel.ifBlank { "غير متاحة" }}")
            append("الوصف: ${description.ifBlank { "غير متاح" }}")
            if (!transcript.isNullOrBlank()) {
                appendLine()
                append("تفريغ الترجمة العامة:\n$transcript")
            }
        }
        return if (transcript.isNullOrBlank()) "ERROR: لا تفريغ\n$metadata" else "OK: $metadata"
    }

    private fun getTranscript(player: JsonObject?, expectedHost: String): String? {
        val tracks = runCatching {
            player?.get("captions")?.jsonObject
                ?.get("playerCaptionsTracklistRenderer")?.jsonObject
                ?.get("captionTracks")?.jsonArray
        }.getOrNull() ?: return null
        val track = tracks.firstNotNullOfOrNull { element ->
            runCatching { element.jsonObject["baseUrl"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        } ?: return null
        val url = track.toHttpUrlOrNull() ?: return null
        val officialHost = url.host == expectedHost || url.host == "www.youtube.com" || url.host == "youtube.com"
        if (url.scheme != "https" || !officialHost || url.encodedPath != "/api/timedtext") {
            return null
        }
        val transcriptUrl = url.newBuilder().setQueryParameter("fmt", "json3").build()
        val body = requestText(transcriptUrl) ?: return null
        val jsonTranscript = runCatching {
            Json.parseToJsonElement(body).jsonObject["events"]?.jsonArray
                ?.flatMap { event ->
                    event.jsonObject["segs"]?.jsonArray.orEmpty().mapNotNull { segment ->
                        segment.jsonObject["utf8"]?.jsonPrimitive?.contentOrNull
                    }
                }?.joinToString("")?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (jsonTranscript != null) return jsonTranscript.take(MAX_TRANSCRIPT_CHARS)
        val xmlText = Jsoup.parse(body, "", org.jsoup.parser.Parser.xmlParser())
            .select("text").joinToString(" ") { it.text() }.trim()
        return xmlText.takeIf { it.isNotBlank() }?.take(MAX_TRANSCRIPT_CHARS)
    }

    private fun inspectSocial(rawUrl: String): String {
        val source = rawUrl.toHttpUrlOrNull() ?: return error("Invalid URL.")
        val platform = when {
            source.host.isPlatformHost("tiktok.com") -> "tiktok"
            source.host.isPlatformHost("instagram.com") -> "instagram"
            source.host.isPlatformHost("facebook.com") || source.host == "fb.watch" -> "facebook"
            else -> return error("Use a public Facebook, Instagram, or TikTok post URL.")
        }
        val endpointBase = when (platform) {
            "tiktok" -> tiktokBaseUrl
            else -> graphBaseUrl
        }.toHttpUrlOrNull() ?: return unavailable(rawUrl)
        val endpoint = endpointBase.newBuilder()
            .addPathSegments(
                when (platform) {
                    "tiktok" -> "oembed"
                    "instagram" -> "instagram_oembed"
                    else -> if (source.encodedPath.contains("/video", ignoreCase = true) ||
                        source.encodedPath.contains("/reel", ignoreCase = true) ||
                        source.host == "fb.watch") "oembed_video" else "oembed_post"
                },
            )
            .addQueryParameter("url", rawUrl)
            .build()
        val body = requestText(endpoint) ?: return unavailable(rawUrl)
        val response = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return unavailable(rawUrl)
        val title = response.string("title")
        val account = response.string("author_name")
        val caption = response.string("html")?.let { Jsoup.parse(it).text() }.orEmpty()
        if (title.isNullOrBlank() && account.isNullOrBlank() && caption.isBlank()) return unavailable(rawUrl)
        return buildString {
            appendLine("OK: SOURCE: $rawUrl")
            appendLine("المنصة: $platform")
            appendLine("العنوان: ${title.orEmpty()}")
            appendLine("الحساب: ${account.orEmpty()}")
            appendLine("التعليق الظاهر: $caption")
            append("استجابة الواجهة الرسمية حرفيًا: ${body.take(MAX_RESPONSE_CHARS)}")
        }
    }

    private fun requestText(url: HttpUrl): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/html,application/json,application/xml,text/xml")
            .header("User-Agent", "LamsaAndroid/0.4 (public metadata; no media)")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.peekBody(MAX_RESPONSE_BYTES).string()
        }
    }.getOrNull()

    private fun youtubeVideoId(url: HttpUrl): String? {
        val id = when {
            url.host == "youtu.be" -> url.pathSegments.firstOrNull()
            url.host in setOf("youtube.com", "www.youtube.com", "m.youtube.com") && url.encodedPath == "/watch" -> url.queryParameter("v")
            else -> null
        } ?: return null
        return id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }

    private fun error(message: String): String = "ERROR: $message"

    private fun unavailable(source: String): String =
        "ERROR: المحتوى غير متاح للجلب\nSOURCE: $source"

    private fun JsonObject.string(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun String.isPlatformHost(domain: String): Boolean =
        this == domain || endsWith(".$domain")

    private fun findJsonObject(html: String, marker: String): String? {
        val markerIndex = html.indexOf(marker)
        if (markerIndex < 0) return null
        val start = html.indexOf('{', markerIndex + marker.length)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until html.length) {
            val char = html[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return html.substring(start, index + 1)
                    }
                }
            }
        }
        return null
    }

    companion object {
        const val TOOL_YOUTUBE = "youtube_inspect"
        const val TOOL_SOCIAL = "social_inspect"
        private const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L
        private const val MAX_RESPONSE_CHARS = 12_000
        private const val MAX_TRANSCRIPT_CHARS = 24_000
    }
}
