package com.lamsa.agent.sync

import android.content.Context
import android.os.Environment
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.security.PortableBackupCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.URLConnection
import java.util.UUID

/**
 * Conversation-facing file and app-backup tools. The model can discover, upload, retrieve and restore
 * content from the selected private Telegram channel, but cannot enable permissions or change the
 * user's network/sync policy. Every cloud write and local restore passes through the user gate.
 */
class TelegramVaultToolModule(
    private val service: TelegramStorageService,
    private val backupCenter: DriveSyncCenter,
    private val appContext: Context,
    private val capabilityGate: CapabilityAccessGate,
    private val confirm: UserGate,
) : ToolModule {

    private val context = appContext.applicationContext
    private val metadataJson = Json { ignoreUnknownKeys = true }

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "telegram_vault_status",
            description = "Check whether the user's Telegram cloud vault is signed in and which private channel is selected.",
            parameters = ToolSchema.obj(),
        ),
        ToolSpec(
            name = "telegram_list_files",
            description = "Search and list files in the selected private Telegram Vault channel. Returns message IDs which can be used to download a file.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "query" to ToolSchema.str("Optional filename or keyword filter."),
                    "limit" to ToolSchema.number("Maximum number of matching documents, from 1 to 100."),
                ),
            ),
        ),
        ToolSpec(
            name = "telegram_delete_file",
            description = "Delete one user-uploaded document from Telegram Vault by message_id. This is destructive and always requires user confirmation. Internal Lamsa backup media is protected from individual deletion.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "message_id" to ToolSchema.number("Message ID from telegram_list_files."),
                ),
                required = listOf("message_id"),
            ),
        ),
        ToolSpec(
            name = "telegram_store_file",
            description = "Upload a local file to the selected private Telegram Vault channel. Provide its exact absolute local path. File content is encrypted by default before leaving the phone.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "path" to ToolSchema.str("Exact absolute local path to the file to upload."),
                    "caption" to ToolSchema.str("Optional note to attach to the Telegram document."),
                ),
                required = listOf("path"),
            ),
        ),
        ToolSpec(
            name = "telegram_download_file",
            description = "Download a document from Telegram Vault to a local folder. Identify it by message_id or by filename/name from the vault listing. Encrypted Lamsa files are authenticated and decrypted before being saved.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "message_id" to ToolSchema.number("Telegram message ID from the vault listing, when known."),
                    "name" to ToolSchema.str("Exact or distinctive filename to find in the selected vault."),
                    "path" to ToolSchema.str("Optional exact local destination path. Omit to save under Lamsa Downloads."),
                    "overwrite" to buildJsonObject {
                        put("type", "boolean")
                        put("description", "Set true only when the user explicitly requests replacing an existing file.")
                    },
                ),
            ),
        ),
        ToolSpec(
            name = "telegram_backup_app",
            description = "Create an encrypted portable Lamsa snapshot (conversations, installed skills and supported provider-key vault data) and store it in the selected Telegram Vault channel.",
            parameters = ToolSchema.obj(),
        ),
        ToolSpec(
            name = "telegram_restore_app",
            description = "Restore the latest encrypted Lamsa app snapshot from Telegram Vault. Decrypts and validates the bundle before importing conversations, skills and supported provider keys.",
            parameters = ToolSchema.obj(),
        ),
        ToolSpec(
            name = "telegram_sync_now",
            description = "Run the same encrypted app backup used by the scheduled Telegram Vault sync, immediately.",
            parameters = ToolSchema.obj(),
        ),
    )

    override val offered: Set<String>
        get() = if (capabilityGate.isEnabled(ExtendedCapability.TELEGRAM_STORAGE)) {
            specs.mapTo(linkedSetOf()) { it.name }
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val allowed = capabilityGate.check(ExtendedCapability.TELEGRAM_STORAGE)
        if (allowed is CapabilityGateResult.Denied) return result(allowed.reason)
        return try {
            val output = when (name) {
                "telegram_vault_status" -> status()
                "telegram_list_files" -> listFiles(args)
                "telegram_store_file" -> storeFile(args)
                "telegram_download_file" -> downloadFile(args)
                "telegram_delete_file" -> deleteFile(args)
                "telegram_backup_app", "telegram_sync_now" -> backupApp()
                "telegram_restore_app" -> restoreApp()
                else -> "ERROR: Unknown Telegram Vault tool '$name'."
            }
            result(output)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result("ERROR: Telegram Vault: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun status(): String {
        service.awaitAuthorized()
        val account = service.currentAccount()
        val channel = service.selectedStorageChannel()
        val auto = AppGraphSettings.telegramSyncSummary(context)
        return buildString {
            append("OK: Telegram connected as ${account.displayName} (+${account.phoneNumber}).")
            append(" Account type: ${if (account.premium) "Premium" else "standard"}.")
            append(
                if (channel == null) " No storage channel selected."
                else " Private vault channel: '${channel.title}' (chat_id=${channel.chatId}).",
            )
            append(" $auto")
        }
    }

    private suspend fun listFiles(args: JsonObject): String {
        service.awaitAuthorized()
        val query = args["query"]?.jsonPrimitive?.contentOrNull
        val limit = args["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.coerceIn(1, 100) ?: 50
        val files = service.listFiles(query = query, limit = 100)
            .filterNot { it.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) }
            .map { entry -> entry to displayName(entry) }
            .filter { (_, label) -> query.isNullOrBlank() || label.contains(query, ignoreCase = true) }
            .take(limit)
        if (files.isEmpty()) return "OK: No matching files were found in the selected Telegram Vault channel."
        return buildString {
            append("OK: Telegram Vault files (${files.size}):")
            files.forEach { (entry, label) ->
                append("\n- ${label} | message_id=${entry.messageId} | ${entry.sizeBytes} bytes | ${entry.dateSeconds}")
            }
        }
    }

    private suspend fun storeFile(args: JsonObject): String {
        service.awaitAuthorized()
        val rawPath = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (rawPath.isBlank()) return "ERROR: path is required."
        val source = resolveAllowedFile(rawPath)
        if (!source.isFile || !source.canRead()) return "ERROR: The source path is not a readable file."
        val channel = service.selectedStorageChannel()
            ?: return "ERROR: Select or create a private Telegram Vault channel in Settings first."
        val ask = "Upload '${source.name}' (${source.length()} bytes) from ${source.absolutePath} to the private Telegram channel '${channel.title}'."
        if (!confirm.confirm(RiskCategory.CHANGE, ask)) return "CANCELLED: Telegram file upload was not approved."

        val encrypt = AppGraphSettings.fileEncryptionEnabled(context)
        val passphrase = AppGraphSettings.passphrase(context)
        if (encrypt && passphrase.isNullOrBlank()) {
            return "BLOCKED: File encryption is enabled, but no Telegram Vault recovery passphrase is configured in Settings."
        }
        val captionText = args["caption"]?.jsonPrimitive?.contentOrNull.orEmpty().take(160)
        val safeRemoteName = safeFileName(source.name)
        val remoteName = if (encrypt) "lamsa_${safeRemoteName}.lamsaenc" else safeRemoteName
        val temp = File(context.cacheDir, "lamsa-telegram-${UUID.randomUUID()}.enc")
        return try {
            val uploadSource = if (encrypt) {
                withContext(Dispatchers.IO) {
                    PortableBackupCrypto.encryptFile(source, temp, passphrase!!)
                }
                temp
            } else {
                source
            }
            val mime = if (encrypt) "application/vnd.lamsa.encrypted" else
                URLConnection.guessContentTypeFromName(source.name) ?: "application/octet-stream"
            val remoteCaption = if (captionText.isBlank()) {
                if (encrypt) "LAMSA_FILE_ENCRYPTED_V1 · encrypted content" else ""
            } else {
                captionText + if (encrypt) " · LAMSA_FILE_ENCRYPTED_V1" else ""
            }
            val uploadPath = if (uploadSource.name == remoteName) uploadSource else {
                val named = File(context.cacheDir, remoteName)
                withContext(Dispatchers.IO) { uploadSource.copyTo(named, overwrite = true) }
                named
            }
            try {
                val receipt = service.uploadFile(uploadPath, remoteName, mime, remoteCaption)
                "OK: Stored '${source.name}' in Telegram Vault. Message ID ${receipt.messageId}; ${receipt.sizeBytes} bytes uploaded; ${if (encrypt) "AES-256-GCM encrypted" else "uploaded without file-content encryption"}. The file name and caption remain visible in Telegram."
            } finally {
                if (uploadPath != source) uploadPath.delete()
            }
        } finally {
            temp.delete()
        }
    }

    private suspend fun downloadFile(args: JsonObject): String {
        service.awaitAuthorized()
        val messageId = args["message_id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        val requestedName = args["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        if (messageId == null && requestedName == null) {
            return "ERROR: Provide message_id or name. Call telegram_list_files to search the cloud vault."
        }
        val entry = if (messageId != null) {
            service.fileByMessageId(messageId)
        } else {
            service.listFiles(query = requestedName, limit = 100)
                .filterNot { it.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) }
                .firstOrNull { displayName(it).equals(requestedName, ignoreCase = true) }
                ?: service.listFiles(query = requestedName, limit = 100)
                    .filterNot { it.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) }
                    .firstOrNull { displayName(it).contains(requestedName!!, ignoreCase = true) }
        } ?: return "ERROR: No matching document was found in the selected Telegram Vault channel."
        if (entry.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX)) {
            return "BLOCKED: This file is an internal Lamsa backup component. Restore the full app snapshot instead."
        }

        val passphrase = AppGraphSettings.passphrase(context)
        val legacyMetadata = decodeMetadata(entry, passphrase)
        val fileName = legacyMetadata?.get("name")?.jsonPrimitive?.contentOrNull ?: originalRemoteName(entry.fileName)
        val explicitPath = args["path"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val defaultFolder = downloadDirectory()
        val destination = if (explicitPath != null) resolveAllowedDestination(explicitPath) else {
            File(defaultFolder, safeFileName(fileName)).canonicalFile
        }
        val overwrite = args["overwrite"]?.jsonPrimitive?.booleanOrNull == true
        if (destination.exists() && !overwrite) {
            return "BLOCKED: ${destination.absolutePath} already exists. Choose another path or explicitly request overwrite."
        }
        val approval = "Download '${fileName}' from Telegram Vault to ${destination.absolutePath}${if (destination.exists()) ", replacing the existing file" else ""}."
        if (!confirm.confirm(if (destination.exists()) RiskCategory.DELETE else RiskCategory.CHANGE, approval)) {
            return "CANCELLED: Telegram file download was not approved."
        }

        val tempRemote = File(context.cacheDir, "lamsa-telegram-download-${UUID.randomUUID()}.tmp")
        val tempPlain = File(context.cacheDir, "lamsa-telegram-plain-${UUID.randomUUID()}.tmp")
        return try {
            service.downloadTo(entry, tempRemote)
            val encrypted = entry.fileName.endsWith(ENCRYPTED_EXTENSION) || entry.caption.startsWith(FILE_MARKER)
            if (encrypted) {
                if (passphrase.isNullOrBlank()) return "BLOCKED: A recovery passphrase is required to decrypt this file."
                val decryptedName = withContext(Dispatchers.IO) {
                    PortableBackupCrypto.decryptFile(tempRemote, tempPlain, passphrase)
                }
                if (!decryptedName.equals(fileName, ignoreCase = false)) {
                    return "ERROR: The decrypted filename does not match the Telegram file record."
                }
                copyIntoDestination(tempPlain, destination, overwrite)
            } else {
                copyIntoDestination(tempRemote, destination, overwrite)
            }
            "OK: Downloaded '${fileName}' from Telegram Vault to ${destination.absolutePath} (${destination.length()} bytes)."
        } finally {
            tempRemote.delete()
            tempPlain.delete()
        }
    }

    private suspend fun deleteFile(args: JsonObject): String {
        service.awaitAuthorized()
        val messageId = args["message_id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            ?: return "ERROR: message_id is required; search with telegram_list_files first."
        val entry = service.fileByMessageId(messageId)
            ?: return "ERROR: No document with message_id=$messageId was found in the selected Telegram Vault channel."
        if (entry.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) ||
            entry.fileName.startsWith(TelegramStorageService.APP_BACKUP_FILE_PREFIX) ||
            entry.fileName == TelegramStorageService.LEGACY_APP_BACKUP_FILE_NAME
        ) {
            return "BLOCKED: Lamsa-managed backup objects cannot be deleted one by one. Use the backup retention manager instead."
        }
        if (!confirm.confirm(
                RiskCategory.DELETE,
                "Delete '${displayName(entry)}' (Telegram message ${entry.messageId}) from the selected private vault channel. This cannot be undone.",
            )
        ) return "CANCELLED: Cloud file deletion was not approved."
        service.deleteFile(entry)
        return "OK: Deleted '${displayName(entry)}' from Telegram Vault."
    }

    private suspend fun backupApp(): String {
        service.awaitAuthorized()
        val passphrase = AppGraphSettings.passphrase(context)
            ?: return "BLOCKED: Set a Telegram Vault recovery passphrase in Settings before backing up or restoring Lamsa."
        val channel = service.selectedStorageChannel()
            ?: return "BLOCKED: Select or create a private Telegram Vault channel first."
        if (!confirm.confirm(RiskCategory.CHANGE, "Upload an encrypted Lamsa snapshot and its referenced attachments to '${channel.title}' in Telegram.")) {
            return "CANCELLED: Lamsa backup upload was not approved."
        }
        val receipt = TelegramVaultBackupManager(context, service, backupCenter).createBackup(passphrase)
        return "OK: Encrypted Lamsa snapshot and referenced attachments saved to Telegram Vault. Snapshot message ID ${receipt.messageId}; ${receipt.sizeBytes} bytes."
    }

    private suspend fun restoreApp(): String {
        service.awaitAuthorized()
        val passphrase = AppGraphSettings.passphrase(context)
            ?: return "BLOCKED: Set the same Telegram Vault recovery passphrase on this device before restore."
        val file = service.latestEncryptedAppBackup()
            ?: return "ERROR: No Lamsa app snapshot was found in the selected Telegram Vault channel."
        if (!confirm.confirm(
                RiskCategory.SECURITY,
                "Restore Lamsa app data and referenced attachments from Telegram snapshot message ${file.messageId}.",
            )
        ) return "CANCELLED: Lamsa restore was not approved."
        val temp = File(context.cacheDir, "lamsa-restore-${UUID.randomUUID()}.enc")
        return try {
            service.downloadTo(file, temp)
            val restored = TelegramVaultBackupManager(context, service, backupCenter)
                .restoreBackup(temp.readBytes(), passphrase)
            if (restored.ok) "OK: ${restored.message}" else "PARTIAL/FAILED: ${restored.message}"
        } finally {
            temp.delete()
        }
    }

    private fun displayName(entry: TelegramStorageFile): String = when {
        entry.fileName.startsWith(TelegramStorageService.APP_BACKUP_FILE_PREFIX) ||
            entry.fileName == TelegramStorageService.LEGACY_APP_BACKUP_FILE_NAME ->
            "Lamsa app backup"
        entry.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) ->
            "Lamsa internal backup media"
        else -> originalRemoteName(entry.fileName)
    }

    private fun originalRemoteName(remoteName: String): String {
        if (remoteName.startsWith(ENCRYPTED_PREFIX) && remoteName.endsWith(ENCRYPTED_EXTENSION)) {
            return remoteName.removePrefix(ENCRYPTED_PREFIX).removeSuffix(ENCRYPTED_EXTENSION)
        }
        return remoteName
    }

    private fun decodeMetadata(entry: TelegramStorageFile, passphrase: String?): JsonObject? {
        if (!entry.caption.startsWith(FILE_MARKER) || passphrase.isNullOrBlank()) return null
        val raw = entry.caption.removePrefix(FILE_MARKER)
        return runCatching {
            metadataJson.parseToJsonElement(PortableBackupCrypto.decryptText(raw, passphrase)).jsonObject
        }.getOrNull()
    }

    private fun resolveAllowedFile(path: String): File {
        val file = File(path).canonicalFile
        require(isWithinAllowedRoot(file, allowMissingLeaf = false)) {
            "This path is outside Lamsa's approved storage roots or required file access is not granted."
        }
        return file
    }

    private fun resolveAllowedDestination(path: String): File {
        require(File(path).isAbsolute) { "Destination path must be absolute." }
        val file = File(path).absoluteFile
        val parent = file.parentFile ?: throw IllegalArgumentException("Destination path has no parent folder.")
        val canonicalParent = parent.canonicalFile
        require(isWithinAllowedRoot(canonicalParent, allowMissingLeaf = true)) {
            "This destination is outside Lamsa's approved storage roots."
        }
        if (file.exists()) {
            require(isWithinAllowedRoot(file.canonicalFile, allowMissingLeaf = false)) {
                "Destination resolves outside an approved storage root."
            }
        }
        return File(canonicalParent, file.name)
    }

    private fun isWithinAllowedRoot(file: File, allowMissingLeaf: Boolean): Boolean {
        val roots = buildList {
            add(context.filesDir.canonicalFile)
            context.getExternalFilesDir(null)?.let { add(it.canonicalFile) }
            if (Environment.isExternalStorageManager()) {
                add(Environment.getExternalStorageDirectory().canonicalFile)
            }
        }
        val path = file.canonicalPath
        return roots.any { root ->
            val base = root.canonicalPath
            path == base || path.startsWith(base + File.separator) ||
                (allowMissingLeaf && file.parentFile?.canonicalPath == base)
        }
    }

    private fun downloadDirectory(): File {
        val publicDownloads = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lamsa")
        val privateDownloads = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "Lamsa")
        return if (Environment.isExternalStorageManager()) publicDownloads else privateDownloads
    }

    private fun copyIntoDestination(source: File, destination: File, overwrite: Boolean) {
        val parent = destination.parentFile ?: throw IllegalArgumentException("Destination has no parent.")
        if (!parent.exists() && !parent.mkdirs()) throw IllegalStateException("Could not create destination folder.")
        if (destination.exists() && !overwrite) throw IllegalStateException("Destination already exists.")
        source.copyTo(destination, overwrite = overwrite)
    }

    private fun safeFileName(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "_")
            .take(180)
            .ifBlank { "telegram-file" }

    private fun result(output: String) = ToolResult(output, null, null, null)

    private object AppGraphSettings {
        suspend fun passphrase(context: Context): String? =
            com.lamsa.agent.app.AppGraph.settings.telegramVaultPassphrase()

        suspend fun fileEncryptionEnabled(context: Context): Boolean =
            com.lamsa.agent.app.AppGraph.settings.telegramFileEncryptionEnabled.first()

        suspend fun telegramSyncSummary(context: Context): String {
            val settings = com.lamsa.agent.app.AppGraph.settings
            val enabled = settings.telegramAutoSyncEnabled.first()
            val wifi = settings.telegramSyncWifiOnly.first()
            return "Automatic sync: ${if (enabled) "on" else "off"}; network: ${if (wifi) "Wi-Fi only" else "any internet connection"}."
        }
    }

    companion object {
        private const val FILE_MARKER = "LAMSA_FILE_V1:"
        private const val ENCRYPTED_PREFIX = "lamsa_"
        private const val ENCRYPTED_EXTENSION = ".lamsaenc"
    }
}
