package com.lamsa.agent.files

import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.AttachmentKind
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.readUpTo
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ToolCapability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.nio.charset.StandardCharsets

data class ModelMediaCapabilities(
    val supportsVision: Boolean = true,
    val supportsAudio: Boolean = false,
    val supportsVideo: Boolean = false,
    val maxInlineImages: Int = MAX_IMAGES_PER_MESSAGE,
    val maxExtractedTextChars: Int = 60_000,
) {
    companion object {
        const val MAX_DOCS_PER_MESSAGE = 20
        const val MAX_IMAGES_PER_MESSAGE = 20
        const val MAX_MEDIA_PER_MESSAGE = 20
        const val MAX_TOTAL_PER_MESSAGE = MAX_DOCS_PER_MESSAGE + MAX_IMAGES_PER_MESSAGE + MAX_MEDIA_PER_MESSAGE
    }
}

data class MultimodalBatchResult(
    val accepted: List<Attachment>,
    val rejected: List<Attachment>,
    val documentCount: Int,
    val imageCount: Int,
    val mediaCount: Int,
    val notices: List<String>,
)

data class AdaptedModelPayload(
    val inlineImages: List<Attachment>,
    val inlineAudio: List<Attachment>,
    val inlineVideo: List<Attachment>,
    val textContextBlock: String,
    val adaptationNotes: List<String>,
)

/**
 * Heavy multimodal attachment batcher & capability-adaptive encoder.
 *
 * Enforces generous per-category budgets per message:
 * - Up to 20 documents (`TEXT`, `DOCUMENT`)
 * - Up to 20 images (`IMAGE`)
 * - Up to 20 audio/video media files (`AUDIO`, `VIDEO`)
 * Total: 60 attachments per message, adapting delivery automatically to the active model's capabilities.
 */
object MultimodalAndPathAccessEngine {

    fun validateBatch(attachments: List<Attachment>): MultimodalBatchResult {
        val accepted = ArrayList<Attachment>()
        val rejected = ArrayList<Attachment>()
        val notices = ArrayList<String>()
        var docs = 0
        var images = 0
        var media = 0

        for (item in attachments) {
            when (item.kind) {
                AttachmentKind.TEXT, AttachmentKind.DOCUMENT -> {
                    if (docs < ModelMediaCapabilities.MAX_DOCS_PER_MESSAGE) {
                        docs++
                        accepted += item
                    } else {
                        rejected += item
                    }
                }
                AttachmentKind.IMAGE -> {
                    if (images < ModelMediaCapabilities.MAX_IMAGES_PER_MESSAGE) {
                        images++
                        accepted += item
                    } else {
                        rejected += item
                    }
                }
                AttachmentKind.AUDIO, AttachmentKind.VIDEO -> {
                    if (media < ModelMediaCapabilities.MAX_MEDIA_PER_MESSAGE) {
                        media++
                        accepted += item
                    } else {
                        rejected += item
                    }
                }
            }
        }
        if (rejected.isNotEmpty()) {
            notices += "Batch cap reached (max 20 documents, 20 images, 20 audio/video media per message); ${rejected.size} extra item(s) skipped."
        }
        return MultimodalBatchResult(
            accepted = accepted,
            rejected = rejected,
            documentCount = docs,
            imageCount = images,
            mediaCount = media,
            notices = notices,
        )
    }

    fun adaptForModel(
        attachments: List<Attachment>,
        capabilities: ModelMediaCapabilities,
    ): AdaptedModelPayload {
        val batch = validateBatch(attachments)
        val inlineImages = ArrayList<Attachment>()
        val inlineAudio = ArrayList<Attachment>()
        val inlineVideo = ArrayList<Attachment>()
        val notes = ArrayList<String>(batch.notices)
        val sb = StringBuilder()

        var remainingText = capabilities.maxExtractedTextChars
        for (a in batch.accepted) {
            val label = a.name ?: a.file ?: a.kind.name.lowercase()
            when (a.kind) {
                AttachmentKind.IMAGE -> {
                    if (capabilities.supportsVision && inlineImages.size < capabilities.maxInlineImages) {
                        inlineImages += a
                    } else {
                        notes += "Image '$label' sent as metadata marker (active model vision limit/unsupported)."
                        sb.append("\n[image: ").append(label).append("]")
                    }
                }
                AttachmentKind.AUDIO -> {
                    if (capabilities.supportsAudio) {
                        inlineAudio += a
                    } else {
                        notes += "Audio '$label' adapted to metadata/transcript fallback for text-only model."
                        sb.append("\n[audio: ").append(label)
                        if (!a.text.isNullOrBlank()) sb.append(" | transcript: ").append(a.text.take(2_000))
                        sb.append("]")
                    }
                }
                AttachmentKind.VIDEO -> {
                    if (capabilities.supportsVideo) {
                        inlineVideo += a
                    } else {
                        notes += "Video '$label' adapted to metadata/summary fallback for non-video model."
                        sb.append("\n[video: ").append(label)
                        if (!a.text.isNullOrBlank()) sb.append(" | notes: ").append(a.text.take(2_000))
                        sb.append("]")
                    }
                }
                AttachmentKind.TEXT, AttachmentKind.DOCUMENT -> {
                    val text = a.text.orEmpty()
                    val chunk = if (remainingText > 0) text.take(remainingText) else ""
                    remainingText = (remainingText - chunk.length).coerceAtLeast(0)
                    sb.append("\n\n[document: ").append(label).append("]\n").append(chunk)
                    if (chunk.length < text.length) {
                        sb.append("\n... (truncated to model text budget)")
                    }
                }
            }
        }
        return AdaptedModelPayload(
            inlineImages = inlineImages,
            inlineAudio = inlineAudio,
            inlineVideo = inlineVideo,
            textContextBlock = sb.toString().trim(),
            adaptationNotes = notes,
        )
    }
}

enum class PathAccessTier {
    DIRECT_POSIX,
    SAF_DOCUMENT_TREE,
    MEDIA_STORE,
    SHIZUKU_BRIDGE,
}

data class PathAccessResolution(
    val ok: Boolean,
    val resolvedTier: PathAccessTier? = null,
    val attemptedTiers: List<PathAccessTier>,
    val path: String,
    val contentPreview: String? = null,
    val isDirectory: Boolean = false,
    val entries: List<String> = emptyList(),
    val message: String,
)

/**
 * Escalating restricted-path resolver respecting Android scoped storage & security boundaries.
 *
 * Escalation order:
 * 1. [PathAccessTier.DIRECT_POSIX] — direct readable File / workspace path
 * 2. [PathAccessTier.SAF_DOCUMENT_TREE] — user-granted SAF document tree provider
 * 3. [PathAccessTier.MEDIA_STORE] — Android MediaStore indexed media/documents lookup
 * 4. [PathAccessTier.SHIZUKU_BRIDGE] — user-authorized Shizuku shell read (when explicitly granted)
 *
 * Never bypasses Android sandboxing or `FLAG_SECURE`; if all 4 tiers fail, returns an honest,
 * actionable explanation (e.g., request SAF folder binding in Attach -> Folder).
 */
class RestrictedPathAccessResolver(
    private val gateProvider: () -> CapabilityAccessGate = { CapabilityAccessGate.DENY_ALL },
    private val safReader: (suspend (String) -> String?)? = null,
    private val mediaStoreReader: (suspend (String) -> String?)? = null,
    private val shizukuReader: (suspend (String) -> String?)? = null,
    private val maxReadBytes: Int = 256 * 1024,
) : ToolModule {

    override val specs: List<ToolSpec> get() = SPECS

    override val offered: Set<String>
        get() = if (gateProvider().isEnabled(ToolCapability.FILE_WORKBENCH)) {
            setOf(TOOL_RESOLVE_RESTRICTED_PATH, TOOL_OPEN_LOCAL_FILE)
        } else {
            emptySet()
        }

    override fun handles(name: String): Boolean =
        name == TOOL_RESOLVE_RESTRICTED_PATH || name == TOOL_OPEN_LOCAL_FILE

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val gateCheck = gateProvider().check(ToolCapability.FILE_WORKBENCH)
        if (gateCheck is CapabilityGateResult.Denied) {
            return ToolResult(gateCheck.reason, null, null, null)
        }
        val path = (args["path"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val res = resolveAndRead(path)
        val body = buildString {
            append(if (res.ok) "OK: " else "ERROR: ")
            append(res.message)
            if (res.entries.isNotEmpty()) {
                append("\nEntries (${res.entries.size}):\n")
                append(res.entries.take(50).joinToString("\n"))
            }
            if (!res.contentPreview.isNullOrEmpty()) {
                append("\n\n--- Content ---\n")
                append(res.contentPreview)
            }
        }
        return ToolResult(body, null, null, null)
    }

    suspend fun resolveAndRead(rawPath: String): PathAccessResolution = withContext(Dispatchers.IO) {
        val path = rawPath.trim()
        if (path.isEmpty()) {
            return@withContext PathAccessResolution(
                ok = false,
                attemptedTiers = emptyList(),
                path = path,
                message = "Path is empty.",
            )
        }
        val attempted = ArrayList<PathAccessTier>()

        // Tier 1: DIRECT_POSIX
        attempted += PathAccessTier.DIRECT_POSIX
        val file = File(path)
        if (file.exists() && file.canRead()) {
            return@withContext if (file.isDirectory) {
                val names = file.listFiles()?.sortedBy { it.name }?.map {
                    if (it.isDirectory) "${it.name}/" else "${it.name} (${it.length()}B)"
                }.orEmpty()
                PathAccessResolution(
                    ok = true,
                    resolvedTier = PathAccessTier.DIRECT_POSIX,
                    attemptedTiers = attempted,
                    path = file.absolutePath,
                    isDirectory = true,
                    entries = names,
                    message = "Resolved directory via DIRECT_POSIX: ${file.absolutePath}",
                )
            } else {
                val bytes = file.inputStream().use { it.readUpTo(maxReadBytes) }
                val text = String(bytes, StandardCharsets.UTF_8)
                PathAccessResolution(
                    ok = true,
                    resolvedTier = PathAccessTier.DIRECT_POSIX,
                    attemptedTiers = attempted,
                    path = file.absolutePath,
                    contentPreview = text,
                    message = "Opened local file via DIRECT_POSIX: ${file.absolutePath} (${bytes.size} bytes read)",
                )
            }
        }

        // Tier 2: SAF_DOCUMENT_TREE
        attempted += PathAccessTier.SAF_DOCUMENT_TREE
        val safContent = runCatching { safReader?.invoke(path) }.getOrNull()
        if (safContent != null) {
            return@withContext PathAccessResolution(
                ok = true,
                resolvedTier = PathAccessTier.SAF_DOCUMENT_TREE,
                attemptedTiers = attempted,
                path = path,
                contentPreview = safContent.take(maxReadBytes),
                message = "Opened via SAF_DOCUMENT_TREE: $path",
            )
        }

        // Tier 3: MEDIA_STORE
        attempted += PathAccessTier.MEDIA_STORE
        val mediaContent = runCatching { mediaStoreReader?.invoke(path) }.getOrNull()
        if (mediaContent != null) {
            return@withContext PathAccessResolution(
                ok = true,
                resolvedTier = PathAccessTier.MEDIA_STORE,
                attemptedTiers = attempted,
                path = path,
                contentPreview = mediaContent.take(maxReadBytes),
                message = "Opened via MEDIA_STORE: $path",
            )
        }

        // Tier 4: SHIZUKU_BRIDGE (only if user enabled SHIZUKU_POWER capability as well)
        attempted += PathAccessTier.SHIZUKU_BRIDGE
        if (gateProvider().isEnabled(ToolCapability.SHIZUKU_POWER)) {
            val shizukuContent = runCatching { shizukuReader?.invoke(path) }.getOrNull()
            if (shizukuContent != null) {
                return@withContext PathAccessResolution(
                    ok = true,
                    resolvedTier = PathAccessTier.SHIZUKU_BRIDGE,
                    attemptedTiers = attempted,
                    path = path,
                    contentPreview = shizukuContent.take(maxReadBytes),
                    message = "Opened via SHIZUKU_BRIDGE: $path",
                )
            }
        }

        PathAccessResolution(
            ok = false,
            resolvedTier = null,
            attemptedTiers = attempted,
            path = path,
            message = "Unable to access '$path' across tiers (${attempted.joinToString(" -> ")}). " +
                "Android scoped storage restricts this location; grant folder access via Attach -> Folder (SAF) or enable Shizuku in Lamsa Settings.",
        )
    }

    companion object {
        const val TOOL_RESOLVE_RESTRICTED_PATH = "resolve_restricted_path"
        const val TOOL_OPEN_LOCAL_FILE = "open_local_file"

        val SPECS: List<ToolSpec> = listOf(
            ToolSpec(
                name = TOOL_RESOLVE_RESTRICTED_PATH,
                description = "Resolve and inspect a local or Android restricted path by escalating cleanly through DIRECT_POSIX -> SAF_DOCUMENT_TREE -> MEDIA_STORE -> SHIZUKU_BRIDGE.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "Absolute path or SAF-relative path to inspect.")
                        }
                    }
                    put("required", JsonArray(listOf(JsonPrimitive("path"))))
                },
            ),
            ToolSpec(
                name = TOOL_OPEN_LOCAL_FILE,
                description = "Directly open and read a local file on the device (without requiring chat re-attachment) using Lamsa's path access resolver.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "Local file path to open and read.")
                        }
                    }
                    put("required", JsonArray(listOf(JsonPrimitive("path"))))
                },
            ),
        )
    }
}
