package com.lamsa.agent.sync

import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.chat.AttachmentsColumn
import com.lamsa.agent.chat.AttachmentFiles
import com.lamsa.agent.chat.AttachmentFiles
import com.lamsa.agent.connectors.AppDataBackupFile
import com.lamsa.agent.connectors.DriveAppDataBackup
import com.lamsa.agent.connectors.GoogleDriveBackupAndMcp
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.security.PortableApiKeyVault
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * The single wiring point between Lamsa and the already-real Google Drive stack. One Google session
 * (`AppGraph.connectors.google`), two clearly separated uses: the small encrypted app backup
 * ([buildSnapshot] / [restoreLatest]) and browsing the user's ordinary Drive files ([drive]).
 * Nothing here invents a success: every outcome comes from the real Drive call or the real crypto.
 */
data class LamsaBackupSnapshotPlan(
    val bundle: LamsaBackupBundle,
    val attachmentFiles: List<File>,
)

data class BackupAttachmentManifest(
    val backupId: String,
    val names: Set<String>,
)

class DriveSyncCenter(private val appFilesRoot: File, private val gate: CapabilityAccessGate) {

    val drive = GoogleDriveBackupAndMcp(
        accessTokenProvider = { AppGraph.connectors.google.accessToken() },
        gate = gate,
    )

    /** The private hidden appDataFolder space: exactly one encrypted backup file, updated in place. */
    val appData = DriveAppDataBackup(
        http = AppGraph.http,
        accessTokenProvider = { AppGraph.connectors.google.accessToken() },
    )
    val auto = AutoSyncManager(driveClient = drive)

    /**
     * Encrypted backup into the private appDataFolder space, as a manual user action (the same convention
     * as [AutoSyncManager]'s default gate provider): build the real snapshot, seal it with the passphrase
     * over the PIN-sealed key vault, upload as the single backup file (updated in place, never duplicated).
     * The reported outcome is the real Drive call's, word for word.
     */
    suspend fun syncToAppData(passphrase: String): AppSyncOutcome {
        val bundle = buildSnapshot()
        val vault = runCatching { currentApiKeyVault() }.getOrNull()
        val envelope = auto.buildEncryptedPayload(bundle, passphrase, vault)
        val file = appData.uploadBackup(envelope.toByteArray(Charsets.UTF_8))
        return AppSyncOutcome(
            ok = true,
            message = "Backed up ${bundle.skills.size} skill(s) and " +
                "${messageCount(bundle)} message(s) across ${conversationCount(bundle)} conversation(s). " +
                "File ${file.name} (${file.sizeBytes} B, ${file.modifiedTime}).",
            fileId = file.id,
            sizeBytes = file.sizeBytes,
            modifiedTime = file.modifiedTime,
        )
    }

    /**
     * Restore from the private space: download, decrypt with the passphrase, validate format and skill
     * names, and only then apply. Nothing local is touched before the backup passes validation; every
     * failure comes back as the exact reason. Conversations go back into the real chat store through
     * [ChatRepository.importRestored] (atomic, ids and timestamps preserved, existing chats untouched)
     * and the reported numbers are read back from the store, not assumed.
     */
    suspend fun restoreFromAppData(passphrase: String): RestoreOutcome {
        val files = appData.listBackups()
        val file = files.firstOrNull()
            ?: return RestoreOutcome(false, "No Lamsa backup exists in the private Drive space yet.", 0)
        val bytes = appData.downloadBackup(file.id)
        return restoreEncryptedSnapshot(bytes, passphrase, "Google Drive (${file.modifiedTime})")
    }

    /** Shared encrypted snapshot used by Google Drive and Telegram Vault. */
    suspend fun buildEncryptedSnapshot(passphrase: String): ByteArray {
        val bundle = buildSnapshot()
        val vault = currentApiKeyVault()
        val encrypted = auto.buildEncryptedPayload(bundle, passphrase, vault)
        return encrypted.toByteArray(Charsets.UTF_8)
    }

    /** Decrypt and validate before applying any local data. Partial restore is reported as partial. */
    suspend fun restoreEncryptedSnapshot(payload: ByteArray, passphrase: String, sourceLabel: String): RestoreOutcome {
        val decrypted = auto.decryptPayload(String(payload, Charsets.UTF_8), passphrase)
        val bundle = decrypted.bundle ?: return RestoreOutcome(false, "$sourceLabel: ${decrypted.message}", 0)
        validateBundle(bundle)?.let { return RestoreOutcome(false, "$sourceLabel: $it", 0) }
        return applyRestoredBundle(bundle, decrypted.apiKeyVault, sourceLabel)
    }

    private suspend fun applyRestoredBundle(bundle: LamsaBackupBundle, apiKeyVault: PortableApiKeyVault?, sourceLabel: String): RestoreOutcome {
        val settingsApplied = AppGraph.settings.restorePortableSettings(bundle.settings)
        val applied = withContext(Dispatchers.IO) { applySkills(skillRoot(appFilesRoot), bundle.skills) }
        apiKeyVault?.let { applyApiKeyVault(it) }
        val conversations = restoreConversations(bundle.conversationsJson)
        val skillsComplete = applied == bundle.skills.size
        val complete = skillsComplete && conversations.ok
        val parts = buildList {
            add("$settingsApplied preference(s) restored (device permissions and security gates unchanged)")
            add("$applied/${bundle.skills.size} skill files written")
            add(conversations.message)
            if (apiKeyVault != null) add("provider keys restored")
            if (!skillsComplete) add("some skill files could not be written")
        }
        return RestoreOutcome(complete, "$sourceLabel: ${parts.joinToString(" · ")}", applied)
    }
    /**
     * The conversations payload of a backup, imported for real and then verified: the numbers in the
     * returned sentence are counted back from the chat store, so the message can only say "restored"
     * when the rows are actually there.
     */
    private data class ConversationRestoreResult(val ok: Boolean, val message: String)

    private suspend fun restoreConversations(conversationsJson: String): ConversationRestoreResult {
        val decoded = ConversationBackup.decode(conversationsJson)
        val conversations = decoded.conversations
            ?: return ConversationRestoreResult(false, "conversations not restored (${decoded.unsupportedReason})")
        if (conversations.isEmpty()) return ConversationRestoreResult(true, "0 conversations (the backup held none)")
        val report = AppGraph.chats.importRestored(ConversationBackup.toRestored(conversations))
        val summary = ConversationBackup.importSummary(report, decoded.legacy)
        if (report.failed) return ConversationRestoreResult(false, summary)
        val storedIds = AppGraph.chats.conversations().first().map { it.id }.toSet()
        val verifiedConversations = conversations.count { it.id in storedIds }
        var verifiedMessages = 0
        for (conversation in conversations) {
            if (conversation.id in storedIds) {
                verifiedMessages += AppGraph.chats.messages(conversation.id).first().size
            }
        }
        val expectedMessages = conversations.sumOf { it.messages.size }
        val ok = verifiedConversations == conversations.size && verifiedMessages == expectedMessages
        return ConversationRestoreResult(
            ok,
            "$summary — verified: $verifiedConversations/${conversations.size} conversations, $verifiedMessages/$expectedMessages messages",
        )
    }

    /** The backup that really exists in the private space right now, or null (nothing / not reachable). */
    suspend fun backupInfo(): AppDataBackupFile? = runCatching { appData.listBackups().firstOrNull() }.getOrNull()

    /**
     * A snapshot of the small app data set: every installed vault skill's SKILL.md and the conversations
     * with their full messages (ids, roles, texts, steps, timestamps and attachment records) so a restore
     * puts the real chats back. The PIN-sealed API-key vault is sealed over this bundle by
     * [AutoSyncManager.buildEncryptedPayload] at sync time.
     */
    /**
     * Captures conversation rows and the exact binary files they reference in one repository pass.
     * Telegram uses this plan so a chat changed mid-upload cannot make the manifest refer to another
     * file generation. Missing media is fatal instead of silently producing an incomplete backup.
     */
    suspend fun buildSnapshotWithAttachments(): LamsaBackupSnapshotPlan = withContext(Dispatchers.IO) {
        val root = File(appFilesRoot, AttachmentFiles.DIR).canonicalFile
        val attachmentFiles = linkedMapOf<String, File>()
        val conversations = AppGraph.chats.conversations().first().map { conversation ->
            val messages = AppGraph.chats.messages(conversation.id).first()
            messages.forEach { message ->
                for (attachment in message.attachments) {
                    if (attachment.file == null) continue
                    val file = AttachmentFiles.resolve(attachment, root)
                        ?: throw IllegalStateException("A chat attachment has an unsafe stored path.")
                    require(file.parentFile == root && file.isFile && file.canRead()) {
                        "Referenced attachment '${file.name}' is missing or unreadable; the backup was not created."
                    }
                    attachmentFiles.putIfAbsent(file.name, file)
                }
            }
            ConversationBackup.BackupConversation(
                id = conversation.id,
                title = conversation.title,
                updatedAt = conversation.updatedAt,
                thirdPartySeen = AppGraph.chats.thirdPartySeen(conversation.id),
                providerMode = conversation.providerMode,
                modelId = conversation.modelId,
                messages = messages.map { message ->
                    ConversationBackup.BackupMessage(
                        id = message.id,
                        role = message.role.name,
                        text = message.text,
                        steps = message.steps.map { it.text },
                        createdAt = message.createdAt,
                        attachmentsJson = AttachmentsColumn.encode(message.attachments),
                    )
                },
            )
        }
        val bundle = LamsaBackupBundle(
            backupId = UUID.randomUUID().toString(),
            settings = AppGraph.settings.exportPortableSettings(),
            skills = skillsSnapshot(skillRoot(appFilesRoot)),
            conversationsJson = ConversationBackup.encode(conversations),
        )
        LamsaBackupSnapshotPlan(bundle = bundle, attachmentFiles = attachmentFiles.values.toList())
    }

    /**
     * Ordinary snapshot builder for providers that store a single JSON envelope. It still records a
     * portable backup ID, but it does not claim the binary attachment files were separately uploaded.
     */
    suspend fun buildSnapshot(): LamsaBackupBundle {
        val conversations = AppGraph.chats.conversations().first().map { conversation ->
            ConversationBackup.BackupConversation(
                id = conversation.id,
                title = conversation.title,
                updatedAt = conversation.updatedAt,
                thirdPartySeen = AppGraph.chats.thirdPartySeen(conversation.id),
                providerMode = conversation.providerMode,
                modelId = conversation.modelId,
                messages = AppGraph.chats.messages(conversation.id).first().map { message ->
                    ConversationBackup.BackupMessage(
                        id = message.id,
                        role = message.role.name,
                        text = message.text,
                        steps = message.steps.map { it.text },
                        createdAt = message.createdAt,
                        attachmentsJson = AttachmentsColumn.encode(message.attachments),
                    )
                },
            )
        }
        return LamsaBackupBundle(
            backupId = UUID.randomUUID().toString(),
            settings = AppGraph.settings.exportPortableSettings(),
            skills = skillsSnapshot(skillRoot(appFilesRoot)),
            conversationsJson = ConversationBackup.encode(conversations),
        )
    }

    /** Names and generation identity read from the same authenticated encrypted manifest. */
    fun attachmentManifestFromEncryptedSnapshot(payload: ByteArray, passphrase: String): BackupAttachmentManifest {
        val decrypted = auto.decryptPayload(String(payload, Charsets.UTF_8), passphrase)
        val bundle = decrypted.bundle ?: throw IllegalArgumentException(decrypted.message)
        validateBundle(bundle)?.let { throw IllegalArgumentException(it) }
        val decoded = ConversationBackup.decode(bundle.conversationsJson)
        val conversations = decoded.conversations
            ?: throw IllegalArgumentException("Cannot inspect attachments: ${decoded.unsupportedReason}")
        val names = conversations.asSequence()
            .flatMap { it.messages.asSequence() }
            .flatMap { message -> AttachmentsColumn.decode(message.attachmentsJson).asSequence() }
            .mapNotNull { attachment -> attachment.file?.let { File(it).name.takeIf(String::isNotBlank) } }
            .onEach { name ->
                require(name != "." && name != ".." && !name.contains('/') && !name.contains('\\')) {
                    "Backup contains an unsafe attachment filename."
                }
            }
            .toSet()
        return BackupAttachmentManifest(bundle.backupId, names)
    }

    /** Retained for existing callers that only need the set of local attachment names. */
    fun attachmentNamesFromEncryptedSnapshot(payload: ByteArray, passphrase: String): Set<String> =
        attachmentManifestFromEncryptedSnapshot(payload, passphrase).names

    /** Shared JSON encryption operation; the supplied bundle is not reread or rebuilt. */
    suspend fun buildEncryptedSnapshot(bundle: LamsaBackupBundle, passphrase: String): ByteArray {
        val vault = currentApiKeyVault()
        val encrypted = auto.buildEncryptedPayload(bundle, passphrase, vault)
        return encrypted.toByteArray(Charsets.UTF_8)
    }

    suspend fun buildEncryptedSnapshot(passphrase: String): ByteArray =
        buildEncryptedSnapshot(buildSnapshot(), passphrase)

    /** Builds the PIN-sealed vault from the real provider keys, the same way the Seal Vault screen does. */
    suspend fun currentApiKeyVault(): PortableApiKeyVault? {
        val settings = AppGraph.settings
        val keys = mapOf(
            "compatible" to settings.providerKey(AuthMode.COMPATIBLE).first(),
            "api_key" to settings.providerKey(AuthMode.API_KEY).first(),
            "claude" to settings.providerKey(AuthMode.CLAUDE).first(),
            "gemini" to settings.providerKey(AuthMode.GEMINI).first(),
            "grok" to settings.providerKey(AuthMode.GROK).first(),
        ).filterValues { it.isNotBlank() }
        val profileKeys = settings.modelProfiles.first().mapNotNull { profile ->
            settings.modelProfileKey(profile.id).takeIf { it.isNotBlank() }?.let { profile.id to it }
        }.toMap()
        if (keys.isEmpty() && profileKeys.isEmpty()) return null
        return PortableApiKeyVault(
            providerKeys = keys,
            customEndpoints = mapOf("compatible" to settings.compatibleBaseUrl.first()).filterValues { it.isNotBlank() },
            modelProfileKeys = profileKeys,
        )
    }

    /** Restores the latest Drive backup and applies what can be applied locally; the message is exact. */
    suspend fun restoreLatest(passphrase: String): RestoreOutcome {
        val result = auto.restoreLatestFromGoogleDrive(passphrase)
        val bundle = result.bundle ?: return RestoreOutcome(false, result.message, 0)
        return applyRestoredBundle(bundle, result.apiKeyVault, "Google Drive")
    }

    /** Provider keys back into the encrypted store; the compatible endpoint when it is present. */
    private suspend fun applyApiKeyVault(vault: PortableApiKeyVault) {
        val settings = AppGraph.settings
        vault.providerKeys.forEach { (mode, key) ->
            val auth = when (mode.lowercase()) {
                "openai" -> AuthMode.API_KEY // Older Lamsa backup label.
                else -> runCatching { AuthMode.valueOf(mode.uppercase()) }.getOrNull()
            } ?: return@forEach
            settings.setProviderKey(auth, key)
        }
        vault.modelProfileKeys.forEach { (profileId, key) ->
            com.lamsa.agent.models.ModelProfiles.secretSlot(profileId)?.let { settings.writeSecret(it, key) }
        }
        vault.customEndpoints["compatible"]?.takeIf { it.isNotBlank() }?.let { settings.setCompatibleBaseUrl(it) }
    }

    companion object {
        /** The pre-apply validation, straight from the appData client so tests can call it. */
        fun validateBundle(bundle: LamsaBackupBundle): String? = DriveAppDataBackup.validateBundle(bundle)

        /** What this build's backup actually contains; the UI quotes it verbatim. */
        fun snapshotContents(): String =
            "portable preferences · conversations and metadata · skills · provider and model-profile keys · attachment manifests (AES-256-GCM)"

        /** Skills live in the same vault root the installer uses. */
        fun skillRoot(appFilesRoot: File): File = GitHubSkillSourceRegistry.vaultDir(appFilesRoot)

        /** Reads slug -> SKILL.md body from an installed-vault directory. Pure file work, JVM-testable. */
        fun skillsSnapshot(root: File): Map<String, String> =
            root.listFiles { f -> f.isDirectory }
                .orEmpty()
                .mapNotNull { dir ->
                    val skill = File(dir, "SKILL.md").takeIf { it.isFile } ?: return@mapNotNull null
                    runCatching { dir.name to skill.readText() }.getOrNull()
                }
                .toMap()

        /** Writes slug -> SKILL.md back under [root]; returns how many files were actually written. */
        fun applySkills(root: File, skills: Map<String, String>): Int =
            skills.count { (slug, body) ->
                if (slug.isBlank() || slug.contains('/') || slug.contains("..")) return@count false
                runCatching {
                    val dir = File(root, slug)
                    dir.mkdirs()
                    File(dir, "SKILL.md").writeText(body)
                }.isSuccess
            }

        private fun conversationCount(bundle: LamsaBackupBundle): Int =
            runCatching { ConversationBackup.decode(bundle.conversationsJson).conversations.orEmpty().size }.getOrDefault(0)

        private fun messageCount(bundle: LamsaBackupBundle): Int =
            runCatching {
                ConversationBackup.decode(bundle.conversationsJson).conversations.orEmpty().sumOf { it.messages.size }
            }.getOrDefault(0)
    }
}

data class RestoreOutcome(val ok: Boolean, val message: String, val skillsApplied: Int)

/** The real result of an appDataFolder backup upload. */
data class AppSyncOutcome(
    val ok: Boolean,
    val message: String,
    val fileId: String? = null,
    val sizeBytes: Long = 0L,
    val modifiedTime: String = "",
)
