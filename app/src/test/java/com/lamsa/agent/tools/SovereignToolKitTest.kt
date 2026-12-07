package com.lamsa.agent.tools

import com.lamsa.agent.control.ShizukuBackend
import com.lamsa.agent.core.ExecutionPath
import com.lamsa.agent.core.TaskLedger
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.overlay.FloatingAgentHudController
import com.lamsa.agent.overlay.HudExecutionMode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SovereignToolKitTest {
    private val fakeCtx = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    @Test fun filtersRelevantToolsAndRecordsLedgerAndHudState() = runTest {
        val hud = FloatingAgentHudController()
        val ledger = TaskLedger("Activate focus profile")
        val routine = RoutineEngineTool()
        val shizuku = ShizukuPowerTool(ShizukuBackend(null, enabledProvider = { false }))
        val kit = SovereignToolKit(listOf(routine, shizuku), hud = hud, ledger = ledger)

        val routineSpecs = kit.filterSpecsForRequest("activate focus profile")
        assertTrue(routineSpecs.any { it.name == "activate_profile" })

        val res = kit.dispatch("activate_profile", buildJsonObject { put("profile", "تركيز") }, fakeCtx, ExecutionPath.DIRECT_INTERNAL)
        assertTrue(res.output.startsWith("OK:"))
        assertEquals(HudExecutionMode.DIRECT_INTERNAL_ONE_STEP, hud.state.value.mode)
        assertEquals(1, ledger.stepsSnapshot().size)
        assertTrue(ledger.stepsSnapshot().single().succeeded)
    }
}
