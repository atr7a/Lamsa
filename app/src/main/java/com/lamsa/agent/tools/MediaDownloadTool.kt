package com.lamsa.agent.tools

import android.content.Context
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.coding.MediaEntry
import com.lamsa.agent.coding.OnDeviceRuntime
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

data class MediaDownloadOutcome(
    val ok: Boolean,
    val file: File? = null,
    val fileName: String? = null,
    val bytesWritten: Long = 0L,
    val mimeType: String? = null,
    val engine: String = "http",
    val message: String,
)

/**
 * Sovereign media & URL downloader tool (`download_media`, `download_url`).
 *
 * Security & correctness invariants:
 * - Strictly gated by [CapabilityAccessGate] (`ExtendedCapability.MEDIA_DOWNLOAD`, deny-by-default).
 * - Sanitizes all output filenames to prevent path traversal or shell metacharacters.
 * - Enforces a strict maximum byte limit ([maxSizeBytes]) during streaming so huge downloads cannot exhaust storage.
 * - Uses direct OkHttp streaming for direct file URLs only. Page URLs are not extracted or downloaded.
 */
class MediaDownloadTool(
    private val outputDirProvider: () -> File,
    private val appContext: Context? = null,
    private val gateProvider: () -> CapabilityAccessGate = { CapabilityAccessGate.DENY_ALL },
    private val http: OkHttpClient = OkHttpClient(),
    private val maxSizeBytes: Long = DEFAULT_MAX_BYTES,
    private val mediaStorePublisher: ((File, String?) -> String?)? = null,
    /** WP-8 media index: skips re-downloads of known URLs/video ids and records every success. */
    private val runtime: OnDeviceRuntime? = null,
) : ToolModule {

    override val specs: List<ToolSpec> get() = SPECS

    override val offered: Set<String>
        get() = if (gateProvider().isEnabled(ExtendedCapability.MEDIA_DOWNLOAD)) {
            setOf(TOOL_DOWNLOAD_MEDIA, TOOL_DOWNLOAD_URL)
        } else {
            emptySet()
        }

    override fun handles(name: String): Boolean = name == TOOL_DOWNLOAD_MEDIA || name == TOOL_DOWNLOAD_URL

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val check = gateProvider().check(ExtendedCapability.MEDIA_DOWNLOAD)
        if (check is CapabilityGateResult.Denied) {
            return ToolResult(check.reason, null, null, null)
        }
        val url = (args["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val requestedName = (args["filename"] as? JsonPrimitive)?.contentOrNull?.trim()
        val audioOnly = (args["audio_only"] as? JsonPrimitive)?.contentOrNull?.equals("true", ignoreCase = true) == true
        appContext?.let { app ->
            return ToolResult(queueDownload(app, name, url, requestedName, audioOnly), null, null, null)
        }
        val outcome = if (name == TOOL_DOWNLOAD_MEDIA) {
            downloadMedia(url = url, preferredFileName = requestedName, audioOnly = audioOnly)
        } else {
            downloadDirectUrl(url = url, preferredFileName = requestedName)
        }
        val prefix = if (outcome.ok) "OK: " else "ERROR: "
        val msg = if (outcome.message.startsWith("BLOCKED:") || outcome.message.startsWith("OK:") || outcome.message.startsWith("ERROR:")) {
            outcome.message
        } else {
            prefix + outcome.message
        }
        return ToolResult(msg, null, null, null)
    }

    suspend fun downloadMedia(
        url: String,
        preferredFileName: String? = null,
        audioOnly: Boolean = false,
        quality: String? = null,
    ): MediaDownloadOutcome = withContext(Dispatchers.IO) {
        val gateCheck = gateProvider().check(ExtendedCapability.MEDIA_DOWNLOAD)
        if (gateCheck is CapabilityGateResult.Denied) {
            return@withContext MediaDownloadOutcome(ok = false, message = gateCheck.reason)
        }
        val parsed = validateUrl(url)
            ?: return@withContext MediaDownloadOutcome(
                ok = false,
                message = "Invalid URL: only http:// and https:// URLs are supported.",
            )
        if (audioOnly) {
            return@withContext MediaDownloadOutcome(
                ok = false,
                message = "Audio extraction is not supported. Provide a direct audio file URL instead.",
            )
        }
        if (!quality.isNullOrBlank()) {
            return@withContext MediaDownloadOutcome(
                ok = false,
                message = "Quality selectors are not supported. Provide a direct media file URL.",
            )
        }
        if (isStreamingPlatformHost(parsed.host) && !isDirectMediaUrl(parsed)) {
            return@withContext MediaDownloadOutcome(
                ok = false,
                message = "This is a media page, not a direct file. Page video/audio extraction is not supported.",
            )
        }
        val outDir = outputDirProvider().apply { mkdirs() }

        // WP-8 media index: a direct file URL downloaded before is served from disk, never re-fetched.
        cachedOutcome(url)?.let { return@withContext it }

        downloadDirectUrl(url, preferredFileName)
    }

    suspend fun downloadMediaOrQueue(
        url: String,
        preferredFileName: String? = null,
        audioOnly: Boolean = false,
        quality: String? = null,
    ): MediaDownloadOutcome {
        val gateCheck = gateProvider().check(ExtendedCapability.MEDIA_DOWNLOAD)
        if (gateCheck is CapabilityGateResult.Denied) {
            return MediaDownloadOutcome(ok = false, message = gateCheck.reason)
        }
        if (audioOnly) {
            return MediaDownloadOutcome(
                ok = false,
                message = "Audio extraction is not supported. Provide a direct audio file URL instead.",
            )
        }
        if (!quality.isNullOrBlank()) {
            return MediaDownloadOutcome(
                ok = false,
                message = "Quality selectors are not supported. Provide a direct media file URL.",
            )
        }
        val context = appContext ?: return downloadMedia(url, preferredFileName, audioOnly, quality)
        val message = queueDownload(context, TOOL_DOWNLOAD_MEDIA, url, preferredFileName, audioOnly)
        return MediaDownloadOutcome(ok = message.startsWith("OK:"), engine = "workmanager", message = message)
    }

    suspend fun downloadDirectUrlOrQueue(
        url: String,
        preferredFileName: String? = null,
    ): MediaDownloadOutcome {
        val gateCheck = gateProvider().check(ExtendedCapability.MEDIA_DOWNLOAD)
        if (gateCheck is CapabilityGateResult.Denied) {
            return MediaDownloadOutcome(ok = false, message = gateCheck.reason)
        }
        val context = appContext ?: return downloadDirectUrl(url, preferredFileName)
        val message = queueDownload(context, TOOL_DOWNLOAD_URL, url, preferredFileName, audioOnly = false)
        return MediaDownloadOutcome(ok = message.startsWith("OK:"), engine = "workmanager", message = message)
    }

    suspend fun downloadDirectUrl(
        url: String,
        preferredFileName: String? = null,
        onProgress: ((received: Long, total: Long) -> Unit)? = null,
    ): MediaDownloadOutcome = withContext(Dispatchers.IO) {
        val gateCheck = gateProvider().check(ExtendedCapability.MEDIA_DOWNLOAD)
        if (gateCheck is CapabilityGateResult.Denied) {
            return@withContext MediaDownloadOutcome(ok = false, message = gateCheck.reason)
        }
        val parsed = validateUrl(url)
            ?: return@withContext MediaDownloadOutcome(
                ok = false,
                message = "Invalid URL: only http:// and https:// URLs are supported.",
            )
        if (isStreamingPlatformHost(parsed.host) && !isDirectMediaUrl(parsed)) {
            return@withContext MediaDownloadOutcome(
                ok = false,
                message = "This is a media page, not a direct file. Page video/audio extraction is not supported.",
            )
        }
        val outDir = outputDirProvider().apply { mkdirs() }
        cachedOutcome(url)?.let { return@withContext it }
        val partial = partialFile(outDir, url)
        val resumedBytes = if (partial.isFile) partial.length() else 0L
        var baseBytes = resumedBytes
        val requestBuilder = Request.Builder()
            .url(parsed)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .get()
        if (resumedBytes > 0L) requestBuilder.header("Range", "bytes=$resumedBytes-")
        val req = requestBuilder.build()
        try {
            http.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url
                if (!resp.isSuccessful) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        message = "Download failed with HTTP ${resp.code} at $finalUrl.",
                    )
                }
                if (resp.code == 206 && resumedBytes == 0L) {
                    return@withContext MediaDownloadOutcome(ok = false, message = "Download failed: unexpected partial response.")
                }
                val append = resumedBytes > 0L && resp.code == 206
                if (append) {
                    val rangeStart = Regex("bytes (\\d+)-").find(resp.header("Content-Range").orEmpty())
                        ?.groupValues?.getOrNull(1)?.toLongOrNull()
                    if (rangeStart != resumedBytes) {
                        return@withContext MediaDownloadOutcome(ok = false, message = "Download failed: server returned the wrong resume range.")
                    }
                } else if (resumedBytes > 0L) {
                    partial.delete()
                    baseBytes = 0L
                }
                val contentLength = resp.header("Content-Length")?.toLongOrNull()
                if (contentLength != null && baseBytes + contentLength > maxSizeBytes) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        message = "Download refused: remote file ($contentLength bytes) exceeds safety cap of $maxSizeBytes bytes.",
                    )
                }
                val mimeType = resp.header("Content-Type")?.substringBefore(';')?.trim()
                if (mimeType.equals("text/html", ignoreCase = true) &&
                    !resp.header("Content-Disposition").orEmpty().contains("attachment", ignoreCase = true)
                ) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        engine = "http",
                        mimeType = mimeType,
                        message = "ERROR: The URL returned a web page, not a direct file. Nothing was saved.",
                    )
                }
                val isHlsManifest = finalUrl.encodedPath.substringAfterLast('/', "").substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
                    mimeType.equals("application/vnd.apple.mpegurl", ignoreCase = true) ||
                    mimeType.equals("application/x-mpegURL", ignoreCase = true)
                if (isHlsManifest) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        engine = "http",
                        mimeType = mimeType,
                        message = "The URL returned an HLS playlist (.m3u8), not a video file. Provide a direct MP4/WebM file URL; Lamsa will not report a playlist as a completed video download.",
                    )
                }
                val rawName = preferredFileName?.takeIf { it.isNotBlank() }
                    ?: extractDispositionFilename(resp.header("Content-Disposition"))
                    ?: finalUrl.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() }
                    ?: "download${extensionForMime(mimeType)}"
                val safeName = sanitizeFilename(rawName, fallbackExt = extensionForMime(mimeType))
                val target = resolveUniqueFile(outDir, safeName)
                val body = resp.body ?: return@withContext MediaDownloadOutcome(
                    ok = false,
                    message = "Empty response body.",
                )
                var total = baseBytes
                var lastReport = 0L
                val bodyLength = body.contentLength()
                val expected = if (bodyLength >= 0L) baseBytes + bodyLength else -1L
                val buf = ByteArray(16 * 1024)
                try {
                    body.byteStream().use { input ->
                        FileOutputStream(partial, append).use { output ->
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                total += read
                                if (total > maxSizeBytes) {
                                    throw IOException("SIZE_CAP_EXCEEDED")
                                }
                                output.write(buf, 0, read)
                                val now = System.currentTimeMillis()
                                if (onProgress != null && now - lastReport >= 500) {
                                    lastReport = now
                                    onProgress(total, expected)
                                }
                            }
                            output.flush()
                        }
                    }
                    if (expected >= 0L && total != expected) throw IOException("INCOMPLETE_DOWNLOAD")
                } catch (e: IOException) {
                    if (e.message == "SIZE_CAP_EXCEEDED") {
                        partial.delete()
                        return@withContext MediaDownloadOutcome(
                            ok = false,
                            message = "Download aborted: stream exceeded safety cap of $maxSizeBytes bytes.",
                        )
                    }
                    throw e
                }
                if (!partial.renameTo(target)) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        message = "Download failed: could not finalize ${target.name}.",
                    )
                }
                val publishedUri = mediaStorePublisher?.invoke(target, mimeType)
                val locationNote = if (publishedUri != null) " (MediaStore: $publishedUri)" else ""
                val outcome = MediaDownloadOutcome(
                    ok = true,
                    file = target,
                    fileName = target.name,
                    bytesWritten = total,
                    mimeType = mimeType,
                    engine = "http",
                    message = "Downloaded ${target.name} ($total bytes) from $finalUrl to ${target.absolutePath}$locationNote",
                )
                rememberDownload(url, outcome)
                outcome
            }
        } catch (e: Exception) {
            MediaDownloadOutcome(
                ok = false,
                message = "Download error: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    private fun partialFile(outDir: File, url: String): File {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
        return File(outDir, ".lamsa-$digest.part")
    }

    /**
     * WP-8: when the media index already holds this URL (or its video id) and the file still
     * exists, the download is skipped entirely.
     */
    private fun cachedOutcome(url: String): MediaDownloadOutcome? {
        val index = runtime ?: return null
        val entry = index.findMedia(url = url, videoId = extractVideoId(url)) ?: return null
        val file = File(entry.localPath)
        return MediaDownloadOutcome(
            ok = true,
            file = file,
            fileName = file.name,
            bytesWritten = entry.sizeBytes,
            engine = "cache",
            message = "Already in the media index: ${entry.localPath} (${entry.sizeBytes} bytes) — re-download skipped.",
        )
    }

    private fun rememberDownload(url: String, outcome: MediaDownloadOutcome) {
        val index = runtime ?: return
        val file = outcome.file ?: return
        if (!outcome.ok) return
        index.recordMedia(
            MediaEntry(
                url = url,
                videoId = extractVideoId(url),
                title = file.name,
                localPath = file.absolutePath,
                sizeBytes = outcome.bytesWritten,
                downloadedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun queueDownload(
        context: Context,
        toolName: String,
        url: String,
        preferredFileName: String?,
        audioOnly: Boolean,
    ): String {
        val parsed = validateUrl(url) ?: return "ERROR: Invalid URL: only http:// and https:// URLs are supported."
        if (audioOnly) return "ERROR: Audio extraction is not supported. Provide a direct audio file URL instead."
        if (isStreamingPlatformHost(parsed.host) && !isDirectMediaUrl(parsed)) {
            return "ERROR: This is a media page, not a direct file. Page video/audio extraction is not supported."
        }
        val label = preferredFileName?.takeIf { it.isNotBlank() }
            ?: parsed.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() }
            ?: parsed.host
        val request = OneTimeWorkRequestBuilder<DirectFileDownloadWorker>()
            .addTag(DirectFileDownloadWorker.TAG)
            .addTag(DirectFileDownloadWorker.TAG_NAME_PREFIX + label.take(120))
            .setInputData(
                workDataOf(
                    DirectFileDownloadWorker.KEY_URL to url,
                    DirectFileDownloadWorker.KEY_FILENAME to preferredFileName,
                    DirectFileDownloadWorker.KEY_OUTPUT_DIR to outputDirProvider().absolutePath,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
        val action = if (toolName == TOOL_DOWNLOAD_URL) "direct file" else "direct media file"
        return "OK: Queued $action download ${request.id}. It continues if Lamsa closes and saves to Downloads/Lamsa when complete."
    }

    /** Best-effort video id: YouTube `v=`/`youtu.be` and `shorts` forms, else blank. */
    private fun extractVideoId(raw: String): String {
        val url = raw.toHttpUrlOrNull() ?: return ""
        return when {
            url.host.contains("youtube.com") -> url.queryParameter("v").orEmpty().ifBlank {
                url.pathSegments.lastOrNull()?.takeIf { url.pathSegments.contains("shorts") || url.pathSegments.contains("embed") }.orEmpty()
            }
            url.host == "youtu.be" -> url.pathSegments.firstOrNull().orEmpty()
            else -> ""
        }
    }

    companion object {
        const val TOOL_DOWNLOAD_MEDIA = "download_media"
        const val TOOL_DOWNLOAD_URL = "download_url"
        const val DEFAULT_MAX_BYTES = 250L * 1024L * 1024L // 250 MB

        private val STREAMING_HOSTS = setOf(
            "youtube.com",
            "youtu.be",
            "tiktok.com",
            "instagram.com",
            "x.com",
            "twitter.com",
            "facebook.com",
            "fb.watch",
            "vimeo.com",
            "soundcloud.com",
            "reddit.com",
            "twitch.tv",
        )

        val SPECS: List<ToolSpec> = listOf(
            ToolSpec(
                name = TOOL_DOWNLOAD_MEDIA,
                description = "Download a direct media file URL only. Page links from YouTube and social platforms are never extracted or downloaded.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("url") {
                            put("type", "string")
                            put("description", "HTTP or HTTPS media URL to download.")
                        }
                        putJsonObject("filename") {
                            put("type", "string")
                            put("description", "Optional desired filename (sanitized automatically).")
                        }
                        putJsonObject("audio_only") {
                            put("type", "boolean")
                            put("description", "Unsupported for page links; direct audio files should use download_url.")
                        }
                    }
                    put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("url"))))
                },
            ),
            ToolSpec(
                name = TOOL_DOWNLOAD_URL,
                description = "Download a direct file, image, document, or archive from an HTTP/HTTPS URL into Lamsa Downloads with filename sanitization and size safety cap.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("url") {
                            put("type", "string")
                            put("description", "Direct HTTP or HTTPS file URL.")
                        }
                        putJsonObject("filename") {
                            put("type", "string")
                            put("description", "Optional desired filename.")
                        }
                    }
                    put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("url"))))
                },
            ),
        )

        fun isStreamingPlatformHost(host: String): Boolean {
            val lower = host.lowercase(Locale.US)
            return STREAMING_HOSTS.any { lower == it || lower.endsWith(".$it") }
        }

        private fun isDirectMediaUrl(url: okhttp3.HttpUrl): Boolean =
            url.encodedPath.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.US) in
                setOf("mp3", "m4a", "aac", "wav", "ogg", "mp4", "webm", "mkv", "m4v", "m3u8")

        fun sanitizeFilename(raw: String, fallbackExt: String = ".bin"): String {
            // Strip any directory components first, then remove unsafe characters.
            val base = raw.replace('\\', '/').substringAfterLast('/')
                .replace(Regex("[\\u0000-\\u001F<>:\"/\\\\|?*]"), "_")
                .replace(Regex("\\s+"), "_")
                .trim('.', '_', ' ')
            val cleaned = if (base.isEmpty() || base == "." || base == "..") "lamsa_download" else base
            val truncated = if (cleaned.length > 96) {
                val dot = cleaned.lastIndexOf('.')
                if (dot in 1 until cleaned.length - 1) {
                    val ext = cleaned.substring(dot).take(12)
                    cleaned.substring(0, (96 - ext.length).coerceAtLeast(8)) + ext
                } else {
                    cleaned.take(96)
                }
            } else {
                cleaned
            }
            return if ('.' in truncated || fallbackExt.isEmpty()) truncated else truncated + fallbackExt
        }

        private fun validateUrl(raw: String) = raw.trim().toHttpUrlOrNull()?.takeIf {
            it.scheme == "http" || it.scheme == "https"
        }

        private fun extractDispositionFilename(header: String?): String? {
            if (header.isNullOrBlank()) return null
            val match = Regex("""filename\*?=(?:UTF-8'')?"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE).find(header)
            return match?.groupValues?.getOrNull(1)?.trim()
        }

        private fun extensionForMime(mimeType: String?): String = when (mimeType?.lowercase(Locale.US)) {
            "video/mp4" -> ".mp4"
            "video/webm" -> ".webm"
            "audio/mpeg", "audio/mp3" -> ".mp3"
            "audio/mp4", "audio/m4a" -> ".m4a"
            "audio/ogg" -> ".ogg"
            "image/jpeg" -> ".jpg"
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            "application/pdf" -> ".pdf"
            "application/zip" -> ".zip"
            "application/json" -> ".json"
            "text/plain" -> ".txt"
            "text/html" -> ".html"
            else -> ".bin"
        }

        private fun resolveUniqueFile(dir: File, safeName: String): File {
            val first = File(dir, safeName)
            if (!first.exists()) return first
            val dot = safeName.lastIndexOf('.')
            val stem = if (dot > 0) safeName.substring(0, dot) else safeName
            val ext = if (dot > 0) safeName.substring(dot) else ""
            for (i in 1..999) {
                val candidate = File(dir, "${stem}_$i$ext")
                if (!candidate.exists()) return candidate
            }
            return File(dir, "${stem}_${System.currentTimeMillis()}$ext")
        }
    }
}
