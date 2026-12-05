package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class DeviceContextSnapshot(
    val batteryPercent: Int,
    val charging: Boolean,
    val freeStorageMb: Long,
    val totalStorageMb: Long,
    val brightnessPercent: Int,
    val dndEnabled: Boolean,
    val topUsedApps: List<Pair<String, Long>> = emptyList(),
)

interface DeviceControlBridge {
    fun snapshot(): DeviceContextSnapshot
    fun setBrightness(percent: Int): Result<String>
    fun setDnd(enabled: Boolean): Result<String>
    fun setFlashlight(on: Boolean): Result<String>
    fun setVolume(stream: String, percent: Int): Result<String>
}

/**
 * First-party device hardware control & system context tool (brightness, DND, flashlight, audio,
 * storage, battery, and UsageStats).
 */
class DeviceAndContextTool(
    private val bridge: DeviceControlBridge?,
    private val enabledProvider: () -> Boolean = { true },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "device_context_control",
            description = "Read device status (battery, storage, brightness, DND, top app usage) or directly adjust brightness, DND, flashlight, or volume in 1 step.",
            parameters = schema(
                required = listOf("action"),
                props = mapOf(
                    "action" to prop("string", "status | brightness | dnd | flashlight | volume"),
                    "percent" to prop("integer", "Percentage 0..100 for brightness or volume"),
                    "enabled" to prop("boolean", "Boolean toggle for dnd or flashlight"),
                    "stream" to prop("string", "Audio stream for volume: media | ring | alarm (default media)"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Device & Context capability is disabled in Lamsa Settings.", null, null, null)
        }
        val b = bridge ?: return ToolResult("ERROR: Device control bridge unavailable.", null, null, null)
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.lowercase()
            ?: return ToolResult("ERROR: action is required", null, null, null)
        return when (action) {
            "status" -> {
                val s = b.snapshot()
                val usage = if (s.topUsedApps.isEmpty()) "none" else s.topUsedApps.joinToString(", ") { "${it.first}:${it.second}m" }
                val out = "Battery: ${s.batteryPercent}% (charging=${s.charging})\n" +
                    "Storage: ${s.freeStorageMb}MB free / ${s.totalStorageMb}MB total\n" +
                    "Brightness: ${s.brightnessPercent}% | DND: ${s.dndEnabled}\n" +
                    "Top apps: $usage"
                ToolResult(out, null, null, null)
            }
            "brightness" -> {
                val pct = (args["percent"]?.jsonPrimitive?.intOrNull ?: return ToolResult("ERROR: percent required", null, null, null)).coerceIn(0, 100)
                b.setBrightness(pct).fold(
                    onSuccess = { ToolResult("OK: $it", null, null, null) },
                    onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
                )
            }
            "dnd" -> {
                val on = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: return ToolResult("ERROR: enabled required", null, null, null)
                b.setDnd(on).fold(
                    onSuccess = { ToolResult("OK: $it", null, null, null) },
                    onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
                )
            }
            "flashlight" -> {
                val on = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: return ToolResult("ERROR: enabled required", null, null, null)
                b.setFlashlight(on).fold(
                    onSuccess = { ToolResult("OK: $it", null, null, null) },
                    onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
                )
            }
            "volume" -> {
                val pct = (args["percent"]?.jsonPrimitive?.intOrNull ?: return ToolResult("ERROR: percent required", null, null, null)).coerceIn(0, 100)
                val stream = args["stream"]?.jsonPrimitive?.contentOrNull ?: "media"
                b.setVolume(stream, pct).fold(
                    onSuccess = { ToolResult("OK: $it", null, null, null) },
                    onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
                )
            }
            else -> ToolResult("ERROR: unknown action $action", null, null, null)
        }
    }
}
