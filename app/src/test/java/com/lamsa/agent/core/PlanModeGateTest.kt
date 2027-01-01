package com.lamsa.agent.core

import com.lamsa.agent.app.AgentMode
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A module whose runs are counted, so the test can prove Plan mode never lets a tool reach it. */
private class PlanCountingModule(private val name: String) : ToolModule {
    override val specs = listOf(ToolSpec(name, "counting stub", JsonObject(emptyMap())))
    var runs = 0
        private set

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        runs++
        return ToolResult("OK", null, null, null)
    }
}

/**
 * U3 Plan/Build: in Plan every tool outside [ToolExecutor.PLAN_READ_ONLY] is refused before its module
 * runs, with the read-only message; the same tool runs normally in Build, and whitelisted tools run in Plan.
 */
class PlanModeGateTest {

    private fun call(name: String): InputItem.FunctionCall = InputItem.FunctionCall("c1", name, "{}")

    @Test
    fun planModeBlocksActingToolsBeforeTheirModule() = runBlocking {
        val module = PlanCountingModule("gadget_write")
        val executor = ToolExecutor(
            FakeDeviceController(listOf(com.lamsa.agent.screen.ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
            FakeUserGate(),
            extraModules = listOf(module),
            agentMode = { AgentMode.PLAN },
        )

        val result = executor.execute(call("gadget_write"), current = null)

        assertTrue(result.output.startsWith("BLOCKED:"))
        assertEquals(0, module.runs)
    }

    @Test
    fun planModeBlocksFolderSummaryFileCreation() = runBlocking {
        val module = PlanCountingModule("write_folder_summary")
        val executor = ToolExecutor(
            FakeDeviceController(listOf(com.lamsa.agent.screen.ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
            FakeUserGate(),
            extraModules = listOf(module),
            agentMode = { AgentMode.PLAN },
        )

        val result = executor.execute(call("write_folder_summary"), current = null)

        assertTrue(result.output.startsWith("BLOCKED:"))
        assertEquals(0, module.runs)
        assertTrue("summarize_folder" in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("youtube_inspect" in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("social_inspect" in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("write_folder_summary" !in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("open_app" !in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("open_uri" !in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("press_key" !in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("scroll" !in ToolExecutor.PLAN_READ_ONLY)
        assertTrue("delegate" !in ToolExecutor.PLAN_READ_ONLY)
    }

    @Test
    fun planModeAllowsWhitelistedReadOnlyTools() = runBlocking {
        val module = PlanCountingModule("search_code")
        val executor = ToolExecutor(
            FakeDeviceController(listOf(com.lamsa.agent.screen.ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
            FakeUserGate(),
            extraModules = listOf(module),
            agentMode = { AgentMode.PLAN },
        )

        val result = executor.execute(call("search_code"), current = null)

        assertEquals("OK", result.output)
        assertEquals(1, module.runs)
    }

    @Test
    fun buildModeRunsTheSameTool() = runBlocking {
        val module = PlanCountingModule("gadget_write")
        val executor = ToolExecutor(
            FakeDeviceController(listOf(com.lamsa.agent.screen.ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
            FakeUserGate(),
            extraModules = listOf(module),
            agentMode = { AgentMode.BUILD },
        )

        val result = executor.execute(call("gadget_write"), current = null)

        assertEquals("OK", result.output)
        assertEquals(1, module.runs)
    }
}
