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

data class YtDlpUpdateOutcome(
    val ok: Boolean,
    val version: String,
    val message: String,
)

/** Process-wide, serialized initialization for the bundled yt-dlp and FFmpeg runtimes. */
private object YtDlpRuntime {
    private val initLock = Any()
    private val updateLock = Any()
    @Volatile private var initialized = false

    fun ensureInitialized(context: Context) = synchronized(initLock) {
        if (initialized) return@synchronized
        val appContext = context.applicationContext
        val ytClass = Class.forName("com.yausername.youtubedl_android.YoutubeDL")
        val instance = ytClass.getMethod("getInstance").invoke(null)
        ytClass.getMethod("init", Context::class.java).invoke(instance, appContext)
        val ffmpegClass = Class.forName("com.yausername.ffmpeg.FFmpeg")
        val ffmpeg = ffmpegClass.getMethod("getInstance").invoke(null)
        ffmpegClass.getMethod("init", Context::class.java).invoke(ffmpeg, appContext)
        initialized = true
    }

    fun isInitialized(): Boolean = initialized

    fun <T> withUpdateLock(block: () -> T): T = synchronized(updateLock) { block() }
}

/**
 * Sovereign media & URL downloader tool (`download_media`, `download_url`).
 *
 * Security & correctness invariants:
 * - Strictly gated by [CapabilityAccessGate] (`ExtendedCapability.MEDIA_DOWNLOAD`, deny-by-default).
 * - Sanitizes all output filenames to prevent path traversal or shell metacharacters.
 * - Enforces a strict maximum byte limit ([maxSizeBytes]) during streaming so huge downloads cannot exhaust storage.
 * - Integrates cleanly with `youtubedl-android` (`yt-dlp` + `FFmpeg` arm64-v8a) via reflection when bundled,
 *   and supports direct OkHttp streaming for direct media/file URLs with optional MediaStore publishing.
 */
class MediaDownloadTool(
    private val outputDirProvider: () -> File,
    private val appContext: Context? = null,
    private val gateProvider: () -> CapabilityAccessGate = { CapabilityAccessGate.DENY_ALL },
    private val http: OkHttpClient = OkHttpClient(),
    private val maxSizeBytes: Long = DEFAULT_MAX_BYTES,
    private val ytDlpExecutor: (suspend (url: String, outputDir: File, audioOnly: Boolean, quality: String?) -> MediaDownloadOutcome)? = null,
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
        val quality = (args["quality"] as? JsonPrimitive)?.contentOrNull?.trim()

        val outcome = if (name == TOOL_DOWNLOAD_MEDIA) {
            downloadMedia(url = url, preferredFileName = requestedName, audioOnly = audioOnly, quality = quality)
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
        val outDir = outputDirProvider().apply { mkdirs() }

        // WP-8 media index: a URL downloaded before is served from disk, never re-fetched.
        cachedOutcome(url)?.let { return@withContext it }

        // Prefer yt-dlp bridge for streaming platforms or explicit audio extraction.
        if (audioOnly || isStreamingPlatformHost(parsed.host)) {
            val custom = ytDlpExecutor
            if (custom != null) {
                return@withContext custom(url, outDir, audioOnly, quality)
            }
            val reflected = tryYoutubeDlAndroid(url, outDir, audioOnly, quality)
            if (reflected != null) {
                rememberDownload(url, reflected)
                return@withContext reflected
            }
            if (isStreamingPlatformHost(parsed.host)) {
                return@withContext MediaDownloadOutcome(
                    ok = false,
                    engine = "yt-dlp",
                    message = "Streaming platform (${parsed.host}) cannot be extracted by the built-in direct HTTP engine. Provide a direct media URL (.mp4/.mp3/.m3u8) instead — do not loop on Settings Update yt-dlp.",
                )
            }
        }
        downloadDirectUrl(url, preferredFileName)
    }

    suspend fun downloadDirectUrl(
        url: String,
        preferredFileName: String? = null,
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
        val outDir = outputDirProvider().apply { mkdirs() }
        cachedOutcome(url)?.let { return@withContext it }
        val req = Request.Builder()
            .url(parsed)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url
                if (!resp.isSuccessful) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        message = "Download failed with HTTP ${resp.code} at $finalUrl.",
                    )
                }
                val contentLength = resp.header("Content-Length")?.toLongOrNull()
                if (contentLength != null && contentLength > maxSizeBytes) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        message = "Download refused: remote file ($contentLength bytes) exceeds safety cap of $maxSizeBytes bytes.",
                    )
                }
                val mimeType = resp.header("Content-Type")?.substringBefore(';')?.trim()
                val isHlsManifest = finalUrl.encodedPath.substringAfterLast('/', "").substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
                    mimeType.equals("application/vnd.apple.mpegurl", ignoreCase = true) ||
                    mimeType.equals("application/x-mpegURL", ignoreCase = true)
                if (isHlsManifest) {
                    return@withContext MediaDownloadOutcome(
                        ok = false,
                        engine = "http",
                        mimeType = mimeType,
                        message = "The URL returned an HLS playlist (.m3u8), not a video file. Resolve it with yt-dlp or provide a direct MP4/WebM URL; Lamsa will not report a tiny playlist as a completed video download.",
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
                var total = 0L
                val buf = ByteArray(16 * 1024)
                try {
                    body.byteStream().use { input ->
                        FileOutputStream(target).use { output ->
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                total += read
                                if (total > maxSizeBytes) {
                                    throw IOException("SIZE_CAP_EXCEEDED")
                                }
                                output.write(buf, 0, read)
                            }
                            output.flush()
                        }
                    }
                } catch (e: IOException) {
                    target.delete()
                    if (e.message == "SIZE_CAP_EXCEEDED") {
                        return@withContext MediaDownloadOutcome(
                            ok = false,
                            message = "Download aborted: stream exceeded safety cap of $maxSizeBytes bytes.",
                        )
                    }
                    throw e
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

    /**
     * Reflectively invokes `com.yausername.youtubedl_android.YoutubeDL` if the optional native package
     * is present in the APK classpath. Returns null when not installed so caller can degrade gracefully.
     */
    private fun tryYoutubeDlAndroid(
        url: String,
        outDir: File,
        audioOnly: Boolean,
        quality: String?,
    ): MediaDownloadOutcome? {
        return try {
            val ytClass = Class.forName("com.yausername.youtubedl_android.YoutubeDL")
            val reqClass = Class.forName("com.yausername.youtubedl_android.YoutubeDLRequest")
            val context = appContext ?: return null
            // This is guarded by a process-wide lock; extraction never re-initializes the Python runtime.
            YtDlpRuntime.ensureInitialized(context)
            val instance = ytClass.getMethod("getInstance").invoke(null)

            val req = reqClass.getConstructor(String::class.java).newInstance(url)
            val addOption = reqClass.getMethod("addOption", String::class.java, String::class.java)
            val addFlag = reqClass.getMethod("addOption", String::class.java)
            addOption.invoke(req, "-o", File(outDir, "%(title).80s.%(ext)s").absolutePath)
            addFlag.invoke(req, "--no-playlist")
            addFlag.invoke(req, "--no-progress")
            addOption.invoke(req, "--max-filesize", "${((maxSizeBytes + 1_048_575L) / 1_048_576L).coerceAtLeast(1L)}M")
            if (audioOnly) {
                addFlag.invoke(req, "-x")
                addOption.invoke(req, "--audio-format", "mp3")
            } else if (!quality.isNullOrBlank()) {
                val safeQuality = quality.takeIf { it.matches(Regex("[A-Za-z0-9_\\[\\].+/-]{1,80}")) }
                    ?: return MediaDownloadOutcome(
                        ok = false,
                        engine = "yt-dlp",
                        message = "Invalid format selector. Use a documented yt-dlp format expression.",
                    )
                addOption.invoke(req, "-f", safeQuality)
            }
            val before = outDir.listFiles().orEmpty().map { it.canonicalPath }.toSet()
            val executeMethod = ytClass.getMethod("execute", reqClass)
            val response = executeMethod.invoke(instance, req)
            val exitCode = response?.javaClass?.getMethod("getExitCode")?.invoke(response) as? Int ?: -1
            if (exitCode == 0) {
                val newest = outDir.listFiles()
                    ?.filter { it.isFile && it.canonicalPath !in before }
                    ?.maxByOrNull { it.lastModified() }
                MediaDownloadOutcome(
                    ok = true,
                    file = newest,
                    fileName = newest?.name,
                    bytesWritten = newest?.length() ?: 0L,
                    engine = "yt-dlp",
                    message = "Downloaded via yt-dlp: ${newest?.absolutePath ?: outDir.absolutePath}",
                )
            } else {
                MediaDownloadOutcome(
                    ok = false,
                    engine = "yt-dlp",
                    message = "yt-dlp exited with code $exitCode.",
                )
            }
        } catch (_: ClassNotFoundException) {
            null
        } catch (e: Exception) {
            MediaDownloadOutcome(
                ok = false,
                engine = "yt-dlp",
                message = "yt-dlp invocation error: ${e.message ?: e.javaClass.simpleName}",
            )
        }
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
                description = "Download video, audio, or media from a URL (YouTube, social media via yt-dlp when installed, or direct media URLs) into Lamsa Downloads.",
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
                            put("description", "If true, extract audio only (MP3) when using yt-dlp.")
                        }
                        putJsonObject("quality") {
                            put("type", "string")
                            put("description", "Optional yt-dlp format selector (e.g. 'best[height<=720]').")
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

        /** Status probe only: it never initializes or updates the extractor. */
        fun engineStatus(context: Context): String = try {
            val ytClass = Class.forName("com.yausername.youtubedl_android.YoutubeDL")
            Class.forName("com.yausername.ffmpeg.FFmpeg")
            if (!YtDlpRuntime.isInitialized()) {
                "yt-dlp bundled; initialization has not succeeded in this process."
            } else {
                val instance = ytClass.getMethod("getInstance").invoke(null)
                val version = ytClass.getMethod("version", Context::class.java)
                    .invoke(instance, context.applicationContext)?.toString()?.takeIf { it.isNotBlank() }
                    ?: "unknown"
                "yt-dlp ready ($version)."
            }
        } catch (_: ClassNotFoundException) {
            "Direct HTTP only; yt-dlp/FFmpeg is not bundled in this APK."
        } catch (e: Exception) {
            val root = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e.cause ?: e
            "yt-dlp status unavailable: ${root.message ?: root.javaClass.simpleName}"
        }

        /** Availability comes from loaded runtime classes, not from localized status text. */
        fun ytDlpAvailable(): Boolean = try {
            Class.forName("com.yausername.youtubedl_android.YoutubeDL")
            Class.forName("com.yausername.ffmpeg.FFmpeg")
            true
        } catch (_: Throwable) {
            false
        }

        fun checkOrUpdateYtDlp(context: Context): YtDlpUpdateOutcome = YtDlpRuntime.withUpdateLock {
            try {
                YtDlpRuntime.ensureInitialized(context)
                val ytClass = Class.forName("com.yausername.youtubedl_android.YoutubeDL")
                val instance = ytClass.getMethod("getInstance").invoke(null)
                val appContext = context.applicationContext

                // youtubedl-android 0.17+ exposes updateYoutubeDL(Context, UpdateChannel).
                // Resolve the enum from the actual runtime class and never call a stale signature first.
                val updateMethod = ytClass.methods.firstOrNull { method ->
                    method.name == "updateYoutubeDL" &&
                        method.parameterTypes.size == 2 &&
                        Context::class.java.isAssignableFrom(method.parameterTypes[0]) &&
                        method.parameterTypes[1].isEnum
                } ?: ytClass.methods.firstOrNull { method ->
                    method.name == "updateYoutubeDL" &&
                        method.parameterTypes.contentEquals(arrayOf(Context::class.java))
                } ?: throw NoSuchMethodException("No supported updateYoutubeDL(Context, UpdateChannel) method")

                val status = if (updateMethod.parameterTypes.size == 2) {
                    val channelType = updateMethod.parameterTypes[1]
                    val stable = channelType.enumConstants?.firstOrNull { it.toString().equals("STABLE", ignoreCase = true) }
                        ?: throw IllegalStateException("yt-dlp UpdateChannel.STABLE is unavailable")
                    updateMethod.invoke(instance, appContext, stable)
                } else {
                    updateMethod.invoke(instance, appContext)
                }

                val version = ytClass.getMethod("version", Context::class.java)
                    .invoke(instance, appContext)?.toString()?.takeIf { it.isNotBlank() }
                    ?: "unknown"
                YtDlpUpdateOutcome(
                    ok = true,
                    version = version,
                    message = "yt-dlp update completed ($version, status=${status ?: "unknown"}).",
                )
            } catch (_: ClassNotFoundException) {
                YtDlpUpdateOutcome(
                    ok = false,
                    version = "not-installed",
                    message = "yt-dlp is not bundled in this APK. Direct HTTP downloads remain available for direct file URLs only; platform extraction is unavailable.",
                )
            } catch (e: Exception) {
                val root = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e.cause ?: e
                YtDlpUpdateOutcome(
                    ok = false,
                    version = "error",
                    message = "yt-dlp update failed: ${root.message ?: root.javaClass.simpleName}",
                )
            }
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
