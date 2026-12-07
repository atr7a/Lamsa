package com.lamsa.agent.tools

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI

/**
 * First-party video discovery & direct stream extractor for Lamsa's inline VideoCard player.
 * - `videos_find`: lists videos from Android MediaStore (`content://media/external/video/media/<id>`)
 *   so the agent can immediately embed and play them inside chat via `show_card(kind="video")`.
 * - `extract_video_stream`: inspects a web page or direct media link for playable `.mp4`/`.m3u8`/`.webm`
 *   stream URLs (`<video>`, `<source>`, `og:video`) to play inside the in-chat video card.
 */
class VideosTool(
    private val context: Context?,
    private val http: OkHttpClient = OkHttpClient(),
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_FIND,
            description = "Find local videos in the phone's gallery (MediaStore) and return content:// URIs that can be played inline inside chat using show_card(kind='video').",
            parameters = schema(
                props = mapOf(
                    "query" to prop("string", "Optional filename or folder filter"),
                    "limit" to prop("integer", "Max videos to return (1..20, default 8)"),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_EXTRACT,
            description = "Inspect a direct media link or web video page URL and extract a playable direct video stream URL (.mp4/.m3u8/.webm) for show_card(kind='video').",
            parameters = schema(
                required = listOf("url"),
                props = mapOf("url" to prop("string", "HTTP/HTTPS video URL or webpage URL")),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult = when (name) {
        TOOL_FIND -> findVideos(
            query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 8).coerceIn(1, 20),
        )
        TOOL_EXTRACT -> extractStream(
            url = args["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
        )
        else -> ToolResult("ERROR: unknown tool $name", null, null, null)
    }

    private suspend fun findVideos(query: String, limit: Int): ToolResult = withContext(Dispatchers.IO) {
        val ctx = context ?: return@withContext ToolResult("ERROR: Android context unavailable.", null, null, null)
        runCatching {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            )
            val rows = ArrayList<String>()
            ctx.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                while (cursor.moveToNext() && rows.size < limit) {
                    val name = cursor.getString(nameCol).orEmpty()
                    val bucket = cursor.getString(bucketCol).orEmpty()
                    if (query.isNotBlank() && !name.contains(query, ignoreCase = true) && !bucket.contains(query, ignoreCase = true)) {
                        continue
                    }
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val durSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L)
                    val sizeMb = "%.1f MB".format(cursor.getLong(sizeCol) / (1024.0 * 1024.0))
                    rows += "- $name ($bucket, ${durSec}s, $sizeMb) -> $uri"
                }
            }
            if (rows.isEmpty()) {
                ToolResult("OK: No matching videos found in MediaStore (check READ_MEDIA_VIDEO permission if gallery has videos).", null, null, null)
            } else {
                ToolResult(
                    "OK: Found ${rows.size} video(s). Use show_card with kind='video' and the content:// uri to play inline:\n${rows.joinToString("\n")}",
                    null,
                    null,
                    null,
                )
            }
        }.getOrElse { e ->
            ToolResult("ERROR: videos_find failed: ${e.message ?: e.javaClass.simpleName}", null, null, null)
        }
    }

    private suspend fun extractStream(url: String): ToolResult = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext ToolResult("ERROR: url must start with http:// or https://", null, null, null)
        }
        if (isDirectMediaUrl(url)) {
            return@withContext ToolResult("OK: Direct playable stream -> $url", null, null, null)
        }
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ToolResult("ERROR: HTTP ${resp.code} while inspecting $url", null, null, null)
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("video/") || contentType.contains("mpegurl")) {
                    return@withContext ToolResult("OK: Direct playable stream -> ${resp.request.url}", null, null, null)
                }
                val html = resp.body?.string().orEmpty().take(256_000)
                val extracted = extractStreamUrlFromHtml(html, resp.request.url.toString())
                if (extracted != null) {
                    ToolResult("OK: Extracted stream URL -> $extracted (use show_card with kind='video', uri='$extracted', source_url='$url')", null, null, null)
                } else {
                    ToolResult("OK: No direct .mp4/.m3u8 stream exposed in static HTML for $url (page may use DRM or JS-only player).", null, null, null)
                }
            }
        }.getOrElse { e ->
            ToolResult("ERROR: extract_video_stream failed: ${e.message ?: e.javaClass.simpleName}", null, null, null)
        }
    }

    companion object {
        const val TOOL_FIND = "videos_find"
        const val TOOL_EXTRACT = "extract_video_stream"
        private val STREAM_REGEX = Regex("""https?://[^\s"'<>]+?\.(?:mp4|m3u8|webm)(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)

        fun isDirectMediaUrl(url: String): Boolean {
            val clean = url.substringBefore('?').substringBefore('#').lowercase()
            return clean.endsWith(".mp4") || clean.endsWith(".m3u8") || clean.endsWith(".webm") || clean.endsWith(".mkv")
        }

        fun extractStreamUrlFromHtml(html: String, baseUrl: String): String? {
            if (html.isBlank()) return null
            val doc = Jsoup.parse(html, baseUrl)
            val ogVideo = doc.selectFirst("meta[property=og:video], meta[property=og:video:url], meta[property=og:video:secure_url]")
                ?.attr("abs:content")?.takeIf { it.startsWith("http") }
            if (ogVideo != null && isDirectMediaUrl(ogVideo)) return ogVideo
            val videoSrc = doc.selectFirst("video[src]")?.attr("abs:src")?.takeIf { it.startsWith("http") }
            if (videoSrc != null) return videoSrc
            val sourceSrc = doc.selectFirst("video source[src], source[src]")?.attr("abs:src")?.takeIf { it.startsWith("http") }
            if (sourceSrc != null) return sourceSrc
            val regexHit = STREAM_REGEX.find(html)?.value
            if (regexHit != null) return runCatching { URI(baseUrl).resolve(regexHit).toString() }.getOrDefault(regexHit)
            return ogVideo
        }
    }
}
