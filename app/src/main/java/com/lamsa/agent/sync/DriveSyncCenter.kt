package com.lamsa.agent.sync

import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.connectors.AppDataBackupFile
import com.lamsa.agent.connectors.DriveAppDataBackup
import com.lamsa.agent.connectors.GoogleDriveBackupAndMcp
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.security.PortableApiKeyVault
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The single wiring point between Lamsa and the already-real Google Drive stack. One Google session
 * (`AppGraph.connectors.google`), two clearly separated uses: the small encrypted app backup
 * ([buildSnapshot] / [restoreLatest]) and browsing the user's ordinary Drive files ([drive]).
 * Nothing here invents a success: every outcome comes from the real Drive call or the real crypto.
 */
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
            message = "Backed up ${bundle.skills.size} skill(s) and the index of ${conversationCount(bundle)} conversation(s). " +
                "File ${file.name} (${file.sizeBytes} B, ${file.modifiedTime}).",
            fileId = file.id,
            sizeBytes = file.sizeBytes,
            modifiedTime = file.modifiedTime,
        )
    }

    /**
     * Restore from the private space: download, decrypt with the passphrase, validate format and skill
     * names, and only then apply. Nothing local is touched before the backup passes validation; every
     * failure comes back as the exact reason.
     */
    suspend fun restoreFromAppData(passphrase: String): RestoreOutcome {
        val files = appData.listBackups()
        val file = files.firstOrNull()
            ?: return RestoreOutcome(false, "No Lamsa backup exists in the private Drive space yet.", 0)
        val bytes = appData.downloadBackup(file.id)
        val result = auto.decryptPayload(String(bytes, Charsets.UTF_8), passphrase)
        val bundle = result.bundle ?: return RestoreOutcome(false, result.message, 0)
        validateBundle(bundle)?.let { return RestoreOutcome(false, it, 0) }
        val applied = withContext(Dispatchers.IO) { applySkills(skillRoot(appFilesRoot), bundle.skills) }
        result.apiKeyVault?.let { vault -> applyApiKeyVault(vault) }
        val vaultNote = if (result.apiKeyVault != null) " Provider keys were reapplied." else ""
        return RestoreOutcome(
            ok = true,
            message = "Restored ${bundle.skills.size} skill(s) ($applied written) and the index of " +
                "${conversationCount(bundle)} conversation(s) from the backup of ${file.modifiedTime}.$vaultNote",
            skillsApplied = applied,
        )
    }

    /** The backup that really exists in the private space right now, or null (nothing / not reachable). */
    suspend fun backupInfo(): AppDataBackupFile? = runCatching { appData.listBackups().firstOrNull() }.getOrNull()

    /**
     * A snapshot of the small app data set: every installed vault skill's SKILL.md and the conversation
     * index (ids and titles, never message bodies). The PIN-sealed API-key vault is sealed over this
     * bundle by [AutoSyncManager.buildEncryptedPayload] at sync time.
     */
    suspend fun buildSnapshot(): LamsaBackupBundle {
        val conversations = runCatching {
            AppGraph.chats.conversations().first().map { SnapshotConversation(it.id, it.title, it.updatedAt) }
        }.getOrDefault(emptyList())
        return LamsaBackupBundle(
            skills = skillsSnapshot(skillRoot(appFilesRoot)),
            conversationsJson = Json.encodeToString(conversationList, conversations),
        )
    }

    /** Builds the PIN-sealed vault from the real provider keys, the same way the Seal Vault screen does. */
    suspend fun currentApiKeyVault(): PortableApiKeyVault? {
        val settings = AppGraph.settings
        val keys = mapOf(
            "compatible" to settings.providerKey(AuthMode.COMPATIBLE).first(),
            "openai" to settings.providerKey(AuthMode.API_KEY).first(),
            "claude" to settings.providerKey(AuthMode.CLAUDE).first(),
            "gemini" to settings.providerKey(AuthMode.GEMINI).first(),
        ).filterValues { it.isNotBlank() }
        if (keys.isEmpty()) return null
        return PortableApiKeyVault(
            providerKeys = keys,
            customEndpoints = mapOf("compatible" to settings.compatibleBaseUrl.first()).filterValues { it.isNotBlank() },
        )
    }

    /** Restores the latest Drive backup and applies what can be applied locally; the message is exact. */
    suspend fun restoreLatest(passphrase: String): RestoreOutcome {
        val result = auto.restoreLatestFromGoogleDrive(passphrase)
        val bundle = result.bundle ?: return RestoreOutcome(false, result.message, 0)
        val applied = withContext(Dispatchers.IO) { applySkills(skillRoot(appFilesRoot), bundle.skills) }
        result.apiKeyVault?.let { vault -> applyApiKeyVault(vault) }
        val vaultNote = if (result.apiKeyVault != null) " Provider keys were reapplied." else ""
        return RestoreOutcome(
            ok = true,
            message = "Restored ${bundle.skills.size} skill(s) ($applied written) and the index of " +
                "${conversationCount(bundle)} conversation(s).$vaultNote",
            skillsApplied = applied,
        )
    }

    /** Provider keys back into the encrypted store; the compatible endpoint when it is present. */
    private suspend fun applyApiKeyVault(vault: PortableApiKeyVault) {
        val settings = AppGraph.settings
        vault.providerKeys.forEach { (mode, key) ->
            val auth = runCatching { AuthMode.valueOf(mode.uppercase()) }.getOrNull() ?: return@forEach
            settings.setProviderKey(auth, key)
        }
        vault.customEndpoints["compatible"]?.takeIf { it.isNotBlank() }?.let { settings.setCompatibleBaseUrl(it) }
    }

    companion object {
        /** The pre-apply validation, straight from the appData client so tests can call it. */
        fun validateBundle(bundle: LamsaBackupBundle): String? = DriveAppDataBackup.validateBundle(bundle)

        /** What this build's backup actually contains; the UI quotes it verbatim. */
        fun snapshotContents(): String =
            "installed skills · conversation index · provider API keys (PIN-sealed AES-256-GCM)"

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

        @Serializable
        private data class SnapshotConversation(val id: Long, val title: String, val updatedAt: Long)

        private val conversationList = ListSerializer(SnapshotConversation.serializer())

        private fun conversationCount(bundle: LamsaBackupBundle): Int =
            runCatching {
                Json.decodeFromString(conversationList, bundle.conversationsJson).size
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
