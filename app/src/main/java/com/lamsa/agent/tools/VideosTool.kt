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

/**
 * First-party video discovery for Lamsa's inline VideoCard player.
 * - `videos_find`: lists videos from Android MediaStore (`content://media/external/video/media/<id>`)
 *   so the agent can immediately embed and play them inside chat via `show_card(kind="video")`.
 * - `extract_video_stream`: accepts direct media URLs only. Page URLs are not inspected for hidden streams.
 */
class VideosTool(
    private val context: Context?,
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
            description = "Accept a direct media URL for show_card(kind='video'). Video page URLs are not extracted; use the official platform player.",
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
        ToolResult(
            "ERROR: This is a video page, not a direct media file. No stream extractor is available; nothing was downloaded.",
            null,
            null,
            null,
        )
    }

    companion object {
        const val TOOL_FIND = "videos_find"
        const val TOOL_EXTRACT = "extract_video_stream"
        fun isDirectMediaUrl(url: String): Boolean {
            val clean = url.substringBefore('?').substringBefore('#').lowercase()
            return clean.endsWith(".mp4") || clean.endsWith(".m3u8") || clean.endsWith(".webm") || clean.endsWith(".mkv")
        }
    }
}
