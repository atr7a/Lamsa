package com.lamsa.agent.core

/**
 * Execution autonomy mode for [SovereignLoop].
 *
 * - [ASK]: Requests explicit user approval before any state-changing tool call.
 * - [FLOW]: Default smart autonomy — auto-executes read, search, edit, build, and test loops
 *   with pre-turn checkpoints, pausing only for [ToolRiskLevel.HIGH] actions.
 * - [SANDBOX]: Autonomous execution confined to an ephemeral/isolated sandbox.
 * - [PLAN]: Read-only inspection and research with all mutation tools blocked.
 */
enum class SovereignExecutionMode {
    ASK,
    FLOW,
    SANDBOX,
    PLAN,
}

const val PLAN_MODE_HINT = "PLAN MODE: inspect and search only; never edit, create, delete, or run commands."
val PLAN_READ_ONLY_TOOL_NAMES = setOf(
    "read_file",
    "search_workspace",
    "web_search",
    "deep_research",
    "analyze_game",
    "list_workspace_files",
    "summarize_folder",
    "find_media_files",
    "inspect_archive",
    "summarize_device_context",
)

enum class ToolRiskLevel {
    READ_ONLY,
    MUTATING_REVERSIBLE,
    HIGH,
}

data class SovereignToolCall(
    val toolName: String,
    val arguments: Map<String, String> = emptyMap(),
    val riskLevel: ToolRiskLevel = ToolRiskLevel.READ_ONLY,
    val rationale: String = "",
)

data class SovereignToolOutput(
    val toolName: String,
    val success: Boolean,
    val output: String,
    val browseEvents: List<String> = emptyList(),
    val compacted: Boolean = false,
    val stdout: String? = null,
    val stderr: String? = null,
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
)

sealed interface ModelTurnDecision {
    data class InvokeTool(
        val call: SovereignToolCall,
        val thought: String = "",
    ) : ModelTurnDecision

    data class FinalAnswer(
        val message: String,
        val thought: String = "",
    ) : ModelTurnDecision
}

data class LoopTraceEvent(
    val step: Int,
    val phase: String,
    val detail: String,
    val timestampMs: Long,
)

enum class LoopStopReason {
    COMPLETED,
    FAILED,
    MAX_STEPS_REACHED,
    DOOM_LOOP_HALTED,
    USER_DENIED,
    CANCELLED,
}

data class SovereignLoopResult(
    val stopReason: LoopStopReason,
    val finalMessage: String,
    val stepsExecuted: Int,
    val checkpointIds: List<String>,
    val trace: List<LoopTraceEvent>,
)

fun interface SovereignModelPlanner {
    suspend fun nextTurn(
        goal: String,
        history: List<SovereignToolOutput>,
        systemHints: List<String>,
        stepIndex: Int,
    ): ModelTurnDecision
}

fun interface SovereignToolDispatcher {
    suspend fun execute(call: SovereignToolCall): SovereignToolOutput
}

fun interface SovereignApprovalGate {
    suspend fun requestApproval(call: SovereignToolCall, mode: SovereignExecutionMode): Boolean
}

fun interface SovereignCheckpointHook {
    suspend fun createCheckpoint(label: String): String?
}

/**
 * Sovereign autonomous execution loop (Think -> Gate -> Checkpoint -> Tool -> Observe -> Compact).
 *
 * Built directly on Kotlin Coroutines with zero external orchestration lock-in. Integrates
 * [DoomLoopDetector] to prevent infinite identical tool calls and [DeepResearchOrchestrator]
 * to keep verbose tool outputs within the context budget.
 */
class SovereignLoop(
    private val planner: SovereignModelPlanner,
    private val dispatcher: SovereignToolDispatcher,
    private val approvalGate: SovereignApprovalGate = SovereignApprovalGate { _, _ -> false },
    private val checkpointHook: SovereignCheckpointHook = SovereignCheckpointHook { null },
    private val doomLoopDetector: DoomLoopDetector = DoomLoopDetector(maxConsecutiveRepeats = 2),
    private val maxSteps: Int = 16,
    private val maxDoomPivots: Int = 2,
    private val maxToolOutputChars: Int = 2_400,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val capabilityEnforcer: com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer? = null,
) {
    suspend fun run(
        goal: String,
        mode: SovereignExecutionMode = SovereignExecutionMode.FLOW,
        onTraceEvent: ((LoopTraceEvent) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): SovereignLoopResult {
        doomLoopDetector.reset()
        val history = mutableListOf<SovereignToolOutput>()
        val hints = mutableListOf<String>()
        val checkpoints = mutableListOf<String>()
        val trace = mutableListOf<LoopTraceEvent>()
        if (mode == SovereignExecutionMode.PLAN) hints.add(PLAN_MODE_HINT)
        var doomPivotCount = 0
        fun emitTrace(step: Int, phase: String, detail: String) {
            val event = LoopTraceEvent(step, phase, detail, clock())
            trace.add(event)
            onTraceEvent?.invoke(event)
        }

        for (step in 1..maxSteps) {
            if (isCancelled()) {
                emitTrace(step, "cancelled", "Task cancelled by the user.")
                return SovereignLoopResult(
                    stopReason = LoopStopReason.CANCELLED,
                    finalMessage = "The task was cancelled.",
                    stepsExecuted = step,
                    checkpointIds = checkpoints.toList(),
                    trace = trace.toList(),
                )
            }
            val decision = planner.nextTurn(goal, history.toList(), hints.toList(), step)

            when (decision) {
                is ModelTurnDecision.FinalAnswer -> {
                    if (decision.message.isBlank()) {
                        emitTrace(step, "failed", "The model returned no output; task not marked complete.")
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.FAILED,
                            finalMessage = "The model returned no output. Please retry.",
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    }
                    if (decision.thought.isNotBlank()) {
                        emitTrace(step, "thought", decision.thought)
                    }
                    emitTrace(step, "complete", decision.message.take(160))
                    return SovereignLoopResult(
                        stopReason = LoopStopReason.COMPLETED,
                        finalMessage = decision.message,
                        stepsExecuted = step,
                        checkpointIds = checkpoints.toList(),
                        trace = trace.toList(),
                    )
                }

                is ModelTurnDecision.InvokeTool -> {
                    val call = decision.call
                    if (decision.thought.isNotBlank()) {
                        emitTrace(step, "thought", decision.thought)
                    }

                    if (
                        mode == SovereignExecutionMode.PLAN &&
                        (call.riskLevel != ToolRiskLevel.READ_ONLY || call.toolName !in PLAN_READ_ONLY_TOOL_NAMES)
                    ) {
                        val blocked = SovereignToolOutput(
                            toolName = call.toolName,
                            success = false,
                            output = "BLOCKED: plan mode is read-only — switch to Build to run this action.",
                        )
                        history.add(blocked)
                        emitTrace(step, "blocked", "${call.toolName}: plan mode is read-only")
                        continue
                    }

                    val normalizedArgs = normalizeArgs(call.arguments)
                    val doomVerdict = doomLoopDetector.recordAndEvaluate(call.toolName, normalizedArgs)
                    if (doomVerdict.blocked) {
                        doomPivotCount++
                        val hint = doomVerdict.pivotHint
                            ?: "Repeated identical call to ${call.toolName} blocked; choose another strategy."
                        hints.add(hint)
                        emitTrace(step, "doom_loop", hint)
                        if (doomPivotCount > maxDoomPivots) {
                            return SovereignLoopResult(
                                stopReason = LoopStopReason.DOOM_LOOP_HALTED,
                                finalMessage = "Stopped after repeated identical calls to '${call.toolName}'.",
                                stepsExecuted = step,
                                checkpointIds = checkpoints.toList(),
                                trace = trace.toList(),
                            )
                        }
                        continue
                    }

                    if (requiresApproval(call.riskLevel, mode)) {
                        val approved = approvalGate.requestApproval(call, mode)
                        emitTrace(step, "approval", "${call.toolName} (${call.riskLevel}) -> ${if (approved) "approved" else "denied"}")
                        if (!approved) {
                            return SovereignLoopResult(
                                stopReason = LoopStopReason.USER_DENIED,
                                finalMessage = "Action '${call.toolName}' was cancelled by user policy.",
                                stepsExecuted = step,
                                checkpointIds = checkpoints.toList(),
                                trace = trace.toList(),
                            )
                        }
                    }

                    if (call.riskLevel != ToolRiskLevel.READ_ONLY) {
                        val cpId = checkpointHook.createCheckpoint("step-$step-${call.toolName}")
                        if (!cpId.isNullOrBlank()) {
                            checkpoints.add(cpId)
                            emitTrace(step, "checkpoint", cpId)
                        }
                    }

                    val gateVerdict = capabilityEnforcer?.checkTool(call.toolName)
                    if (gateVerdict is com.lamsa.agent.policy.CapabilityGateResult.Denied) {
                        val denied = SovereignToolOutput(
                            toolName = call.toolName,
                            success = false,
                            output = gateVerdict.reason,
                        )
                        history.add(denied)
                        emitTrace(step, "blocked", "${call.toolName}: ${gateVerdict.reason}")
                        continue
                    }

                    emitTrace(step, "tool_running", "${call.toolName}")
                    val rawResult = dispatcher.execute(call)
                    rawResult.browseEvents.forEach { query ->
                        emitTrace(step, "browse", query)
                    }
                    val compaction = DeepResearchOrchestrator.compactToolOutput(
                        raw = rawResult.output,
                        maxChars = maxToolOutputChars,
                    )
                    val wasCompacted = compaction.compactedText.length < rawResult.output.length
                    val stored = rawResult.copy(
                        output = compaction.compactedText,
                        compacted = wasCompacted,
                    )
                    history.add(stored)
                    val terminalResult = if (call.toolName == "run_command") {
                        val exit = stored.exitCode?.let { " exit=$it" }.orEmpty()
                        val duration = if (stored.durationMs > 0L) " duration=${stored.durationMs}ms" else ""
                        val outcome = if (stored.cancelled) "cancelled" else if (stored.timedOut) "timed_out" else "success=${stored.success}"
                        ": $outcome$exit$duration"
                    } else {
                        ": success=${stored.success}, chars=${stored.output.length}"
                    }
                    emitTrace(step, "tool", "${call.toolName}$terminalResult")
                }
            }
        }

        return SovereignLoopResult(
            stopReason = LoopStopReason.MAX_STEPS_REACHED,
            finalMessage = "Reached step limit ($maxSteps) before completing the task.",
            stepsExecuted = maxSteps,
            checkpointIds = checkpoints.toList(),
            trace = trace.toList(),
        )
    }

    internal fun requiresApproval(risk: ToolRiskLevel, mode: SovereignExecutionMode): Boolean = when (mode) {
        SovereignExecutionMode.ASK -> risk != ToolRiskLevel.READ_ONLY
        SovereignExecutionMode.FLOW -> risk == ToolRiskLevel.HIGH
        SovereignExecutionMode.SANDBOX -> false
        SovereignExecutionMode.PLAN -> false
    }

    private fun normalizeArgs(args: Map<String, String>): String =
        args.entries
            .sortedBy { it.key }
            .joinToString("&") { "${it.key.trim()}=${it.value.trim()}" }
}
