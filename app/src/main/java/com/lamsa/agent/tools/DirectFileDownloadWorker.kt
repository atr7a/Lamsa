package com.lamsa.agent.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lamsa.agent.R
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.policy.CapabilityAccessGate
import java.io.File

/** Persistent, foreground transfer for direct user-requested files. */
class DirectFileDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL)?.takeIf(String::isNotBlank)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Missing download URL."))
        val outDir = inputData.getString(KEY_OUTPUT_DIR)?.let(::File)
            ?: File(applicationContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: applicationContext.filesDir, "Lamsa")
        val preferredName = inputData.getString(KEY_FILENAME)
        outDir.mkdirs()
        outDir.listFiles()
            .orEmpty()
            // Only stale leftovers: another download may be writing its own part file right now.
            .filter { it.name.startsWith(".lamsa-") && it.name.endsWith(".part") }
            .filter { System.currentTimeMillis() - it.lastModified() > STALE_PART_MS }
            .forEach(File::delete)

        setForeground(foregroundInfo(tr("Downloading file", "جارٍ تنزيل الملف")))
        val outcome = MediaDownloadTool(
            outputDirProvider = { outDir },
            gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
        ).downloadDirectUrl(url, preferredName) { received, total ->
            setProgressAsync(workDataOf(KEY_RECEIVED to received, KEY_TOTAL to total))
        }
        if (!outcome.ok || outcome.file == null) {
            val retryable = outcome.message.startsWith("Download error:")
            return if (retryable && runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                notifyFinished(
                    tr("Download failed", "فشل التنزيل"),
                    outcome.message,
                    null,
                    outcome.mimeType,
                )
                Result.failure(workDataOf(KEY_ERROR to outcome.message))
            }
        }

        return try {
            val published = publishToDownloads(outcome.file, outcome.mimeType)
            outcome.file.delete()
            notifyFinished(
                tr("Download complete", "اكتمل التنزيل"),
                published.displayName,
                published.uri,
                outcome.mimeType,
            )
            Result.success(
                workDataOf(
                    KEY_URI to published.uri.toString(),
                    KEY_FILENAME to published.displayName,
                ),
            )
        } catch (e: Exception) {
            notifyFinished(
                tr("Download could not be published", "تعذر إظهار الملف في التنزيلات"),
                "${outcome.file.absolutePath}: ${e.message ?: e.javaClass.simpleName}",
                null,
                outcome.mimeType,
            )
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Could not publish downloaded file.")))
        }
    }

    private fun publishToDownloads(file: File, mimeType: String?): PublishedFile {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType ?: "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lamsa")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = applicationContext.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android Downloads provider did not accept the file.")
        try {
            val output = resolver.openOutputStream(uri, "w")
                ?: throw IllegalStateException("Android Downloads provider returned no output stream.")
            file.inputStream().use { input -> output.use { input.copyTo(it) } }
            val publishedRows = resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                null,
                null,
            )
            if (publishedRows != 1) throw IllegalStateException("The Downloads entry could not be finalized.")
            return PublishedFile(uri, file.name)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun foregroundInfo(text: String): ForegroundInfo {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lamsa)
            .setContentTitle(tr("Lamsa download", "تنزيل من لمسة"))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return ForegroundInfo(notificationId(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private fun notifyFinished(title: String, text: String, uri: Uri?, mimeType: String?) {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lamsa)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .apply {
                if (uri != null) {
                    val view = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mimeType ?: "application/octet-stream")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val intent = PendingIntent.getActivity(
                        applicationContext,
                        notificationId(),
                        view,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    setContentIntent(intent)
                }
            }
            .build()
        (applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(notificationId(), notification)
    }

    private fun notificationId(): Int = NOTIFICATION_ID_BASE + id.hashCode().ushr(1)

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, tr("Downloads", "التنزيلات"), NotificationManager.IMPORTANCE_LOW),
        )
    }

    private data class PublishedFile(val uri: Uri, val displayName: String)

    companion object {
        const val TAG = "lamsa_download"
        const val TAG_NAME_PREFIX = "lamsa_download_name:"
        const val KEY_RECEIVED = "received"
        const val KEY_TOTAL = "total"
        private const val STALE_PART_MS = 6L * 60L * 60L * 1000L
        const val KEY_URL = "url"
        const val KEY_FILENAME = "filename"
        const val KEY_OUTPUT_DIR = "output_dir"
        const val KEY_URI = "published_uri"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "lamsa_direct_downloads"
        private const val NOTIFICATION_ID_BASE = 7321
        private const val MAX_RETRIES = 4
    }
}
