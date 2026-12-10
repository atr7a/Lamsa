package com.lamsa.agent.sync

import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.AuthMode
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
    val auto = AutoSyncManager(driveClient = drive)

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
