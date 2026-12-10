package com.lamsa.agent.connectors

import com.lamsa.agent.i18n.tr
import com.lamsa.agent.sync.LamsaBackupBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/** One Lamsa backup file living in the private appDataFolder space, as the Drive API reports it. */
data class AppDataBackupFile(
    val id: String,
    val name: String,
    val sizeBytes: Long = 0L,
    val modifiedTime: String = "",
)

/**
 * The private Lamsa backup in Google Drive's `appDataFolder` space — hidden from the user's normal Drive,
 * readable only by this app, and authorized by the narrow `drive.appdata` scope. Exactly one backup file is
 * kept ([FILE_NAME]); a new backup updates that file in place, so backups never duplicate. The content is
 * the already-encrypted envelope from [com.lamsa.agent.sync.AutoSyncManager]; this class never sees plaintext.
 */
class DriveAppDataBackup(
    private val http: OkHttpClient,
    private val accessTokenProvider: suspend () -> String,
    private val apiBaseUrl: String = "https://www.googleapis.com/drive/v3",
    private val uploadBaseUrl: String = "https://www.googleapis.com/upload/drive/v3",
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Lists the Lamsa backup files that actually exist in the app's private space, newest first. */
    suspend fun listBackups(): List<AppDataBackupFile> = withContext(Dispatchers.IO) {
        val token = accessTokenProvider()
        val q = URLEncoder.encode("name = '${FILE_NAME}'", "UTF-8")
        val fields = URLEncoder.encode("files(id,name,size,modifiedTime)", "UTF-8")
        val url = "${apiBaseUrl.trimEnd('/')}/files?spaces=$APPDATA_SPACE&q=$q&pageSize=$PAGE_SIZE&fields=$fields"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive appData list HTTP ${resp.code}: ${body.take(200)}")
            val arr = json.parseToJsonElement(body).jsonObject["files"] as? JsonArray ?: return@use emptyList()
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                AppDataBackupFile(
                    id = id,
                    name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: FILE_NAME,
                    sizeBytes = (obj["size"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                    modifiedTime = (obj["modifiedTime"] as? JsonPrimitive)?.contentOrNull ?: "",
                )
            }.sortedByDescending { it.modifiedTime }
        }
    }

    /**
     * Uploads [bytes] as the one Lamsa backup: the existing file is updated in place, so no duplicates pile
     * up. Returns the file as the Drive API now reports it.
     */
    suspend fun uploadBackup(bytes: ByteArray): AppDataBackupFile = withContext(Dispatchers.IO) {
        val existing = listBackups().firstOrNull()
        if (existing != null) updateFile(existing.id, bytes) else createFile(bytes)
    }

    /** Downloads the encrypted backup bytes; the caller decrypts and validates them before anything is applied. */
    suspend fun downloadBackup(fileId: String): ByteArray = withContext(Dispatchers.IO) {
        val token = accessTokenProvider()
        val url = "${apiBaseUrl.trimEnd('/')}/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Drive appData read HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(200)}")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    /** Deletes one backup file (after the user confirmed in the UI); the outcome is the API's. */
    suspend fun deleteBackup(fileId: String): Unit = withContext(Dispatchers.IO) {
        val token = accessTokenProvider()
        val url = "${apiBaseUrl.trimEnd('/')}/files/${URLEncoder.encode(fileId, "UTF-8")}"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").delete().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Drive appData delete HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(200)}")
            }
        }
    }

    private suspend fun createFile(bytes: ByteArray): AppDataBackupFile {
        val token = accessTokenProvider()
        val metadata = buildJsonObject {
            put("name", FILE_NAME)
            put("parents", buildJsonArray { add(JsonPrimitive(APPDATA_SPACE)) })
        }.toString()
        return sendMultipart("POST", "${uploadBaseUrl.trimEnd('/')}/files?uploadType=multipart&fields=id,name,size,modifiedTime", token, metadata, bytes)
    }

    private suspend fun updateFile(fileId: String, bytes: ByteArray): AppDataBackupFile {
        val token = accessTokenProvider()
        // An update must not repeat the parents; the file keeps its appDataFolder home.
        val metadata = buildJsonObject { put("name", FILE_NAME) }.toString()
        return sendMultipart(
            "PATCH",
            "${uploadBaseUrl.trimEnd('/')}/files/${URLEncoder.encode(fileId, "UTF-8")}?uploadType=multipart&fields=id,name,size,modifiedTime",
            token,
            metadata,
            bytes,
        )
    }

    private suspend fun sendMultipart(method: String, url: String, token: String, metadata: String, bytes: ByteArray): AppDataBackupFile {
        val boundary = "lamsa_appdata_boundary_${System.currentTimeMillis()}"
        val prefix = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            "$metadata\r\n" +
            "--$boundary\r\n" +
            "Content-Type: application/octet-stream\r\n\r\n"
        val suffix = "\r\n--$boundary--"
        val body = prefix.toByteArray(Charsets.UTF_8) + bytes + suffix.toByteArray(Charsets.UTF_8)
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(method, body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive appData upload HTTP ${resp.code}: ${respBody.take(200)}")
            val obj = json.parseToJsonElement(respBody).jsonObject
            return AppDataBackupFile(
                id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: throw IOException("Missing backup file id"),
                name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: FILE_NAME,
                sizeBytes = (obj["size"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
                modifiedTime = (obj["modifiedTime"] as? JsonPrimitive)?.contentOrNull ?: "",
            )
        }
    }

    companion object {
        const val APPDATA_SPACE = "appDataFolder"
        const val FILE_NAME = "lamsa-backup-latest.enc.json"
        const val PAGE_SIZE = 10

        /** True-when-applicable check: right format version and safe skill slugs. Never mutates anything. */
        fun validateBundle(bundle: LamsaBackupBundle): String? = when {
            bundle.formatVersion != 1 -> tr("This backup was made by a different Lamsa version; it cannot be applied safely.")
            bundle.skills.any { (slug, _) -> slug.isBlank() || slug.contains('/') || slug.contains("..") } ->
                tr("The backup contains unsafe skill names; it was not applied.")
            else -> null
        }
    }
}
