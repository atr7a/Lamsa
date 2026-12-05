package com.lamsa.agent.core

import com.lamsa.agent.models.RuntimeModelFallback

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class LamsaTool(val name: String, val description: String)

@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class LamsaParam(val description: String)

/**
 * ADK-compatible hierarchical agent definition with isolated sub-agent context,
 * beforeToolCall (DoomLoopDetector), onError (RuntimeModelFallback), and
 * automatic context compaction (DeepResearchOrchestrator).
 */
data class LamsaAgentSpec(
    val name: String,
    val role: String,
    val preferredModel: String,
    val instruction: String,
    val toolNames: List<String> = emptyList(),
    val subAgents: List<LamsaAgentSpec> = emptyList(),
)

data class OrchestrationEvent(
    val agentName: String,
    val phase: String,
    val detail: String,
)

class AdkOrchestrator(
    val rootAgent: LamsaAgentSpec = defaultRootAgent(),
    val doomLoopDetector: DoomLoopDetector = DoomLoopDetector(maxConsecutiveRepeats = 2),
    val modelFallback: RuntimeModelFallback = RuntimeModelFallback(),
    private val maxContextChars: Int = 2_400,
) {
    private val events = mutableListOf<OrchestrationEvent>()

    fun beforeToolCall(agentName: String, toolName: String, normalizedArgs: String): DoomLoopDetector.Verdict {
        val verdict = doomLoopDetector.recordAndEvaluate(toolName, normalizedArgs)
        if (verdict.blocked) {
            events.add(OrchestrationEvent(agentName, "doom_loop_blocked", verdict.pivotHint.orEmpty()))
        } else {
            events.add(OrchestrationEvent(agentName, "tool_call", "$toolName($normalizedArgs)"))
        }
        return verdict
    }

    fun onModelError(agentName: String, failedModelId: String, httpCode: Int): String {
        modelFallback.recordFailure(failedModelId, httpCode)
        val nextModel = modelFallback.selectActiveModel(failedModelId)
        events.add(OrchestrationEvent(agentName, "model_fallback", "$failedModelId ($httpCode) -> $nextModel"))
        return nextModel
    }

    fun compactContextIfNeeded(agentName: String, rawContext: String): String {
        if (rawContext.length <= maxContextChars) return rawContext
        val compacted = DeepResearchOrchestrator.compactToolOutput(rawContext, maxContextChars)
        events.add(
            OrchestrationEvent(
                agentName,
                "context_compacted",
                "${compacted.originalChars} -> ${compacted.compactedText.length} chars",
            ),
        )
        return compacted.compactedText
    }

    fun routeSubAgent(taskDescription: String): LamsaAgentSpec {
        val lower = taskDescription.lowercase()
        val chosen = when {
            lower.contains("plan") || lower.contains("خطط") || lower.contains("قسّم") ->
                rootAgent.subAgents.firstOrNull { it.name == "lamsa_planner" }
            lower.contains("verify") || lower.contains("review") || lower.contains("تحقق") || lower.contains("راجع") ->
                rootAgent.subAgents.firstOrNull { it.name == "lamsa_critic" }
            else ->
                rootAgent.subAgents.firstOrNull { it.name == "lamsa_executor" }
        } ?: rootAgent
        events.add(OrchestrationEvent(rootAgent.name, "delegate", "${chosen.name} (${chosen.role})"))
        return chosen
    }

    fun auditTrail(): List<OrchestrationEvent> = events.toList()

    companion object {
        fun defaultRootAgent(): LamsaAgentSpec {
            val planner = LamsaAgentSpec(
                name = "lamsa_planner",
                role = "Planner",
                preferredModel = "nvidia/nemotron-3.5-super-vl:free",
                instruction = "Break complex user goals into clear, minimal, verifiable steps with fallback options.",
                toolNames = listOf("read_file", "list_files", "search_code", "device_context"),
            )
            val executor = LamsaAgentSpec(
                name = "lamsa_executor",
                role = "Executor",
                preferredModel = "google/gemma-4-31b-it:free",
                instruction = "Execute each step directly using authorized native tools, AppFunctions, or MCP tools. Never bypass OS security or skip confirmation on financial/destructive/credential actions.",
                toolNames = listOf("read_file", "edit_file", "list_files", "search_code", "lan_http", "direct_intent", "shizuku_power", "mcp_call"),
            )
            val critic = LamsaAgentSpec(
                name = "lamsa_critic",
                role = "VerifierCritic",
                preferredModel = "google/gemma-4-26b-a4b-it:free",
                instruction = "Verify outputs against the user goal, detect incomplete steps, and ensure safety boundaries were respected.",
                toolNames = listOf("read_file", "search_code"),
            )
            return LamsaAgentSpec(
                name = "lamsa_root",
                role = "RootOrchestrator",
                preferredModel = "nvidia/nemotron-3.5-super-vl:free",
                instruction = "You are the Lamsa Root Orchestrator. Analyze the user goal, load relevant SKILL.md instructions, delegate specialized work to Planner/Executor/Critic sub-agents, and synthesize verified results.",
                subAgents = listOf(planner, executor, critic),
            )
        }
    }
}
