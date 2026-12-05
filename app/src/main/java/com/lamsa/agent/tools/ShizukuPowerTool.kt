package com.lamsa.agent.tools

import com.lamsa.agent.control.ShizukuBackend
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * First-party optional Shizuku power tool (no Root, no Termux).
 */
class ShizukuPowerTool(
    private val backend: ShizukuBackend,
) : ToolModule {
    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "shizuku_exec",
            description = "Run an allowlisted Android shell command via optional Shizuku (input tap/swipe, dumpsys, pm, settings) when enabled in Lamsa Settings.",
            parameters = schema(
                required = listOf("command"),
                props = mapOf("command" to prop("string", "Allowlisted command such as 'input tap 540 1200' or 'dumpsys battery'")),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val cmd = args["command"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult("ERROR: command is required", null, null, null)
        return backend.runAllowedCommand(cmd).fold(
            onSuccess = { ToolResult("OK: $it", null, null, null) },
            onFailure = { ToolResult("BLOCKED: ${it.message}", null, null, null) },
        )
    }
}
