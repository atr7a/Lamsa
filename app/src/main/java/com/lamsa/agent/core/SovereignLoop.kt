package com.lamsa.agent.core

import com.lamsa.agent.models.RuntimeModelFallback

/**
 * Pocket OS Sovereign Execution Loop supporting FLOW (autonomous) and ASK (confirm-before-write)
 * modes, integrated with Doom-loop detection, automatic 429 model fallback, context compaction,
 * and mandatory confirmation gates for financial/destructive/credential/security actions.
 */
enum class AgentExecutionMode { FLOW, ASK }

data class LoopStepRequest(
    val toolName: String,
    val normalizedArgs: String,
    val isWriteOrMutation: Boolean = false,
    val isSensitiveSecurityOrFinancial: Boolean = false,
)

data class LoopStepDecision(
    val allowed: Boolean,
    val requiresUserConfirmation: Boolean,
    val reason: String,
    val pivotHint: String? = null,
)

class SovereignLoop(
    var mode: AgentExecutionMode = AgentExecutionMode.FLOW,
    val orchestrator: AdkOrchestrator = AdkOrchestrator(),
) {
    private var stepCount = 0
    private val maxStepsPerRun = 40

    fun evaluateNextStep(request: LoopStepRequest): LoopStepDecision {
        if (stepCount >= maxStepsPerRun) {
            return LoopStepDecision(
                allowed = false,
                requiresUserConfirmation = true,
                reason = "Step budget reached ($maxStepsPerRun). Confirm to continue.",
            )
        }

        // Security/financial/destructive confirmation is ALWAYS enforced in both FLOW and ASK modes.
        if (request.isSensitiveSecurityOrFinancial) {
            return LoopStepDecision(
                allowed = false,
                requiresUserConfirmation = true,
                reason = "Sensitive action (${request.toolName}) requires explicit user confirmation.",
            )
        }

        val doom = orchestrator.beforeToolCall("lamsa_executor", request.toolName, request.normalizedArgs)
        if (doom.blocked) {
            return LoopStepDecision(
                allowed = false,
                requiresUserConfirmation = false,
                reason = "Blocked by DoomLoopDetector after ${doom.repeatCount} identical calls.",
                pivotHint = doom.pivotHint,
            )
        }

        if (mode == AgentExecutionMode.ASK && request.isWriteOrMutation) {
            return LoopStepDecision(
                allowed = false,
                requiresUserConfirmation = true,
                reason = "ASK mode requires user approval before executing write tool '${request.toolName}'.",
            )
        }

        stepCount++
        return LoopStepDecision(
            allowed = true,
            requiresUserConfirmation = false,
            reason = "Approved in ${mode.name} mode (step $stepCount).",
        )
    }

    fun handleModelError(failedModelId: String, httpCode: Int): String =
        orchestrator.onModelError("lamsa_executor", failedModelId, httpCode)

    fun compactOutput(raw: String): String =
        orchestrator.compactContextIfNeeded("lamsa_executor", raw)

    fun resetRun() {
        stepCount = 0
        orchestrator.doomLoopDetector.reset()
    }
}
