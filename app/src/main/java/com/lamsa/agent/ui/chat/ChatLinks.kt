package com.lamsa.agent.ui.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.lamsa.agent.i18n.tr
import java.io.File
import java.io.IOException

/**
 * The chat workspace's link handling, centralized and honest:
 *
 * - [openUrl]: http(s) only, the user's default browser via ACTION_VIEW — never a WebView, never
 *   `javascript:` / `file:` / any other scheme, never a hard-coded browser.
 * - [openPath]: a local file reference from a message. The path is resolved against the roots this
 *   app can actually read (its own private and app-external storage); a missing file says "not
 *   found", an unreadable one says why (no `/Android/data/` claims and no placebo openings).
 *   Opening itself goes through the app's FileProvider so the chosen viewer gets read access only.
 */
object ChatLinks {
    /** Marker scheme used only inside AnnotatedString links; a click never reaches the OS with it. */
    const val TAG_SCHEME = "lamsa-file"

    fun tagFor(path: String): String = "$TAG_SCHEME://$path"

    fun openUrl(context: Context, url: String): Boolean {
        val safe = url.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
        if (safe == null) {
            Toast.makeText(context, tr("This link type can't be opened", "لا يمكن فتح هذا النوع من الروابط"), Toast.LENGTH_SHORT).show()
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, tr("No app can open this", "لا يوجد تطبيق يفتح هذا"), Toast.LENGTH_SHORT).show()
            false
        } catch (e: SecurityException) {
            Toast.makeText(context, tr("No app can open this", "لا يوجد تطبيق يفتح هذا"), Toast.LENGTH_SHORT).show()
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
        context.getExternalFilesDir(null)?.let { add(it) }
    }

    /**
     * Resolves [raw] to a readable file under [roots], or null. Traversal (`..`, symlinks escaping a
     * root) never resolves: the canonical path must stay inside a root. Public-storage paths do not
     * resolve — the honest DENIED answer covers them, because on Android 11+ the File API cannot
     * read another app's or the user's shared files anyway.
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

    /** The real open: resolve, check, hand a FileProvider URI to the user's chosen viewer. */
    fun openPath(context: Context, raw: String): OpenResult {
        // Outside the app-readable roots (or traversal): whether or not the file exists, Android
        // does not let Lamsa read it — the honest answer is the same in both cases.
        val resolved = resolve(raw, allowedRoots(context)) ?: return OpenResult.DENIED
        if (!resolved.isFile) return OpenResult.NOT_FOUND
        if (!resolved.canRead()) return OpenResult.DENIED
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".attachments", resolved)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, guessMime(resolved.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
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
        "json" to "application/json",
        "csv" to "text/csv",
        "html" to "text/html",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "mp4" to "video/mp4",
        "zip" to "application/zip",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )

    private fun guessMime(name: String): String = mimes[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    /** Readable metadata for a file reference — the honest "what is this" card. */
    data class FileMeta(
        val path: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
        /** First lines of a text file, or null for binary types (no fake preview). */
        val preview: String?,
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
        val preview = if (mime.startsWith("text/")) {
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
        return FileMeta(resolved.path, resolved.name, mime, resolved.length(), preview)
    }

    /** Human-readable size; the unit symbols are language-neutral. */
    fun humanSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    /**
     * The share affordance of the file metadata card: the same FileProvider read-only URI,
     * handed to the user's chooser. Honest failure, exactly like [openPath].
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
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
