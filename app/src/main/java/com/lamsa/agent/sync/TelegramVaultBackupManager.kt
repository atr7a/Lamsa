package com.lamsa.agent.sync

import android.content.Context
import com.lamsa.agent.security.PortableBackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/**
 * A portable Lamsa snapshot plus its binary attachment objects.
 *
 * The snapshot JSON keeps the chat rows and Attachment metadata. Media bytes are separate streaming
 * AES-GCM objects in Telegram so the app never base64-expands up to 256 MB of attachments in memory.
 * The metadata document is uploaded last; it is the commit marker for this backup generation.
 */
class TelegramVaultBackupManager(
    context: Context,
    private val service: TelegramStorageService,
    private val center: DriveSyncCenter,
) {
    private val appContext = context.applicationContext

    suspend fun createBackup(passphrase: String): TelegramStorageReceipt {
        // Bundle and files are captured from one message snapshot to prevent race conditions.
        val plan = center.buildSnapshotWithAttachments()
        val bundle = plan.bundle
        val attachments = plan.attachmentFiles
        require(attachments.size <= MAX_ATTACHMENTS_PER_BACKUP) {
            "This snapshot references ${attachments.size} attachment files; the current Telegram restore format supports at most $MAX_ATTACHMENTS_PER_BACKUP."
        }
        val backupId = bundle.backupId
        require(backupId.isNotBlank()) { "Snapshot generation ID is missing." }
        val remoteNames = attachments.map { attachmentRemoteName(backupId, it.name) }
        require(remoteNames.distinct().size == remoteNames.size) {
            "Two local attachments resolve to the same Telegram filename. The backup was not uploaded."
        }
        val cache = File(appContext.cacheDir, "lamsa-telegram-backup").apply { mkdirs() }

        // This generation has unique remote names. Previous successful generations are never overwritten.
        for ((index, source) in attachments.withIndex()) {
            val remoteName = remoteNames[index]
            val encrypted = File(cache, "${UUID.randomUUID()}.enc")
            val named = File(cache, remoteName)
            try {
                withContext(Dispatchers.IO) {
                    PortableBackupCrypto.encryptFile(source, encrypted, passphrase)
                    encrypted.copyTo(named, overwrite = true)
                }
                service.uploadFile(
                    source = named,
                    remoteName = remoteName,
                    mimeType = ENCRYPTED_MIME,
                    caption = "$APP_ATTACHMENT_CAPTION · generation $backupId",
                )
            } finally {
                encrypted.delete()
                named.delete()
            }
        }

        // The manifest is uploaded last and names this generation's attachment objects.
        val encryptedSnapshot = center.buildEncryptedSnapshot(bundle, passphrase)
        return service.saveEncryptedAppBackup(encryptedSnapshot, backupId)
    }

    suspend fun restoreBackup(payload: ByteArray, passphrase: String): RestoreOutcome {
        val manifest = center.attachmentManifestFromEncryptedSnapshot(payload, passphrase)
        val names = manifest.names
        if (names.size > MAX_ATTACHMENTS_PER_BACKUP) {
            return RestoreOutcome(false, "Telegram snapshot references ${names.size} attachments; the safe restore limit is $MAX_ATTACHMENTS_PER_BACKUP per generation.", 0)
        }
        if (names.isNotEmpty() && manifest.backupId.isBlank()) {
            return RestoreOutcome(false, "This older Telegram backup has attachment references but no generation ID; binary attachments cannot be safely matched.", 0)
        }
        val remotePrefix = attachmentRemotePrefix(manifest.backupId)
        val remote = if (names.isEmpty()) emptyMap() else service.listFiles(remotePrefix, 100)
            .filter { it.fileName.startsWith(remotePrefix) && it.fileName.endsWith(ENCRYPTED_EXTENSION) }
            .associateBy { it.fileName }

        val missing = names.filter { attachmentRemoteName(manifest.backupId, it) !in remote }
        if (missing.isNotEmpty()) {
            return RestoreOutcome(
                false,
                "Telegram backup is incomplete: ${missing.size} attachment file(s) are missing (${missing.take(5).joinToString()}). No conversations were restored.",
                0,
            )
        }

        val attachmentRoot = File(appContext.filesDir, com.lamsa.agent.chat.AttachmentFiles.DIR).canonicalFile
        if (!attachmentRoot.isDirectory && !attachmentRoot.mkdirs()) {
            return RestoreOutcome(false, "Cannot create the local attachments directory.", 0)
        }
        val stage = File(appContext.cacheDir, "lamsa-telegram-restore-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            for (name in names) {
                val entry = remote.getValue(attachmentRemoteName(manifest.backupId, name))
                val encryptedFile = File(stage, "${UUID.randomUUID()}.enc")
                val plainFile = File(stage, "${UUID.randomUUID()}.restore")
                try {
                    service.downloadTo(entry, encryptedFile)
                    val decryptedName = withContext(Dispatchers.IO) {
                        PortableBackupCrypto.decryptFile(encryptedFile, plainFile, passphrase)
                    }
                    if (decryptedName != name) {
                        return RestoreOutcome(false, "Attachment filename mismatch while restoring '$name'. No conversations were restored.", 0)
                    }
                    val destination = File(attachmentRoot, name).canonicalFile
                    require(destination.parentFile == attachmentRoot && destination.name == name) {
                        "Unsafe attachment restore path."
                    }
                    if (destination.isFile && sha256(destination) == sha256(plainFile)) {
                        continue
                    }
                    withContext(Dispatchers.IO) {
                        // Stage beside the destination then atomically replace it. Never delete
                        // the current attachment before a replacement is fully written.
                        val staged = File(attachmentRoot, ".$name.${UUID.randomUUID()}.restore")
                        try {
                            plainFile.copyTo(staged, overwrite = true)
                            try {
                                Files.move(
                                    staged.toPath(),
                                    destination.toPath(),
                                    StandardCopyOption.ATOMIC_MOVE,
                                    StandardCopyOption.REPLACE_EXISTING,
                                )
                            } catch (_: AtomicMoveNotSupportedException) {
                                Files.move(
                                    staged.toPath(),
                                    destination.toPath(),
                                    StandardCopyOption.REPLACE_EXISTING,
                                )
                            }
                        } finally {
                            staged.delete()
                        }
                    }
                } finally {
                    encryptedFile.delete()
                    plainFile.delete()
                }
            }
            return center.restoreEncryptedSnapshot(payload, passphrase, "Telegram Vault")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return RestoreOutcome(false, "Telegram attachment restore stopped: ${e.message ?: e.javaClass.simpleName}. Conversations were not imported; attachment files completed before the error may already have been restored.", 0)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun attachmentRemotePrefix(backupId: String): String =
        APP_ATTACHMENT_PREFIX + backupId + "_"

    private fun attachmentRemoteName(backupId: String, originalName: String): String =
        attachmentRemotePrefix(backupId) + safeName(originalName) + ENCRYPTED_EXTENSION

    private fun safeName(value: String): String = value
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[\\u0000-\\u001F]"), "_")
        .take(170)
        .ifBlank { "attachment" }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val APP_ATTACHMENT_PREFIX = "lamsa_app_attachment_"
        private const val ENCRYPTED_EXTENSION = ".lamsaenc"
        private const val ENCRYPTED_MIME = "application/vnd.lamsa.encrypted"
        private const val APP_ATTACHMENT_CAPTION = "LAMSA_APP_ATTACHMENT_V1 · encrypted media"
        private const val MAX_ATTACHMENTS_PER_BACKUP = 100
    }
}
