package com.lamsa.agent.files

import java.io.File

enum class PathResolutionStrategy {
    DIRECT_POSIX,
    SAF_DOCUMENT_TREE,
    MEDIA_STORE,
    SHIZUKU_BRIDGE,
    UNAVAILABLE,
}

data class PathAccessPlan(
    val requestedPath: String,
    val primaryStrategy: PathResolutionStrategy,
    val fallbackChain: List<PathResolutionStrategy>,
    val note: String,
)

/**
 * Resolves access to user-requested paths — including restricted Android paths —
 * by trying legitimate escalating channels (POSIX -> SAF -> MediaStore -> Shizuku)
 * instead of giving up immediately.
 */
object RestrictedPathAccessResolver {

    fun resolveAccessPlan(
        requestedPath: String,
        hasSafPermission: Boolean = false,
        hasMediaStoreAccess: Boolean = true,
        shizukuAvailable: Boolean = false,
    ): PathAccessPlan {
        val normalized = requestedPath.trim()
        val file = File(normalized)
        if (file.exists() && file.canRead()) {
            return PathAccessPlan(
                requestedPath = normalized,
                primaryStrategy = PathResolutionStrategy.DIRECT_POSIX,
                fallbackChain = listOf(PathResolutionStrategy.SAF_DOCUMENT_TREE, PathResolutionStrategy.SHIZUKU_BRIDGE),
                note = "Direct POSIX read/write available at $normalized.",
            )
        }

        val chain = mutableListOf<PathResolutionStrategy>()
        if (hasSafPermission) chain.add(PathResolutionStrategy.SAF_DOCUMENT_TREE)
        if (hasMediaStoreAccess) chain.add(PathResolutionStrategy.MEDIA_STORE)
        if (shizukuAvailable) chain.add(PathResolutionStrategy.SHIZUKU_BRIDGE)
        if (!hasSafPermission) chain.add(PathResolutionStrategy.SAF_DOCUMENT_TREE)
        if (!shizukuAvailable) chain.add(PathResolutionStrategy.SHIZUKU_BRIDGE)

        val primary = chain.firstOrNull() ?: PathResolutionStrategy.UNAVAILABLE
        return PathAccessPlan(
            requestedPath = normalized,
            primaryStrategy = primary,
            fallbackChain = chain,
            note = "Restricted/unmounted path '$normalized': escalating through ${chain.joinToString(" -> ")}.",
        )
    }
}

object MultimodalAttachmentLimits {
    const val MAX_DOCUMENTS_PER_BATCH: Int = 20
    const val MAX_IMAGES_PER_BATCH: Int = 20
    const val MAX_MEDIA_ITEMS_PER_BATCH: Int = 20

    val supportedDocumentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "csv", "json", "md", "txt", "html", "xml", "zip")
    val supportedImageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp")
    val supportedAudioVideoExtensions = setOf("mp3", "wav", "m4a", "ogg", "flac", "opus", "mp4", "mkv", "webm", "mov", "3gp")

    fun validateBatchCounts(
        documentCount: Int,
        imageCount: Int,
        audioVideoCount: Int,
    ): Result<Unit> {
        if (documentCount > MAX_DOCUMENTS_PER_BATCH) {
            return Result.failure(IllegalArgumentException("Document count ($documentCount) exceeds limit of $MAX_DOCUMENTS_PER_BATCH"))
        }
        if (imageCount > MAX_IMAGES_PER_BATCH) {
            return Result.failure(IllegalArgumentException("Image count ($imageCount) exceeds limit of $MAX_IMAGES_PER_BATCH"))
        }
        if (audioVideoCount > MAX_MEDIA_ITEMS_PER_BATCH) {
            return Result.failure(IllegalArgumentException("Audio/video count ($audioVideoCount) exceeds limit of $MAX_MEDIA_ITEMS_PER_BATCH"))
        }
        return Result.success(Unit)
    }

    fun adaptMediaForModel(
        extension: String,
        modelSupportsVision: Boolean,
        modelSupportsAudioVideo: Boolean,
    ): String {
        val ext = extension.trim().lowercase().removePrefix(".")
        return when {
            ext in supportedImageExtensions ->
                if (modelSupportsVision) "send_image_inline" else "extract_ocr_or_caption_fallback"
            ext in supportedAudioVideoExtensions ->
                if (modelSupportsAudioVideo) "send_media_inline" else "extract_transcript_or_metadata_fallback"
            else -> "read_document_text_or_structure"
        }
    }
}
