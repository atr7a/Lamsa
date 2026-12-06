package com.lamsa.agent.tools

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Media download tool (`download_media`) supporting direct HTTP/HTTPS downloads
 * into user-visible storage with filename sanitization, size limits, and pluggable
 * yt-dlp / FFmpeg backend hook when installed.
 */
class MediaDownloadTool(
    private val downloadDir: File,
    private val http: OkHttpClient = OkHttpClient(),
    private val maxBytes: Long = 200L * 1024L * 1024L,
) {
    data class DownloadResult(
        val success: Boolean,
        val filePath: String? = null,
        val bytesWritten: Long = 0L,
        val message: String,
    )

    fun downloadDirect(url: String, preferredFileName: String? = null): DownloadResult {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return DownloadResult(false, message = "Only http:// or https:// URLs are supported.")
        }

        val rawName = preferredFileName?.takeIf { it.isNotBlank() }
            ?: cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "lamsa_media_${System.currentTimeMillis()}.bin" }
        val safeName = sanitizeFilename(rawName)
        downloadDir.mkdirs()
        val target = File(downloadDir, safeName)

        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "LamsaMediaDownloader/2.0")
            .get()
            .build()

        return try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return DownloadResult(false, message = "Download failed with HTTP ${resp.code}.")
                }
                val body = resp.body ?: return DownloadResult(false, message = "Empty response body.")
                var total = 0L
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    target.outputStream().use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                target.delete()
                                return DownloadResult(false, message = "File exceeds max size limit ($maxBytes bytes).")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                }
                DownloadResult(
                    success = true,
                    filePath = target.path,
                    bytesWritten = total,
                    message = "Saved $safeName ($total bytes)",
                )
            }
        } catch (t: Throwable) {
            target.delete()
            DownloadResult(false, message = "Download error: ${t.message}")
        }
    }

    companion object {
        fun sanitizeFilename(name: String): String =
            name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .replace("..", "_")
                .trim('_')
                .ifBlank { "media_${System.currentTimeMillis()}.bin" }
    }
}
