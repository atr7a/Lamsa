package com.lamsa.agent.connectors

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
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

data class DriveFileEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val modifiedTime: String = "",
) {
    val isFolder: Boolean get() = mimeType == GoogleDriveBackupAndMcp.FOLDER_MIME
}

/**
 * Real Google Drive REST v3 MCP client and Backup folder manager:
 * - Lists files and folders in Drive
 * - Creates or locates the visible `Lamsa Backups` folder
 * - Reads and writes/uploads files (including encrypted backup payloads)
 * - Exposes native agent tools gated by [CapabilityAccessGate] (`GOOGLE_DRIVE_MCP`)
 */
class GoogleDriveBackupAndMcp(
    private val http: OkHttpClient = OkHttpClient(),
    private val accessTokenProvider: suspend () -> String?,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
    private val apiBaseUrl: String = "https://www.googleapis.com/drive/v3",
    private val uploadBaseUrl: String = "https://www.googleapis.com/upload/drive/v3",
) : ToolModule {

    private val json = Json { ignoreUnknownKeys = true }

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_LIST,
            description = "List files and folders in Google Drive (optionally inside a folder ID or matching a query).",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "folder_id" to ToolSchema.str("Optional parent folder ID."),
                    "query" to ToolSchema.str("Optional filename filter."),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_CREATE_FOLDER,
            description = "Create a folder in Google Drive (defaults to 'Lamsa Backups' when name is omitted).",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "name" to ToolSchema.str("Folder name, e.g. 'Lamsa Backups'."),
                    "parent_id" to ToolSchema.str("Optional parent folder ID."),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_READ,
            description = "Read the text content of a file in Google Drive by its file ID.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "file_id" to ToolSchema.str("Google Drive file ID."),
                ),
                required = listOf("file_id"),
            ),
        ),
        ToolSpec(
            name = TOOL_WRITE,
            description = "Create or update a file inside a Google Drive folder (defaults to 'Lamsa Backups').",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "name" to ToolSchema.str("File name to upload."),
                    "content" to ToolSchema.str("UTF-8 file content."),
                    "folder_id" to ToolSchema.str("Optional parent folder ID; defaults to Lamsa Backups."),
                    "mime_type" to ToolSchema.str("MIME type, e.g. application/json or text/plain."),
                ),
                required = listOf("name", "content"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ExtendedCapability.GOOGLE_DRIVE_MCP)) {
            setOf(TOOL_LIST, TOOL_CREATE_FOLDER, TOOL_READ, TOOL_WRITE)
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val verdict = gate.check(ExtendedCapability.GOOGLE_DRIVE_MCP)
        if (verdict is CapabilityGateResult.Denied) {
            return ToolResult(verdict.reason, null, null, null)
        }
        return try {
            val out = when (name) {
                TOOL_LIST -> {
                    val folderId = (args["folder_id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val query = (args["query"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val files = listFiles(folderId = folderId, nameContains = query)
                    if (files.isEmpty()) {
                        "OK: No matching files found in Google Drive."
                    } else {
                        "OK: Google Drive files (${files.size}):\n" + files.joinToString("\n") { f ->
                            val tag = if (f.isFolder) "[DIR]" else "[FILE]"
                            "• $tag ${f.name} (id=${f.id}, ${f.sizeBytes} B)"
                        }
                    }
                }
                TOOL_CREATE_FOLDER -> {
                    val folderName = (args["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        .ifBlank { DEFAULT_BACKUP_FOLDER }
                    val parentId = (args["parent_id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val created = createFolder(folderName, parentId)
                    "OK: Created Google Drive folder '${created.name}' (id=${created.id})."
                }
                TOOL_READ -> {
                    val fileId = (args["file_id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (fileId.isBlank()) return ToolResult("ERROR: file_id is required.", null, null, null)
                    val text = readFileText(fileId)
                    "OK: Drive file $fileId (${text.length} chars):\n$text"
                }
                TOOL_WRITE -> {
                    val fileName = (args["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val content = (args["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (fileName.isBlank()) return ToolResult("ERROR: name is required.", null, null, null)
                    val folderId = (args["folder_id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: ensureBackupsFolder().id
                    val mime = (args["mime_type"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: "text/plain"
                    val uploaded = uploadFile(folderId, fileName, content.toByteArray(Charsets.UTF_8), mime)
                    "OK: Uploaded '${uploaded.name}' to Google Drive (id=${uploaded.id})."
                }
                else -> "ERROR: Unknown Google Drive tool '$name'."
            }
            ToolResult(out, null, null, null)
        } catch (e: Exception) {
            ToolResult("ERROR: Google Drive MCP failed: ${e.message}", null, null, null)
        }
    }

    suspend fun listFiles(
        folderId: String? = null,
        nameContains: String? = null,
        pageSize: Int = 50,
    ): List<DriveFileEntry> = withContext(Dispatchers.IO) {
        val token = requireToken()
        val clauses = mutableListOf("trashed = false")
        if (!folderId.isNullOrBlank()) clauses += "'${escapeQuery(folderId)}' in parents"
        if (!nameContains.isNullOrBlank()) clauses += "name contains '${escapeQuery(nameContains)}'"
        val q = URLEncoder.encode(clauses.joinToString(" and "), "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime)", "UTF-8")
        val url = "${apiBaseUrl.trimEnd('/')}/files?q=$q&pageSize=$pageSize&fields=$fields"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive list HTTP ${resp.code}: ${body.take(200)}")
            val arr = json.parseToJsonElement(body).jsonObject["files"] as? JsonArray ?: return@use emptyList()
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: ""
                val mime = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull ?: ""
                val size = (obj["size"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
                val modified = (obj["modifiedTime"] as? JsonPrimitive)?.contentOrNull ?: ""
                DriveFileEntry(id, name, mime, size, modified)
            }
        }
    }

    suspend fun ensureBackupsFolder(folderName: String = DEFAULT_BACKUP_FOLDER): DriveFileEntry {
        val existing = listFiles(nameContains = folderName)
            .firstOrNull { it.isFolder && it.name.equals(folderName, ignoreCase = true) }
        if (existing != null) return existing
        return createFolder(folderName)
    }

    suspend fun createFolder(name: String, parentId: String? = null): DriveFileEntry = withContext(Dispatchers.IO) {
        val token = requireToken()
        val payload = buildJsonObject {
            put("name", name)
            put("mimeType", FOLDER_MIME)
            if (!parentId.isNullOrBlank()) {
                put("parents", buildJsonArray { add(JsonPrimitive(parentId)) })
            }
        }.toString()
        val req = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/files?fields=id,name,mimeType")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive createFolder HTTP ${resp.code}: ${body.take(200)}")
            val obj = json.parseToJsonElement(body).jsonObject
            DriveFileEntry(
                id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: throw IOException("Missing folder id"),
                name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: name,
                mimeType = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull ?: FOLDER_MIME,
            )
        }
    }

    suspend fun readFileText(fileId: String): String =
        String(readFileBytes(fileId), Charsets.UTF_8)

    suspend fun readFileBytes(fileId: String): ByteArray = withContext(Dispatchers.IO) {
        val token = requireToken()
        val req = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Drive read HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(200)}")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    /** Uploads a file into [folderId] via Google Drive multipart upload API. */
    suspend fun uploadFile(
        folderId: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "application/octet-stream",
    ): DriveFileEntry = withContext(Dispatchers.IO) {
        val token = requireToken()
        val boundary = "lamsa_drive_boundary_${System.currentTimeMillis()}"
        val metadataJson = buildJsonObject {
            put("name", fileName)
            put("mimeType", mimeType)
            put("parents", buildJsonArray { add(JsonPrimitive(folderId)) })
        }.toString()

        val prefix = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            "$metadataJson\r\n" +
            "--$boundary\r\n" +
            "Content-Type: $mimeType\r\n\r\n"
        val suffix = "\r\n--$boundary--"
        val bodyBytes = prefix.toByteArray(Charsets.UTF_8) + bytes + suffix.toByteArray(Charsets.UTF_8)

        val req = Request.Builder()
            .url("${uploadBaseUrl.trimEnd('/')}/files?uploadType=multipart&fields=id,name,mimeType,size")
            .header("Authorization", "Bearer $token")
            .post(bodyBytes.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive upload HTTP ${resp.code}: ${body.take(200)}")
            val obj = json.parseToJsonElement(body).jsonObject
            DriveFileEntry(
                id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: throw IOException("Missing uploaded file id"),
                name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: fileName,
                mimeType = (obj["mimeType"] as? JsonPrimitive)?.contentOrNull ?: mimeType,
                sizeBytes = (obj["size"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: bytes.size.toLong(),
            )
        }
    }

    /**
     * A token set just for the call in progress: the visible-Drive browser asks for the wider drive.file
     * scope with its own explained consent, and its token is used only for that browser session.
     */
    @Volatile
    var tokenOverride: String? = null

    private suspend fun requireToken(): String =
        tokenOverride?.takeIf { it.isNotBlank() }
            ?: accessTokenProvider()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Drive is not signed in. Connect Google in Lamsa Settings -> Connectors.")

    private fun escapeQuery(raw: String): String = raw.replace("\\", "\\\\").replace("'", "\\'")

    companion object {
        const val DEFAULT_BACKUP_FOLDER = "Lamsa Backups"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val TOOL_LIST = "gdrive_list_files"
        const val TOOL_CREATE_FOLDER = "gdrive_create_folder"
        const val TOOL_READ = "gdrive_read_file"
        const val TOOL_WRITE = "gdrive_write_file"
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    }
}
