package com.lamsa.agent.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunEventTest {
    @Test
    fun deepResearchOrchestratorRunsMultipleSearchesAndReportsEachOutput() {
        val searches = mutableListOf<String>()
        val browsed = mutableListOf<Pair<String, String>>()

        val result = DeepResearchOrchestrator.research(
            query = "Kotlin",
            search = { query ->
                searches += query
                "result:$query"
            },
            onBrowse = { query, output -> browsed += query to output },
        )

        assertEquals(3, searches.size)
        assertEquals(searches, result.map { it.first })
        assertEquals(result, browsed)
        assertTrue(result.all { it.second == "result:${it.first}" })
    }

    @Test
    fun subagentInheritsPlanModeAndReturnsStructuredEvents() = runBlocking {
        var receivedMode: SovereignExecutionMode? = null
        val childEvent = RunEvent(
            id = "child-browse",
            kind = RunEventKind.BROWSE,
            title = "Browse page",
            subtitle = "https://example.com/docs",
            status = RunEventStatus.OK,
            output = "official documentation",
            links = listOf("https://example.com/docs"),
            domains = listOf("example.com"),
            timestampMs = 1L,
        )
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                if (step == 1) {
                    ModelTurnDecision.InvokeTool(
                        SovereignToolCall(
                            toolName = "delegate_task",
                            arguments = mapOf("task" to "inspect docs"),
                        ),
                    )
                } else {
                    ModelTurnDecision.FinalAnswer("Subagent finished.")
                }
            },
            dispatcher = SovereignToolDispatcher { error("The parent dispatcher must not run delegate_task") },
            subagentRunner = SovereignSubagentRunner { task, mode ->
                assertEquals("inspect docs", task)
                receivedMode = mode
                SovereignSubagentResult(
                    output = "child result",
                    success = true,
                    events = listOf(childEvent),
                )
            },
        )

        val result = loop.run("plan research", SovereignExecutionMode.PLAN)

        assertEquals(SovereignExecutionMode.PLAN, receivedMode)
        assertEquals(LoopStopReason.COMPLETED, result.stopReason)
        assertTrue(result.events.any { it.id.startsWith("subagent-1-") && it.output == "official documentation" })
        assertTrue(result.events.any { it.output == "child result" })
    }

    @Test
    fun blankToolOutputIsFailureAndCompletedEventsNeverHaveBlankOutput() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                if (step == 1) {
                    ModelTurnDecision.InvokeTool(SovereignToolCall("read_file"))
                } else {
                    ModelTurnDecision.FinalAnswer("Finished with an error.")
                }
            },
            dispatcher = SovereignToolDispatcher {
                SovereignToolOutput(it.toolName, success = true, output = "")
            },
        )

        val result = loop.run("read", SovereignExecutionMode.FLOW)
        val toolEvent = result.events.first { it.id == "1-read_file" }

        assertEquals(RunEventStatus.FAILED, toolEvent.status)
        assertEquals("No output returned.", toolEvent.output)
        assertTrue(result.events.filter { it.status == RunEventStatus.OK }.all { !it.output.isNullOrBlank() })
        assertFalse(result.events.any { it.status == RunEventStatus.OK && it.output.isNullOrBlank() })
    }

    @Test
    fun failedToolProducesVisibleFailureEvent() = runBlocking {
        val loop = SovereignLoop(
            planner = SovereignModelPlanner { _, _, _, step ->
                if (step == 1) ModelTurnDecision.InvokeTool(SovereignToolCall("web_search"))
                else ModelTurnDecision.FinalAnswer("Search failed.")
            },
            dispatcher = SovereignToolDispatcher {
                SovereignToolOutput(it.toolName, success = false, output = "ERROR: network unavailable")
            },
        )

        val result = loop.run("search", SovereignExecutionMode.FLOW)

        assertTrue(result.events.any { it.status == RunEventStatus.FAILED && it.output == "ERROR: network unavailable" })
    }
}
