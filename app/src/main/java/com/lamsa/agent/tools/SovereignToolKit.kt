package com.lamsa.agent.tools

import com.lamsa.agent.core.ExecutionDecisionRouter
import com.lamsa.agent.core.ExecutionPath
import com.lamsa.agent.core.TaskLedger
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.overlay.FloatingAgentHudController
import com.lamsa.agent.policy.ToolCapability
import kotlinx.serialization.json.JsonObject

/**
 * Unified registry and runtime dispatcher for Lamsa's first-party native Kotlin tools.
 * Combines Direct-First routing ([ExecutionDecisionRouter]), [TaskLedger] step recording,
 * and [FloatingAgentHudController] live status badges behind user-controlled [ToolCapability] switches.
 */
class SovereignToolKit(
    val modules: List<ToolModule>,
    private val hud: FloatingAgentHudController? = null,
    private val ledger: TaskLedger? = null,
) {
    val allSpecs: List<ToolSpec> get() = modules.flatMap { it.specs }

    /** Dynamic Tool Filtering: returns only the tool specs relevant to [userRequest]. */
    fun filterSpecsForRequest(userRequest: String): List<ToolSpec> {
        val specs = allSpecs
        val decision = ExecutionDecisionRouter.route(userRequest, specs.map { it.name })
        val preferred = decision.selectedTools.toSet()
        val matched = specs.filter { it.name in preferred }
        return if (matched.isNotEmpty()) matched else specs
    }

    fun handles(toolName: String): Boolean = modules.any { it.handles(toolName) }

    suspend fun dispatch(
        toolName: String,
        args: JsonObject,
        context: ToolContext,
        path: ExecutionPath = ExecutionPath.DIRECT_INTERNAL,
    ): ToolResult {
        val module = modules.firstOrNull { it.handles(toolName) }
            ?: return ToolResult("ERROR: unknown sovereign tool $toolName", null, null, null)
        hud?.awaitIfPaused()
        hud?.showStep(path, toolName)
        val startMs = System.currentTimeMillis()
        val result = module.run(toolName, args, context)
        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        val ok = !result.output.startsWith("ERROR:") && !result.output.startsWith("BLOCKED:")
        ledger?.recordStep(toolName, path, result.output.take(160), ok, elapsedMs)
        return result
    }

    companion object {
        fun capabilityMap(enabled: Map<ToolCapability, Boolean> = emptyMap()): (ToolCapability) -> Boolean = { cap ->
            enabled[cap] ?: true
        }
    }
}
