package com.lamsa.agent.integrations

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String = "",
)

/**
 * Passphrase/PIN-based AES-256-GCM encryption for portable backups (chats, skills, settings,
 * and optional API keys) that survive Android app uninstall/reinstall across devices.
 */
object PortableBackupCrypto {
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(plaintext: String, passphrase: String): String {
        require(passphrase.length >= 4) { "Passphrase/PIN must be at least 4 characters" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val envelope = JSONObject()
            .put("version", 1)
            .put("alg", "AES-256-GCM-PBKDF2")
            .put("salt", Base64.getEncoder().encodeToString(salt))
            .put("iv", Base64.getEncoder().encodeToString(iv))
            .put("data", Base64.getEncoder().encodeToString(ciphertext))
        return envelope.toString()
    }

    fun decrypt(envelopeJson: String, passphrase: String): String {
        val envelope = JSONObject(envelopeJson)
        val salt = Base64.getDecoder().decode(envelope.getString("salt"))
        val iv = Base64.getDecoder().decode(envelope.getString("iv"))
        val data = Base64.getDecoder().decode(envelope.getString("data"))
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val plainBytes = cipher.doFinal(data)
        return String(plainBytes, Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}

/**
 * Real Google Drive REST v3 MCP/Backup client.
 * Lets Lamsa inspect Drive files/folders, create folders (e.g., `Lamsa Backups`),
 * read documents directly from Drive, and sync encrypted backup snapshots automatically.
 */
class GoogleDriveBackupAndMcp(
    private val accessTokenProvider: () -> String?,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val apiBaseUrl: String = "https://www.googleapis.com/drive/v3",
    private val uploadBaseUrl: String = "https://www.googleapis.com/upload/drive/v3",
) {
    fun listFiles(query: String = "trashed = false", pageSize: Int = 50): Result<List<DriveFileItem>> {
        val token = accessTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Google Drive OAuth token not connected"))
        val encodedQ = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "$apiBaseUrl/files?q=$encodedQ&pageSize=$pageSize&fields=files(id,name,mimeType,modifiedTime)"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Drive listFiles failed (${resp.code}): ${body.take(200)}" }
                val arr = JSONObject(body).optJSONArray("files")
                buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            add(
                                DriveFileItem(
                                    id = obj.getString("id"),
                                    name = obj.optString("name", ""),
                                    mimeType = obj.optString("mimeType", ""),
                                    modifiedTime = obj.optString("modifiedTime", ""),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    fun createFolder(folderName: String, parentFolderId: String? = null): Result<DriveFileItem> {
        val token = accessTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Google Drive OAuth token not connected"))
        val metadata = JSONObject()
            .put("name", folderName)
            .put("mimeType", FOLDER_MIME)
        if (!parentFolderId.isNullOrBlank()) {
            metadata.put("parents", org.json.JSONArray().put(parentFolderId))
        }
        val req = Request.Builder()
            .url("$apiBaseUrl/files")
            .header("Authorization", "Bearer $token")
            .post(metadata.toString().toRequestBody(JSON_MEDIA))
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Drive createFolder failed (${resp.code}): ${body.take(200)}" }
                val obj = JSONObject(body)
                DriveFileItem(
                    id = obj.getString("id"),
                    name = obj.optString("name", folderName),
                    mimeType = obj.optString("mimeType", FOLDER_MIME),
                )
            }
        }
    }

    fun readFileText(fileId: String): Result<String> {
        val token = accessTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Google Drive OAuth token not connected"))
        val req = Request.Builder()
            .url("$apiBaseUrl/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Drive readFileText failed (${resp.code}): ${body.take(200)}" }
                body
            }
        }
    }

    fun uploadEncryptedBackup(
        fileName: String,
        plainBackupJson: String,
        passphrase: String,
        parentFolderId: String? = null,
    ): Result<DriveFileItem> {
        val token = accessTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Google Drive OAuth token not connected"))
        val encryptedPayload = PortableBackupCrypto.encrypt(plainBackupJson, passphrase)
        val boundary = "lamsa_backup_boundary_${System.currentTimeMillis()}"
        val metadata = JSONObject()
            .put("name", fileName)
            .put("mimeType", "application/json")
        if (!parentFolderId.isNullOrBlank()) {
            metadata.put("parents", org.json.JSONArray().put(parentFolderId))
        }
        val multipartBody = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata.toString())
            append("\r\n--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(encryptedPayload)
            append("\r\n--$boundary--")
        }
        val req = Request.Builder()
            .url("$uploadBaseUrl/files?uploadType=multipart")
            .header("Authorization", "Bearer $token")
            .post(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Drive uploadEncryptedBackup failed (${resp.code}): ${body.take(200)}" }
                val obj = JSONObject(body)
                DriveFileItem(
                    id = obj.getString("id"),
                    name = obj.optString("name", fileName),
                    mimeType = obj.optString("mimeType", "application/json"),
                )
            }
        }
    }

    companion object {
        const val DEFAULT_BACKUP_FOLDER = "Lamsa Backups"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
