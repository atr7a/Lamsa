package com.lamsa.agent.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ExecutionStabilityAcceptanceTest {
    @Test
    fun canonicalWriteToolsAreDeniedInPlanMode() {
        assertEquals(ToolPermission.DENY, toolPermission("write", SovereignExecutionMode.PLAN))
        assertEquals(ToolPermission.DENY, toolPermission("edit", SovereignExecutionMode.PLAN))
        assertEquals(ToolPermission.DENY, toolPermission("apply_patch", SovereignExecutionMode.PLAN))
        assertEquals(ToolPermission.ALLOW, toolPermission("read", SovereignExecutionMode.PLAN))
        assertEquals(ToolPermission.ALLOW, toolPermission("write", SovereignExecutionMode.FLOW))
    }

    @Test
    fun tenEventsWithFiveIdsProduceFiveRowsAndNoStuckRunningRow() {
        val events = buildList {
            repeat(5) { index ->
                val id = "call-$index"
                if (index == 0) {
                    add(event(id, RunEventStatus.OK, "done $index"))
                    add(event(id, RunEventStatus.RUNNING, null))
                } else {
                    add(event(id, RunEventStatus.RUNNING, null))
                    add(event(id, if (index % 2 == 0) RunEventStatus.OK else RunEventStatus.FAILED, "done $index"))
                }
            }
        }

        val normalized = normalizeRunEvents(events)

        assertEquals(10, events.size)
        assertEquals(5, normalized.size)
        assertEquals(5, normalized.map { it.id }.distinct().size)
        assertFalse(normalized.any { it.status == RunEventStatus.RUNNING })
    }

    @Test
    fun closingEventsTurnsAnUnfinishedRunningRowIntoAnExplicitFailure() {
        val closed = closeRunEvents(listOf(event("call-1", RunEventStatus.RUNNING, null)))
        assertEquals(1, closed.size)
        assertEquals(RunEventStatus.FAILED, closed.single().status)
        assertTrue(closed.single().output.orEmpty().contains("before a result"))
    }

    @Test
    fun sameToolFailingTwiceStopsBeforeAThirdCall() = runBlocking {
        var calls = 0
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ ->
                ModelTurnDecision.InvokeTool(
                    SovereignToolCall("webfetch", mapOf("url" to "https://example.com")),
                )
            },
            dispatcher = SovereignToolDispatcher { call ->
                calls++
                SovereignToolOutput(call.toolName, success = false, output = "ERROR: HTTP 503: unavailable")
            },
            maxSteps = 40,
        )

        val result = loop.run("retry", SovereignExecutionMode.FLOW)

        assertEquals(2, calls)
        assertEquals(2, result.stepsExecuted)
        assertEquals(LoopStopReason.DOOM_LOOP_HALTED, result.stopReason)
        assertTrue(result.finalMessage.contains("HTTP 503"))
        assertFalse(result.events.any { it.status == RunEventStatus.RUNNING })
    }

    @Test
    fun searchBudgetStopsBeforeAThirdRound() = runBlocking {
        var calls = 0
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                ModelTurnDecision.InvokeTool(SovereignToolCall("websearch", mapOf("query" to "Kotlin $step")))
            },
            dispatcher = SovereignToolDispatcher { call ->
                calls++
                SovereignToolOutput(call.toolName, success = true, output = "result")
            },
        )
        val result = loop.run("search", SovereignExecutionMode.FLOW)
        assertEquals(2, calls)
        assertEquals(LoopStopReason.DOOM_LOOP_HALTED, result.stopReason)
        assertTrue(result.finalMessage.contains("two search rounds"))
    }

    @Test
    fun plannerFailureReturnsActualErrorInsteadOfThrowingOrLooping() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ -> throw IOException("Provider returned error: HTTP 503") },
            dispatcher = SovereignToolDispatcher { error("No tool should run") },
            maxSteps = 40,
        )

        val result = loop.run("model failure", SovereignExecutionMode.FLOW)

        assertEquals(LoopStopReason.FAILED, result.stopReason)
        assertTrue(result.finalMessage.contains("HTTP 503"))
        assertTrue(result.finalMessage.contains("Provider returned error"))
        assertFalse(result.events.any { it.status == RunEventStatus.RUNNING })
    }

    @Test
    fun clarificationReturnsAQuestionWithoutExecutingAnotherTool() = runBlocking {
        var dispatched = 0
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, _ ->
                ModelTurnDecision.InvokeTool(
                    SovereignToolCall("question", mapOf("question" to "Which folder?")),
                )
            },
            dispatcher = SovereignToolDispatcher {
                dispatched++
                SovereignToolOutput(it.toolName, true, "unexpected")
            },
        )

        val result = loop.run("unclear", SovereignExecutionMode.PLAN)

        assertEquals(0, dispatched)
        assertTrue(result.finalMessage.contains("Which folder?"))
        assertEquals(LoopStopReason.USER_DENIED, result.stopReason)
    }

    @Test
    fun arbitraryOutputUrlsAreNotPromotedToSourceChips() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                if (step == 1) ModelTurnDecision.InvokeTool(SovereignToolCall("webfetch"))
                else ModelTurnDecision.FinalAnswer("finished")
            },
            dispatcher = SovereignToolDispatcher {
                SovereignToolOutput(
                    it.toolName,
                    success = true,
                    output = "OK: page text https://www.freecodecamp.org/",
                )
            },
        )

        val result = loop.run("fetch", SovereignExecutionMode.FLOW)
        val toolEvent = result.events.single { it.id == "1-webfetch" }

        assertTrue(toolEvent.links.isEmpty())
        assertTrue(toolEvent.domains.isEmpty())
        assertFalse(result.events.flatMap { it.links }.any { it.contains("freecodecamp") })
    }

    private fun event(id: String, status: RunEventStatus, output: String?): RunEvent = RunEvent(
        id = id,
        kind = RunEventKind.COMMAND,
        title = "command",
        status = status,
        output = output,
        timestampMs = 1L,
    )
}
