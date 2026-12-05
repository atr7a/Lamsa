package com.lamsa.agent.perception

data class OcrBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float = 1.0f,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

interface TextRecognizerBackend {
    suspend fun recognize(imageBytes: ByteArray, width: Int, height: Int): List<OcrBlock>
}

/**
 * On-device OCR engine abstraction (OmniParser-inspired) for games, Canvas, and WebViews
 * where Android Accessibility trees are sparse or empty.
 */
class MlKitOcrEngine(
    private val backend: TextRecognizerBackend? = null,
) {
    suspend fun extractBlocks(imageBytes: ByteArray, width: Int, height: Int): List<OcrBlock> =
        backend?.recognize(imageBytes, width, height) ?: emptyList()

    companion object {
        fun formatForPrompt(blocks: List<OcrBlock>, screenWidth: Int, screenHeight: Int): String {
            if (blocks.isEmpty()) return "(no OCR text detected)"
            return blocks.mapIndexed { idx, b ->
                val (nx, ny) = PixelGridOverlay.pixelToNormalized(b.centerX, b.centerY, screenWidth, screenHeight)
                "[O${idx + 1}] \"${b.text}\" @($nx,$ny)"
            }.joinToString("\n")
        }
    }
}
