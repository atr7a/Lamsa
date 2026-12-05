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
        val ledger = TaskLedger("Check Wi-Fi and activate focus profile")
        val wifi = WifiScannerTool(
            source = object : WifiScannerSource {
                override fun currentConnection() = WifiConnectionSnapshot("LamsaNet", "192.168.1.1", -52, 866, 2437)
                override fun scanResults() = listOf(WifiScanEntry("Other", "aa:bb", 2412, -50))
            },
        )
        val routine = RoutineEngineTool()
        val shizuku = ShizukuPowerTool(ShizukuBackend(null, enabledProvider = { false }))
        val kit = SovereignToolKit(listOf(wifi, routine, shizuku), hud = hud, ledger = ledger)

        val wifiSpecs = kit.filterSpecsForRequest("افحص قنوات الواي فاي")
        assertEquals(listOf("wifi_scan_channels"), wifiSpecs.map { it.name })

        val res = kit.dispatch("activate_profile", buildJsonObject { put("profile", "تركيز") }, fakeCtx, ExecutionPath.DIRECT_INTERNAL)
        assertTrue(res.output.startsWith("OK:"))
        assertEquals(HudExecutionMode.DIRECT_INTERNAL_ONE_STEP, hud.state.value.mode)
        assertEquals(1, ledger.stepsSnapshot().size)
        assertTrue(ledger.stepsSnapshot().single().succeeded)
    }
}
