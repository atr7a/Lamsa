package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.perception.MlKitOcrEngine
import com.lamsa.agent.perception.OcrBlock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

interface FloatingScreenCapturer {
    suspend fun captureFrame(): Triple<ByteArray, Int, Int>?
}

/**
 * Floating Vision tool: captures the current screen on demand and extracts pixel-grounded OCR blocks
 * for instant reading, translation, or explanation over any app or game.
 */
class FloatingVisionTool(
    private val capturer: FloatingScreenCapturer?,
    private val ocrEngine: MlKitOcrEngine = MlKitOcrEngine(),
    private val enabledProvider: () -> Boolean = { true },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "floating_vision_read",
            description = "Capture the current screen and extract OCR text with 0..1000 normalized coordinates for instant reading, translation, or explanation.",
            parameters = schema(
                props = mapOf("intent" to prop("string", "read | translate | explain (default read)")),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Floating Vision capability is disabled in Lamsa Settings.", null, null, null)
        }
        val cap = capturer ?: return ToolResult("ERROR: Screen capture unavailable.", null, null, null)
        val intent = args["intent"]?.jsonPrimitive?.contentOrNull ?: "read"
        val frame = cap.captureFrame() ?: return ToolResult("ERROR: Could not capture screen frame.", null, null, null)
        val (bytes, w, h) = frame
        val blocks: List<OcrBlock> = ocrEngine.extractBlocks(bytes, w, h)
        val formatted = MlKitOcrEngine.formatForPrompt(blocks, w, h)
        return ToolResult("FloatingVision($intent, ${w}x${h}):\n$formatted", null, null, null)
    }
}
