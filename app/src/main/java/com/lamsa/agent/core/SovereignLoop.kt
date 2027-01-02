package com.lamsa.agent.core

import com.lamsa.agent.i18n.tr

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
    "read",
    "read_file",
    "view",
    "list",
    "list_dir",
    "ls",
    "glob",
    "grep",
    "code_glob",
    "code_grep_ast",
    "code_outline",
    "code_web_fetch_markdown",
    "webfetch",
    "search_workspace",
    "web_search",
    "websearch",
    "deep_research",
    "analyze_game",
    "list_workspace_files",
    "summarize_folder",
    "find_media_files",
    "inspect_archive",
    "summarize_device_context",
    "delegate_task",
    "task",
    "question",
    "clarify",
    "memory",
    "session_search",
    "mem_search",
    "mem_timeline",
    "mem_get",
    "mem_summary",
    "last30days",
    "skill",
    "youtube_inspect",
    "social_inspect",
)

enum class ToolRiskLevel {
    READ_ONLY,
    MUTATING_REVERSIBLE,
    HIGH,
}

enum class ToolPermission { ALLOW, DENY, ASK }

private val PLAN_DENIED_TOOL_NAMES = setOf(
    "write", "write_file", "edit", "edit_file", "apply_patch", "todowrite", "code_todo_tracker",
    "create_document", "write_folder_summary", "run_command", "terminal", "terminal_run", "bash",
    "zip_extract", "phone_control", "workspace_write", "workspace_create_project", "git_commit",
    "download_media", "download_url", "clipboard_write", "shizuku_exec",
)

fun toolPermission(
    toolName: String,
    mode: SovereignExecutionMode,
    arguments: Map<String, String> = emptyMap(),
): ToolPermission {
    val name = toolName.trim().lowercase()
    if (mode == SovereignExecutionMode.PLAN && name in PLAN_DENIED_TOOL_NAMES) return ToolPermission.DENY
    if (mode == SovereignExecutionMode.PLAN && name == "memory" &&
        (arguments["action"] ?: "read").trim().lowercase() !in setOf("read", "list")
    ) return ToolPermission.DENY
    if (name in setOf("send_payment", "send_sms", "delete_file", "trash_files", "shizuku_exec")) return ToolPermission.ASK
    return ToolPermission.ALLOW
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
    val browseOutputs: List<String> = emptyList(),
    val sourceLinks: List<String> = emptyList(),
    val runEvents: List<RunEvent> = emptyList(),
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
    val runEvent: RunEvent? = null,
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
) {
    val events: List<RunEvent> get() = closeRunEvents(trace.mapNotNull { it.runEvent })
}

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

data class SovereignSubagentResult(
    val output: String,
    val success: Boolean,
    val events: List<RunEvent> = emptyList(),
)

fun interface SovereignSubagentRunner {
    suspend fun run(task: String, mode: SovereignExecutionMode): SovereignSubagentResult
}

val SOVEREIGN_SUBAGENT_TOOL_NAMES = setOf("delegate_task", "subagent", "task")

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
    private val maxSteps: Int = 12,
    private val maxDoomPivots: Int = 2,
    private val maxToolOutputChars: Int = 2_400,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val capabilityEnforcer: com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer? = null,
    private val subagentRunner: SovereignSubagentRunner? = null,
) {
    suspend fun run(
        goal: String,
        mode: SovereignExecutionMode = SovereignExecutionMode.FLOW,
        onTraceEvent: ((LoopTraceEvent) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
        onRunEvent: ((RunEvent) -> Unit)? = null,
    ): SovereignLoopResult {
        doomLoopDetector.reset()
        val history = mutableListOf<SovereignToolOutput>()
        val hints = mutableListOf<String>()
        val checkpoints = mutableListOf<String>()
        val trace = mutableListOf<LoopTraceEvent>()
        if (mode == SovereignExecutionMode.PLAN) hints.add(PLAN_MODE_HINT)
        var doomPivotCount = 0
        var previousCallSignature: String? = null
        var previousCallFailed = false
        var searchRounds = 0
        var pageFetches = 0

        fun emitTrace(
            step: Int,
            phase: String,
            detail: String,
            kind: RunEventKind = when (phase) {
                "thought" -> RunEventKind.REASON
                "browse" -> RunEventKind.BROWSE
                else -> RunEventKind.TASK
            },
            title: String = runEventTitle(kind),
            subtitle: String? = detail,
            status: RunEventStatus = when (phase) {
                "tool_running" -> RunEventStatus.RUNNING
                "failed", "blocked", "doom_loop", "cancelled" -> RunEventStatus.FAILED
                else -> RunEventStatus.OK
            },
            output: String? = if (phase == "tool_running") null else detail,
            links: List<String> = emptyList(),
            id: String? = null,
            request: String? = null,
        ) {
            val timestamp = clock()
            val runEvent = RunEvent(
                id = id ?: "$step-$phase-${trace.size}",
                kind = kind,
                title = title,
                subtitle = subtitle,
                status = status,
                output = output,
                domains = runEventDomains(links),
                links = links,
                timestampMs = timestamp,
                step = step,
                phase = phase,
                request = request,
            )
            val event = LoopTraceEvent(step, phase, detail, timestamp, runEvent)
            trace.add(event)
            onTraceEvent?.invoke(event)
            onRunEvent?.invoke(runEvent)
        }

        fun emitToolEvent(
            step: Int,
            call: SovereignToolCall,
            phase: String,
            status: RunEventStatus,
            output: String?,
            sourceLinks: List<String> = emptyList(),
        ) {
            val kind = runEventKindForTool(call.toolName)
            emitTrace(
                step = step,
                phase = phase,
                detail = if (phase == "tool_running") call.toolName else "${call.toolName}: ${output.orEmpty().take(160)}",
                kind = kind,
                title = runEventTitle(kind, call.toolName),
                subtitle = runEventSubtitle(call.toolName, call.arguments),
                status = status,
                output = output,
                links = sourceLinks.ifEmpty { runEventLinks(runEventSubtitle(call.toolName, call.arguments)) },
                id = "$step-${call.toolName}",
                request = runEventSubtitle(call.toolName, call.arguments),
            )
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
            val decision = try {
                planner.nextTurn(goal, history.toList(), hints.toList(), step)
            } catch (t: kotlinx.coroutines.CancellationException) {
                val message = "Task cancelled by the user."
                emitTrace(step, "cancelled", message, status = RunEventStatus.FAILED, output = message)
                return SovereignLoopResult(
                    stopReason = LoopStopReason.CANCELLED,
                    finalMessage = message,
                    stepsExecuted = step,
                    checkpointIds = checkpoints.toList(),
                    trace = trace.toList(),
                )
            } catch (t: Throwable) {
                val message = "Model call failed (${t::class.simpleName ?: "error"}): ${t.message ?: "unknown error"}"
                emitTrace(
                    step = step,
                    phase = "failed",
                    detail = message,
                    kind = RunEventKind.TASK,
                    title = tr("Task failed", "فشلت المهمة"),
                    status = RunEventStatus.FAILED,
                    output = message,
                )
                return SovereignLoopResult(
                    stopReason = LoopStopReason.FAILED,
                    finalMessage = message,
                    stepsExecuted = step,
                    checkpointIds = checkpoints.toList(),
                    trace = trace.toList(),
                )
            }

            when (decision) {
                is ModelTurnDecision.FinalAnswer -> {
                    if (decision.message.isBlank()) {
                        val message = "The model returned no output; task not marked complete."
                        emitTrace(
                            step = step,
                            phase = "failed",
                            detail = message,
                            kind = RunEventKind.TASK,
                            title = tr("Task failed", "فشلت المهمة"),
                            subtitle = null,
                            status = RunEventStatus.FAILED,
                            output = message,
                        )
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.FAILED,
                            finalMessage = "The model returned no output. Please retry.",
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    }
                    if (decision.thought.isNotBlank()) {
                        emitTrace(
                            step = step,
                            phase = "thought",
                            detail = decision.thought,
                            kind = RunEventKind.REASON,
                            title = runEventTitle(RunEventKind.REASON),
                            subtitle = null,
                            status = RunEventStatus.OK,
                            output = decision.thought,
                        )
                    }
                    emitTrace(
                        step = step,
                        phase = "complete",
                        detail = decision.message.take(160),
                        kind = RunEventKind.TASK,
                        title = runEventTitle(RunEventKind.TASK, "finish"),
                        subtitle = null,
                        status = RunEventStatus.OK,
                        output = decision.message,
                    )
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
                        emitTrace(
                            step = step,
                            phase = "thought",
                            detail = decision.thought,
                            kind = RunEventKind.REASON,
                            title = runEventTitle(RunEventKind.REASON),
                            subtitle = null,
                            status = RunEventStatus.OK,
                            output = decision.thought,
                        )
                    }

                    if (call.toolName.trim().lowercase() in setOf("question", "clarify")) {
                        val question = call.arguments["question"] ?: call.arguments["query"]
                            ?: "What would you like me to clarify?"
                        val message = "QUESTION: $question"
                        emitToolEvent(step, call, "question", RunEventStatus.OK, message)
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.USER_DENIED,
                            finalMessage = message,
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    }

                    val permission = toolPermission(call.toolName, mode, call.arguments)
                    val planAllowed = call.toolName in PLAN_READ_ONLY_TOOL_NAMES ||
                        call.toolName in ToolExecutor.PLAN_READ_ONLY ||
                        (call.toolName.startsWith("mcp__") && ToolExecutor.planAllows(call.toolName))
                    if (
                        permission == ToolPermission.DENY ||
                        (mode == SovereignExecutionMode.PLAN &&
                            (call.riskLevel != ToolRiskLevel.READ_ONLY || !planAllowed))
                    ) {
                        val blocked = SovereignToolOutput(
                            toolName = call.toolName,
                            success = false,
                            output = "BLOCKED: plan mode is read-only — switch to Build to run this action.",
                        )
                        history.add(blocked)
                        emitToolEvent(step, call, "blocked", RunEventStatus.FAILED, blocked.output)
                        continue
                    }

                    val normalizedArgs = normalizeArgs(call.arguments)
                    val doomVerdict = doomLoopDetector.recordAndEvaluate(call.toolName, normalizedArgs)
                    if (doomVerdict.blocked) {
                        doomPivotCount++
                        val hint = doomVerdict.pivotHint
                            ?: "Repeated identical call to ${call.toolName} blocked; choose another strategy."
                        hints.add(hint)
                        emitToolEvent(step, call, "doom_loop", RunEventStatus.FAILED, hint)
                        if (doomPivotCount > maxDoomPivots) {
                            return SovereignLoopResult(
                                stopReason = LoopStopReason.DOOM_LOOP_HALTED,
                                finalMessage = hint,
                                stepsExecuted = step,
                                checkpointIds = checkpoints.toList(),
                                trace = trace.toList(),
                            )
                        }
                        continue
                    }

                    val normalizedTool = call.toolName.trim().lowercase()
                    val isSearch = normalizedTool in setOf("web_search", "websearch", "deep_research", "last30days")
                    val isPageFetch = normalizedTool in setOf("webfetch", "web_fetch", "code_web_fetch_markdown", "browse", "browser")
                    val budgetMessage = when {
                        isSearch && searchRounds >= 2 -> "Stopped after two search rounds. Finish with the verified results or ask for a narrower query."
                        isPageFetch && pageFetches >= 5 -> "Stopped after five page fetches. Finish with the verified results or ask for a specific page."
                        else -> null
                    }
                    if (budgetMessage != null) {
                        val blocked = SovereignToolOutput(toolName = call.toolName, success = false, output = budgetMessage)
                        history.add(blocked)
                        emitToolEvent(step, call, "doom_loop", RunEventStatus.FAILED, budgetMessage)
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.DOOM_LOOP_HALTED,
                            finalMessage = budgetMessage,
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    }
                    if (isSearch) searchRounds++
                    if (isPageFetch) pageFetches++

                    if (permission == ToolPermission.ASK || requiresApproval(call.riskLevel, mode)) {
                        val approved = approvalGate.requestApproval(call, mode)
                        val approvalText = "$call.toolName (${call.riskLevel}) -> ${if (approved) "approved" else "denied"}"
                        emitToolEvent(
                            step,
                            call,
                            "approval",
                            if (approved) RunEventStatus.OK else RunEventStatus.FAILED,
                            approvalText,
                        )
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
                            emitToolEvent(step, call, "checkpoint", RunEventStatus.OK, cpId)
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
                        emitToolEvent(step, call, "blocked", RunEventStatus.FAILED, denied.output)
                        continue
                    }

                    emitToolEvent(step, call, "tool_running", RunEventStatus.RUNNING, null)
                    val rawResult = try {
                        if (call.toolName in SOVEREIGN_SUBAGENT_TOOL_NAMES && subagentRunner != null) {
                        try {
                            val task = call.arguments["task"] ?: call.arguments["query"] ?: goal
                            val subagentResult = subagentRunner.run(task, mode)
                            val childEvents = subagentResult.events.mapIndexed { index, event ->
                                event.copy(
                                    id = "subagent-$step-$index-${event.id}",
                                    step = step,
                                    phase = "subagent_${event.phase}",
                                )
                            }
                            childEvents.forEach { event ->
                                val legacy = LoopTraceEvent(
                                    step = step,
                                    phase = event.phase,
                                    detail = event.title,
                                    timestampMs = event.timestampMs,
                                    runEvent = event,
                                )
                                trace.add(legacy)
                                onTraceEvent?.invoke(legacy)
                                onRunEvent?.invoke(event)
                            }
                            val output = subagentResult.output.ifBlank {
                                if (subagentResult.success) "Subagent returned no output." else "Subagent failed without an error message."
                            }
                            val browseEvents = childEvents.filter { it.kind == RunEventKind.BROWSE }
                            SovereignToolOutput(
                                toolName = call.toolName,
                                success = subagentResult.success && subagentResult.output.isNotBlank(),
                                output = output,
                                browseEvents = browseEvents.map { it.subtitle ?: it.title },
                                browseOutputs = browseEvents.map { it.output.orEmpty() },
                            )
                        } catch (t: kotlinx.coroutines.CancellationException) {
                            throw t
                        } catch (t: Throwable) {
                            SovereignToolOutput(
                                toolName = call.toolName,
                                success = false,
                                output = "Subagent error: ${t.message ?: t::class.simpleName}",
                            )
                        }
                        } else {
                            dispatcher.execute(call)
                        }
                    } catch (t: kotlinx.coroutines.CancellationException) {
                        val message = "Tool execution was cancelled: ${call.toolName}"
                        emitToolEvent(step, call, "cancelled", RunEventStatus.FAILED, message)
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.CANCELLED,
                            finalMessage = message,
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    } catch (t: Throwable) {
                        SovereignToolOutput(
                            toolName = call.toolName,
                            success = false,
                            output = "Tool error (${call.toolName}) (${t::class.simpleName ?: "error"}): ${t.message ?: "unknown error"}",
                        )
                    }
                    rawResult.runEvents.forEach { event ->
                        val positioned = event.copy(
                            id = "$step-${event.id}",
                            step = step,
                            phase = event.phase.ifBlank { "source" },
                        )
                        val legacy = LoopTraceEvent(
                            step = step,
                            phase = positioned.phase,
                            detail = positioned.title,
                            timestampMs = positioned.timestampMs,
                            runEvent = positioned,
                        )
                        trace.add(legacy)
                        onTraceEvent?.invoke(legacy)
                        onRunEvent?.invoke(positioned)
                    }
                    val browseEventsToEmit = if (call.toolName in SOVEREIGN_SUBAGENT_TOOL_NAMES) emptyList() else rawResult.browseEvents
                    browseEventsToEmit.forEachIndexed { index, query ->
                        val browseOutput = rawResult.browseOutputs.getOrNull(index) ?: rawResult.output
                        val browseFailed = browseOutput.isBlank() || browseOutput.startsWith("ERROR:", ignoreCase = true) ||
                            browseOutput.startsWith("Web search HTTP", ignoreCase = true)
                        val browseLinks = rawResult.sourceLinks.getOrNull(index)?.let(::listOf)
                            ?: listOf(query).filter { it.startsWith("http://") || it.startsWith("https://") }
                        emitTrace(
                            step = step,
                            phase = "browse",
                            detail = query,
                            kind = RunEventKind.BROWSE,
                            title = runEventTitle(RunEventKind.BROWSE),
                            subtitle = query,
                            status = if (browseFailed) RunEventStatus.FAILED else RunEventStatus.OK,
                            output = browseOutput.ifBlank { "No page text returned." },
                            links = browseLinks,
                            id = "$step-browse-$index",
                        )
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
                    val actualOutput = rawResult.output.ifBlank {
                        if (rawResult.success) "No output returned." else "Tool failed without an error message."
                    }
                    emitTrace(
                        step = step,
                        phase = "tool",
                        detail = "${call.toolName}$terminalResult",
                        kind = runEventKindForTool(call.toolName),
                        title = runEventTitle(runEventKindForTool(call.toolName), call.toolName),
                        subtitle = runEventSubtitle(call.toolName, call.arguments),
                        status = runEventStatus(rawResult.success, rawResult.output),
                        output = actualOutput,
                        links = rawResult.sourceLinks.ifEmpty {
                            runEventLinks(runEventSubtitle(call.toolName, call.arguments))
                        },
                        id = "$step-${call.toolName}",
                        request = runEventSubtitle(call.toolName, call.arguments),
                    )
                    val callSignature = "${call.toolName.trim().lowercase()}::$normalizedArgs"
                    val repeatedFailure = previousCallFailed && previousCallSignature == callSignature
                    previousCallSignature = callSignature
                    previousCallFailed = !rawResult.success
                    if (repeatedFailure) {
                        val message = "Stopped after two consecutive failures of '${call.toolName}' with identical arguments.\n$actualOutput"
                        emitToolEvent(step, call, "doom_loop", RunEventStatus.FAILED, message, rawResult.sourceLinks)
                        return SovereignLoopResult(
                            stopReason = LoopStopReason.DOOM_LOOP_HALTED,
                            finalMessage = message,
                            stepsExecuted = step,
                            checkpointIds = checkpoints.toList(),
                            trace = trace.toList(),
                        )
                    }
                }
            }
        }

        val limitMessage = "Reached step limit ($maxSteps) before completing the task."
        emitTrace(
            step = maxSteps,
            phase = "failed",
            detail = limitMessage,
            kind = RunEventKind.TASK,
            title = tr("Task failed", "فشلت المهمة"),
            subtitle = null,
            status = RunEventStatus.FAILED,
            output = limitMessage,
        )
        return SovereignLoopResult(
            stopReason = LoopStopReason.MAX_STEPS_REACHED,
            finalMessage = limitMessage,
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
