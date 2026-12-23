package com.lamsa.agent.sync

import com.lamsa.agent.connectors.GoogleDriveBackupAndMcp
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.security.PortableApiKeyVault
import com.lamsa.agent.security.PortableBackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

enum class AutoSyncTarget {
    OFF,
    GOOGLE_DRIVE,
    GITHUB_GIST,
    SAF_LOCAL,
}

@Serializable
data class LamsaBackupBundle(
    val formatVersion: Int = 1,
    val backupId: String = "",
    val exportedAtMs: Long = System.currentTimeMillis(),
    val settings: Map<String, String> = emptyMap(),
    val skills: Map<String, String> = emptyMap(),
    val workspaceDocs: Map<String, String> = emptyMap(),
    val conversationsJson: String = "[]",
    val encryptedApiKeyVault: String? = null,
)

data class AutoSyncResult(
    val ok: Boolean,
    val target: AutoSyncTarget,
    val remoteId: String? = null,
    val message: String,
)

data class AutoRestoreResult(
    val ok: Boolean,
    val bundle: LamsaBackupBundle? = null,
    val apiKeyVault: PortableApiKeyVault? = null,
    val message: String,
)

/**
 * Automatic encrypted backup and restore manager for Lamsa.
 *
 * Supports:
 * - Google Drive (`Lamsa Backups` folder) via [GoogleDriveBackupAndMcp]
 * - GitHub Private Gist (`public = false`) via GitHub REST API
 * - SAF local encrypted export/import streams as offline fallback
 *
 * Every backup is encrypted with [PortableBackupCrypto] (AES-256-GCM + PBKDF2WithHmacSHA256)
 * using the user's PIN / Passphrase so API keys, chats, settings, skills, and `LAMSA.md` survive
 * uninstalls and phone migrations cleanly.
 */
class AutoSyncManager(
    private val http: OkHttpClient = OkHttpClient(),
    private val driveClient: GoogleDriveBackupAndMcp? = null,
    private val githubApiBaseUrl: String = "https://api.github.com",
    private val gateProvider: () -> CapabilityAccessGate = { CapabilityAccessGate.allowAllForManualUserAction() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun buildEncryptedPayload(
        bundle: LamsaBackupBundle,
        passphrase: String,
        apiKeyVault: PortableApiKeyVault? = null,
        kdfIterations: Int = com.lamsa.agent.security.PortableBackupEnvelope.DEFAULT_ITERATIONS,
    ): String {
        val sealedVault = apiKeyVault?.let {
            PortableBackupCrypto.encryptApiKeyVault(it, passphrase, kdfIterations)
        } ?: bundle.encryptedApiKeyVault
        val fullBundle = bundle.copy(encryptedApiKeyVault = sealedVault)
        val rawJson = json.encodeToString(fullBundle)
        return PortableBackupCrypto.encryptText(rawJson, passphrase, kdfIterations)
    }

    fun decryptPayload(encryptedEnvelope: String, passphrase: String): AutoRestoreResult {
        return try {
            val rawJson = PortableBackupCrypto.decryptText(encryptedEnvelope, passphrase)
            val bundle = json.decodeFromString<LamsaBackupBundle>(rawJson)
            val vault = bundle.encryptedApiKeyVault?.let {
                PortableBackupCrypto.decryptApiKeyVault(it, passphrase)
            }
            AutoRestoreResult(
                ok = true,
                bundle = bundle,
                apiKeyVault = vault,
                message = "Backup decrypted successfully (${bundle.skills.size} skills, ${bundle.workspaceDocs.size} workspace docs).",
            )
        } catch (e: Exception) {
            AutoRestoreResult(
                ok = false,
                message = e.message ?: "Failed to decrypt backup.",
            )
        }
    }

    suspend fun syncToGoogleDrive(
        bundle: LamsaBackupBundle,
        passphrase: String,
        apiKeyVault: PortableApiKeyVault? = null,
        fileName: String = DEFAULT_BACKUP_FILENAME,
        enforceGate: Boolean = true,
    ): AutoSyncResult = withContext(Dispatchers.IO) {
        if (enforceGate) {
            val gate = gateProvider()
            if (!gate.isExtendedEnabled(ExtendedCapability.AUTO_SYNC)) {
                return@withContext AutoSyncResult(
                    ok = false,
                    target = AutoSyncTarget.GOOGLE_DRIVE,
                    message = gate.denialMessage(ExtendedCapability.AUTO_SYNC),
                )
            }
        }
        val drive = driveClient ?: return@withContext AutoSyncResult(
            ok = false,
            target = AutoSyncTarget.GOOGLE_DRIVE,
            message = "Google Drive client is not connected.",
        )
        try {
            val encrypted = buildEncryptedPayload(bundle, passphrase, apiKeyVault)
            val folder = drive.ensureBackupsFolder()
            val uploaded = drive.uploadFile(
                folderId = folder.id,
                fileName = fileName,
                bytes = encrypted.toByteArray(StandardCharsets.UTF_8),
                mimeType = "application/json",
            )
            AutoSyncResult(
                ok = true,
                target = AutoSyncTarget.GOOGLE_DRIVE,
                remoteId = uploaded.id,
                message = "Encrypted backup synced to Google Drive (${folder.name}/${uploaded.name}).",
            )
        } catch (e: Exception) {
            AutoSyncResult(
                ok = false,
                target = AutoSyncTarget.GOOGLE_DRIVE,
                message = "Google Drive sync failed: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    suspend fun restoreLatestFromGoogleDrive(
        passphrase: String,
        fileNamePrefix: String = "lamsa-backup",
    ): AutoRestoreResult = withContext(Dispatchers.IO) {
        val drive = driveClient ?: return@withContext AutoRestoreResult(
            ok = false,
            message = "Google Drive client is not connected.",
        )
        try {
            val folder = drive.ensureBackupsFolder()
            val files = drive.listFiles(folderId = folder.id, pageSize = 20)
            // Drive's list order is not guaranteed unless orderBy is requested; choose by the
            // server-provided RFC 3339 modifiedTime instead of trusting the first page item.
            val latest = files.filter { it.name.startsWith(fileNamePrefix) }
                .maxByOrNull { it.modifiedTime }
                ?: return@withContext AutoRestoreResult(
                    ok = false,
                    message = "No Lamsa backup files found in Google Drive '${folder.name}'.",
                )
            val encrypted = drive.readFileText(latest.id)
            decryptPayload(encrypted, passphrase)
        } catch (e: Exception) {
            AutoRestoreResult(
                ok = false,
                message = "Google Drive restore failed: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    suspend fun syncToGitHubPrivateGist(
        githubToken: String,
        bundle: LamsaBackupBundle,
        passphrase: String,
        apiKeyVault: PortableApiKeyVault? = null,
        existingGistId: String? = null,
        fileName: String = DEFAULT_BACKUP_FILENAME,
        enforceGate: Boolean = true,
    ): AutoSyncResult = withContext(Dispatchers.IO) {
        if (enforceGate) {
            val gate = gateProvider()
            if (!gate.isExtendedEnabled(ExtendedCapability.AUTO_SYNC)) {
                return@withContext AutoSyncResult(
                    ok = false,
                    target = AutoSyncTarget.GITHUB_GIST,
                    message = gate.denialMessage(ExtendedCapability.AUTO_SYNC),
                )
            }
        }
        val token = githubToken.trim()
        if (token.isEmpty()) {
            return@withContext AutoSyncResult(
                ok = false,
                target = AutoSyncTarget.GITHUB_GIST,
                message = "GitHub personal access token (gist scope) is required.",
            )
        }
        try {
            val encrypted = buildEncryptedPayload(bundle, passphrase, apiKeyVault)
            val payload = buildJsonObject {
                put("description", "Lamsa Encrypted Portable Backup (AES-256-GCM)")
                put("public", false)
                putJsonObject("files") {
                    putJsonObject(fileName) {
                        put("content", encrypted)
                    }
                }
            }.toString()
            val base = githubApiBaseUrl.trimEnd('/')
            val url = if (existingGistId.isNullOrBlank()) "$base/gists" else "$base/gists/${existingGistId.trim()}"
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Lamsa-Android")
            val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = if (existingGistId.isNullOrBlank()) reqBuilder.post(body).build() else reqBuilder.patch(body).build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AutoSyncResult(
                        ok = false,
                        target = AutoSyncTarget.GITHUB_GIST,
                        message = "GitHub Gist HTTP ${resp.code}: ${raw.take(200)}",
                    )
                }
                val gistId = runCatching {
                    json.parseToJsonElement(raw).jsonObject["id"]?.jsonPrimitive?.content
                }.getOrNull()
                AutoSyncResult(
                    ok = true,
                    target = AutoSyncTarget.GITHUB_GIST,
                    remoteId = gistId,
                    message = "Encrypted backup synced to GitHub Private Gist (${gistId ?: "saved"}).",
                )
            }
        } catch (e: Exception) {
            AutoSyncResult(
                ok = false,
                target = AutoSyncTarget.GITHUB_GIST,
                message = "GitHub Gist sync failed: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    suspend fun restoreFromGitHubPrivateGist(
        githubToken: String,
        gistId: String,
        passphrase: String,
        fileName: String = DEFAULT_BACKUP_FILENAME,
    ): AutoRestoreResult = withContext(Dispatchers.IO) {
        val token = githubToken.trim()
        val id = gistId.trim()
        if (token.isEmpty() || id.isEmpty()) {
            return@withContext AutoRestoreResult(ok = false, message = "GitHub token and Gist ID are required.")
        }
        try {
            val base = githubApiBaseUrl.trimEnd('/')
            val req = Request.Builder()
                .url("$base/gists/$id")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Lamsa-Android")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AutoRestoreResult(ok = false, message = "GitHub Gist HTTP ${resp.code}.")
                }
                val filesObj = json.parseToJsonElement(raw).jsonObject["files"]?.jsonObject
                    ?: return@withContext AutoRestoreResult(ok = false, message = "No files found in Gist $id.")
                val fileObj = (filesObj[fileName] ?: filesObj.values.firstOrNull())?.jsonObject
                    ?: return@withContext AutoRestoreResult(ok = false, message = "Backup file missing in Gist $id.")
                val content = fileObj["content"]?.jsonPrimitive?.content
                    ?: return@withContext AutoRestoreResult(ok = false, message = "Backup content empty in Gist $id.")
                decryptPayload(content, passphrase)
            }
        } catch (e: Exception) {
            AutoRestoreResult(ok = false, message = "GitHub Gist restore failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    @Throws(IOException::class)
    fun exportEncryptedToStream(
        output: OutputStream,
        bundle: LamsaBackupBundle,
        passphrase: String,
        apiKeyVault: PortableApiKeyVault? = null,
    ) {
        val encrypted = buildEncryptedPayload(bundle, passphrase, apiKeyVault)
        output.write(encrypted.toByteArray(StandardCharsets.UTF_8))
        output.flush()
    }

    @Throws(IOException::class)
    fun importEncryptedFromStream(input: InputStream, passphrase: String): AutoRestoreResult {
        val encrypted = input.readBytes().toString(StandardCharsets.UTF_8)
        return decryptPayload(encrypted, passphrase)
    }

    companion object {
        const val DEFAULT_BACKUP_FILENAME = "lamsa-backup-latest.enc.json"
    }
}
