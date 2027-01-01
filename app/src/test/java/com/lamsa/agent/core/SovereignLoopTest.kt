package com.lamsa.agent.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SovereignLoopTest {

    @Test
    fun flowModeAutoExecutesReversibleToolsWithCheckpointsAndCompaction() = runBlocking {
        var dispatched = 0
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, history, _, step ->
                when (step) {
                    1 -> ModelTurnDecision.InvokeTool(
                        call = SovereignToolCall(
                            toolName = "edit_file",
                            arguments = mapOf("path" to "Main.kt"),
                            riskLevel = ToolRiskLevel.MUTATING_REVERSIBLE,
                        ),
                        thought = "Patch Main.kt",
                    )
                    else -> {
                        assertEquals(1, history.size)
                        assertTrue(history.first().compacted)
                        ModelTurnDecision.FinalAnswer("Patched and verified.")
                    }
                }
            },
            dispatcher = SovereignToolDispatcher { call ->
                dispatched++
                val verbose = (1..200).joinToString("\n") { "Log line $it with verbose build output" }
                SovereignToolOutput(call.toolName, success = true, output = verbose)
            },
            approvalGate = SovereignApprovalGate { _, _ ->
                error("FLOW mode must not prompt for MUTATING_REVERSIBLE tools")
            },
            checkpointHook = SovereignCheckpointHook { label -> "cp-$label" },
            maxToolOutputChars = 400,
        )

        val result = loop.run("Update Main.kt", SovereignExecutionMode.FLOW)
        assertEquals(LoopStopReason.COMPLETED, result.stopReason)
        assertEquals(1, dispatched)
        assertEquals(listOf("cp-step-1-edit_file"), result.checkpointIds)
    }

    @Test
    fun askModeBlocksMutatingToolWhenUserDenies() = runBlocking {
        var approvalAsked = false
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ ->
                ModelTurnDecision.InvokeTool(
                    SovereignToolCall(
                        toolName = "write_file",
                        arguments = mapOf("path" to "README.md"),
                        riskLevel = ToolRiskLevel.MUTATING_REVERSIBLE,
                    ),
                )
            },
            dispatcher = SovereignToolDispatcher { error("Should not dispatch when denied") },
            approvalGate = SovereignApprovalGate { _, _ ->
                approvalAsked = true
                false
            },
        )

        val result = loop.run("Modify README", SovereignExecutionMode.ASK)
        assertTrue(approvalAsked)
        assertEquals(LoopStopReason.USER_DENIED, result.stopReason)
    }

    @Test
    fun flowModePausesForHighRiskActions() = runBlocking {
        var prompted = false
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ ->
                ModelTurnDecision.InvokeTool(
                    SovereignToolCall(
                        toolName = "send_payment",
                        arguments = mapOf("amount" to "50"),
                        riskLevel = ToolRiskLevel.HIGH,
                    ),
                )
            },
            dispatcher = SovereignToolDispatcher { error("High-risk tool must not run if denied") },
            approvalGate = SovereignApprovalGate { _, _ ->
                prompted = true
                false
            },
        )

        val result = loop.run("Pay invoice", SovereignExecutionMode.FLOW)
        assertTrue(prompted)
        assertEquals(LoopStopReason.USER_DENIED, result.stopReason)
    }

    @Test
    fun doomLoopDetectorInjectsPivotHintAndHaltsInfiniteRepeats() = runBlocking {
        var observedHint = false
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, hints, _ ->
                if (hints.isNotEmpty()) observedHint = true
                ModelTurnDecision.InvokeTool(
                    SovereignToolCall(
                        toolName = "app_list",
                        arguments = mapOf("filter" to "all"),
                        riskLevel = ToolRiskLevel.READ_ONLY,
                    ),
                )
            },
            dispatcher = SovereignToolDispatcher { call ->
                SovereignToolOutput(call.toolName, success = true, output = "ok")
            },
            doomLoopDetector = DoomLoopDetector(maxConsecutiveRepeats = 2),
            maxSteps = 10,
            maxDoomPivots = 1,
        )

        val result = loop.run("List apps", SovereignExecutionMode.FLOW)
        assertTrue(observedHint)
        assertEquals(LoopStopReason.DOOM_LOOP_HALTED, result.stopReason)
        assertTrue(result.trace.any { it.phase == "doom_loop" })
    }

    @Test
    fun deepResearchEmitsEachBrowseBeforeTheFinalAnswer() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                if (step == 1) {
                    ModelTurnDecision.InvokeTool(
                        SovereignToolCall(
                            toolName = "deep_research",
                            arguments = mapOf("query" to "topic"),
                        ),
                    )
                } else {
                    ModelTurnDecision.FinalAnswer("Research complete.")
                }
            },
            dispatcher = SovereignToolDispatcher {
                SovereignToolOutput(
                    toolName = "deep_research",
                    success = true,
                    output = "three search results",
                    browseEvents = listOf("topic", "topic official documentation", "topic current sources"),
                )
            },
        )

        val trace = loop.run("Research topic", SovereignExecutionMode.FLOW).trace

        assertEquals(3, trace.count { it.phase == "browse" })
        assertTrue(trace.indexOfLast { it.phase == "browse" } < trace.indexOfFirst { it.phase == "complete" })
    }

    @Test
    fun blankFinalAnswerIsFailedRatherThanMarkedComplete() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ -> ModelTurnDecision.FinalAnswer("") },
            dispatcher = SovereignToolDispatcher { error("No tool should run") },
        )

        val result = loop.run("answer", SovereignExecutionMode.FLOW)

        assertEquals(LoopStopReason.FAILED, result.stopReason)
        assertTrue(result.finalMessage.isNotBlank())
        assertTrue(result.trace.any { it.phase == "failed" })
        assertTrue(result.trace.none { it.phase == "complete" })
    }

    @Test
    fun planModeBlocksMutatingCallsAndProvidesReadOnlyGuidance() = runBlocking {
        var sawBlockedResult = false
        var sawPlanHint = false
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, history, hints, step ->
                sawPlanHint = hints.contains(PLAN_MODE_HINT)
                if (step == 1) {
                    ModelTurnDecision.InvokeTool(
                        SovereignToolCall("edit_file"),
                    )
                } else {
                    sawBlockedResult = history.lastOrNull()?.output?.startsWith("BLOCKED:") == true
                    ModelTurnDecision.FinalAnswer("Read-only plan.")
                }
            },
            dispatcher = SovereignToolDispatcher { error("Plan mode must never dispatch a write") },
        )

        val result = loop.run("inspect project", SovereignExecutionMode.PLAN)

        assertEquals(LoopStopReason.COMPLETED, result.stopReason)
        assertTrue(sawPlanHint)
        assertTrue(sawBlockedResult)
        assertTrue(result.trace.any { it.phase == "blocked" })
        assertTrue(result.trace.none { it.phase == "tool_running" })
    }
}
