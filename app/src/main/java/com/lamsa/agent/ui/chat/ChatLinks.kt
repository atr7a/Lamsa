package com.lamsa.agent.ui.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.content.FileProvider
import com.lamsa.agent.i18n.tr
import java.io.File
import java.io.IOException

/**
 * The chat workspace's link handling, centralized and honest:
 *
 * - [openUrlWithChooser] / [openUrl]: http(s) only, opens a system app chooser via ACTION_VIEW — never
 *   `javascript:` / `file:` / any other scheme.
 * - [openPathWithChooser] / [openPath]: a local file reference from a message. Resolved against
 *   app-readable roots (and external storage when MANAGE_EXTERNAL_STORAGE is granted); opening goes
 *   through FileProvider + Intent.createChooser so the user always chooses which app handles it.
 */
object ChatLinks {
    /** Marker scheme used only inside AnnotatedString links; a click never reaches the OS with it. */
    const val TAG_SCHEME = "lamsa-file"

    fun tagFor(path: String): String = "$TAG_SCHEME://$path"

    fun openUrl(context: Context, url: String): Boolean = openUrlWithChooser(context, url)

    fun openUrlWithChooser(context: Context, url: String, chooserTitle: String? = null): Boolean {
        val safe = url.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
        if (safe == null) {
            Toast.makeText(context, tr("This link type can't be opened", "لا يمكن فتح هذا النوع من الروابط"), Toast.LENGTH_SHORT).show()
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val chooser = Intent.createChooser(intent, chooserTitle ?: tr("Open link with…", "فتح الرابط باستخدام…"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, tr("No app can open this", "لا يوجد تطبيق يفتح هذا"), Toast.LENGTH_SHORT).show()
            false
        } catch (e: SecurityException) {
            Toast.makeText(context, tr("No app can open this", "لا يوجد تطبيق يفتح هذا"), Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun shareUrl(context: Context, url: String): Boolean {
        val safe = url.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            ?: return false
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, safe)
        return try {
            context.startActivity(
                Intent.createChooser(send, tr("Share link", "مشاركة الرابط")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /** What really happened when the user tapped a file reference; the message is shown verbatim. */
    enum class OpenResult(val message: String) {
        OPENED(""),
        NOT_FOUND("File not found — it isn't on this phone anymore"),
        DENIED("Access denied — Android does not let Lamsa read this location; open it from your file manager"),
        NO_VIEWER("No app on this phone opens this file type"),
        UNSAFE("This path is outside the locations Lamsa can open"),
    }

    /** The roots a chat file reference may open: everything the app can genuinely read. */
    fun allowedRoots(context: Context): List<File> = buildList {
        add(context.filesDir)
        add(context.cacheDir)
        context.getExternalFilesDir(null)?.let { add(it) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)) {
            runCatching { Environment.getExternalStorageDirectory() }.getOrNull()?.let { add(it) }
        }
    }

    /**
     * Resolves [raw] to a readable file under [roots], or null. Traversal (`..`, symlinks escaping a
     * root) never resolves: the canonical path must stay inside a root.
     */
    fun resolve(raw: String, roots: List<File>): File? {
        val cleaned = raw.trim().removePrefix("file://").let { java.net.URLDecoder.decode(it, Charsets.UTF_8) }
        if (cleaned.contains("..") || cleaned.contains('\u0000')) return null
        val candidate = File(cleaned)
        return try {
            val canonical = candidate.canonicalFile
            roots.firstOrNull { root ->
                canonical.path == root.canonicalFile.path || canonical.path.startsWith(root.canonicalFile.path + File.separator)
            } ?: return null
            candidate
        } catch (e: IOException) {
            null
        }
    }

    /** Opens [raw] directly or through the app chooser. */
    fun openPath(context: Context, raw: String): OpenResult = openPathWithChooser(context, raw)

    /** Opens [raw] via FileProvider + Intent.createChooser so the user picks the viewer app. */
    fun openPathWithChooser(context: Context, raw: String, chooserTitle: String? = null): OpenResult {
        val resolved = resolve(raw, allowedRoots(context)) ?: return OpenResult.DENIED
        if (!resolved.isFile) return OpenResult.NOT_FOUND
        if (!resolved.canRead()) return OpenResult.DENIED
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".attachments", resolved)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, guessMime(resolved.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(intent, chooserTitle ?: tr("Open file with…", "فتح الملف باستخدام…"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(chooser)
            OpenResult.OPENED
        } catch (e: ActivityNotFoundException) {
            OpenResult.NO_VIEWER
        } catch (e: SecurityException) {
            OpenResult.DENIED
        } catch (e: Exception) {
            OpenResult.DENIED
        }
    }

    /** The message for an [OpenResult], or null when the file simply opened. */
    fun messageFor(result: OpenResult): String? = when (result) {
        OpenResult.OPENED -> null
        else -> tr(result.message)
    }

    private val mimes = mapOf(
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/plain",
        "log" to "text/plain",
        "kt" to "text/plain",
        "java" to "text/plain",
        "py" to "text/plain",
        "js" to "text/plain",
        "ts" to "text/plain",
        "sh" to "text/plain",
        "xml" to "text/xml",
        "yaml" to "text/plain",
        "yml" to "text/plain",
        "json" to "application/json",
        "csv" to "text/csv",
        "html" to "text/html",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "mp4" to "video/mp4",
        "zip" to "application/zip",
        "apk" to "application/vnd.android.package-archive",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    private fun guessMime(name: String): String = mimes[name.substringAfterLast('.', "").lowercase()] ?: "*/*"

    /** Readable metadata for a file reference — the honest "what is this" card. */
    data class FileMeta(
        val path: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
        /** First lines of a text file, or null for binary types (no fake preview). */
        val preview: String?,
        val htmlContent: String? = null,
    )

    /**
     * Metadata for a file reference in a message: null when the path cannot be resolved into the
     * app-readable roots, is not a file, or is unreadable — the card is only ever shown with real data.
     */
    fun fileMeta(context: Context, raw: String): FileMeta? = fileMeta(raw, allowedRoots(context))

    /** Roots-based core of [fileMeta], JVM-testable. */
    fun fileMeta(raw: String, roots: List<File>): FileMeta? {
        val resolved = resolve(raw, roots) ?: return null
        if (!resolved.isFile || !resolved.canRead()) return null
        val mime = guessMime(resolved.name)
        val preview = if (mime.startsWith("text/") || mime == "application/json") {
            runCatching {
                resolved.useLines(Charsets.UTF_8) { lines ->
                    buildString {
                        for (line in lines.take(12)) {
                            append(line).append('\n')
                            if (length > 600) break
                        }
                    }.trim()
                }
            }.getOrNull()?.ifEmpty { null }?.take(600)
        } else null
        val htmlContent = if (mime == "text/html") {
            runCatching { resolved.readText(Charsets.UTF_8).take(2 * 1024 * 1024) }.getOrNull()
        } else {
            null
        }
        return FileMeta(resolved.path, resolved.name, mime, resolved.length(), preview, htmlContent)
    }

    /** Human-readable size; the unit symbols are language-neutral. */
    fun humanSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    /**
     * The share affordance of the file metadata card: the same FileProvider read-only URI,
     * handed to the user's chooser. Honest failure, exactly like [openPathWithChooser].
     */
    fun sharePath(context: Context, raw: String): OpenResult {
        val resolved = resolve(raw, allowedRoots(context)) ?: return OpenResult.DENIED
        if (!resolved.isFile) return OpenResult.NOT_FOUND
        if (!resolved.canRead()) return OpenResult.DENIED
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".attachments", resolved)
            val intent = Intent(Intent.ACTION_SEND)
                .setType(guessMime(resolved.name))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, tr("Share file", "مشاركة الملف")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            OpenResult.OPENED
        } catch (e: ActivityNotFoundException) {
            OpenResult.NO_VIEWER
        } catch (e: SecurityException) {
            OpenResult.DENIED
        } catch (e: Exception) {
            OpenResult.DENIED
        }
    }
}
