package com.lamsa.agent.policy

import com.lamsa.agent.coding.GitEngine
import com.lamsa.agent.coding.SandboxTerminal
import com.lamsa.agent.context.OpenMeteoWeatherProvider
import com.lamsa.agent.core.AppInfo
import com.lamsa.agent.core.DeviceController
import com.lamsa.agent.core.GlobalAction
import com.lamsa.agent.core.ModelTurnDecision
import com.lamsa.agent.core.SovereignLoop
import com.lamsa.agent.core.SovereignModelPlanner
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.screen.ScreenSnapshot
import com.lamsa.agent.screen.UiNode
import com.lamsa.agent.security.NetworkAllowlist
import com.lamsa.agent.tools.OpenMeteoWeatherTool
import com.lamsa.agent.tools.SovereignToolKitExecutor
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ZeroPlaceboAndWeatherTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun gitEngineInitRepoSucceedsOrFallsBackCleanly() {
        val dir = tmp.newFolder("proj")
        val git = GitEngine(SandboxTerminal(), NetworkAllowlist())
        val out = git.initRepo(dir)
        assertTrue(
            "Expected git init or local VCS fallback to create .git or .lamsa/vcs; output=$out",
            File(dir, ".git").isDirectory || File(dir, ".lamsa/vcs").isDirectory,
        )
    }

    @Test
    fun openMeteoWeatherToolIsDenyByDefaultAndValidatesCoordinates() = runBlocking {
        val deniedTool = OpenMeteoWeatherTool(gate = CapabilityAccessGate.DENY_ALL)
        assertTrue("Disabled weather tool must not be offered to model", deniedTool.offered.isEmpty())
        val blockedMsg = deniedTool.fetchFormatted(36.7538, 3.0588, "Algiers")
        assertTrue("Expected BLOCKED message when disabled, got: $blockedMsg", blockedMsg.startsWith("BLOCKED:"))

        val allowedGate = CapabilityAccessGate.fromSets(enabledExtended = setOf(ExtendedCapability.WEATHER_OPEN_METEO))
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"current":{"temperature_2m":24.5,"wind_speed_10m":12.3,"weather_code":1}}""",
            ),
        )
        server.start()
        try {
            val provider = OpenMeteoWeatherProvider(baseUrl = server.url("/v1/forecast").toString())
            val enabledTool = OpenMeteoWeatherTool(provider = provider, gate = allowedGate)
            assertTrue(OpenMeteoWeatherTool.TOOL_NAME in enabledTool.offered)

            // Negative coordinate validation tests
            assertTrue(enabledTool.fetchFormatted(91.0, 3.0).startsWith("ERROR:"))
            assertTrue(enabledTool.fetchFormatted(36.7, -181.0).startsWith("ERROR:"))
            assertTrue(enabledTool.fetchFormatted(Double.NaN, 3.0).startsWith("ERROR:"))
            assertTrue(enabledTool.fetchFormatted(null, 3.0).startsWith("ERROR:"))

            // Valid Algiers coordinates
            val ok = enabledTool.fetchFormatted(36.7538, 3.0588, "Algiers")
            assertTrue("Expected live weather OK response, got: $ok", ok.startsWith("OK:"))
            assertTrue(ok.contains("24.5"))
            assertTrue(ok.contains("Algiers"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun zeroPlaceboEnforcerHidesSpecsAndBlocksRuntimeCallsInToolExecutorAndSovereignLoop() = runBlocking {
        val deniedEnforcer = ZeroPlaceboCapabilityEnforcer(CapabilityAccessGate.DENY_ALL)
        val weatherTool = OpenMeteoWeatherTool(gate = CapabilityAccessGate.DENY_ALL)
        val executor = ToolExecutor(
            device = StubDeviceController(),
            gate = StubUserGate(),
            capabilityEnforcer = deniedEnforcer,
            extraModules = listOf(weatherTool),
        )

        // Tool must not appear in specs offered to the LLM when disabled
        assertFalse(executor.specs.any { it.name == OpenMeteoWeatherTool.TOOL_NAME })

        // Even if LLM fabricates a call, ToolExecutor must block it deterministically
        val res = executor.execute(
            InputItem.FunctionCall("c1", OpenMeteoWeatherTool.TOOL_NAME, """{"lat":36.75,"lon":3.05}"""),
            current = null,
        )
        assertTrue("Expected BLOCKED output, got: ${res.output}", res.output.startsWith("BLOCKED:"))

        // SovereignToolKitExecutor must also block disabled tools
        val kit = SovereignToolKitExecutor(
            workspaceRoot = tmp.newFolder("ws"),
            capabilityEnforcer = deniedEnforcer,
        )
        val kitRes = kit.execute(SovereignToolCall("get_weather", mapOf("lat" to "36.75", "lon" to "3.05")))
        assertFalse(kitRes.success)
        assertTrue(kitRes.output.startsWith("BLOCKED:"))

        // SovereignLoop must record a blocked trace and never execute dispatcher for disabled tool
        var dispatched = false
        val planner = SovereignModelPlanner { _, history, _, step ->
            if (step == 1) {
                ModelTurnDecision.InvokeTool(SovereignToolCall("get_weather", mapOf("lat" to "36.75", "lon" to "3.05")))
            } else {
                ModelTurnDecision.FinalAnswer(history.lastOrNull()?.output ?: "none")
            }
        }
        val loop = SovereignLoop(
            planner = planner,
            dispatcher = {
                dispatched = true
                com.lamsa.agent.core.SovereignToolOutput(it.toolName, true, "should not run")
            },
            capabilityEnforcer = deniedEnforcer,
        )
        val loopRes = loop.run("check weather")
        assertFalse("Dispatcher must never run for blocked tool", dispatched)
        assertTrue(loopRes.finalMessage.startsWith("BLOCKED:"))
        assertTrue(loopRes.trace.any { it.phase == "blocked" })
    }

    private class StubUserGate : UserGate {
        override suspend fun confirm(category: RiskCategory, summary: String): Boolean = false
        override suspend fun ask(question: String, options: List<String>): String = ""
        override suspend fun handToUser(reason: String) = Unit
    }

    private class StubDeviceController : DeviceController {
        override suspend fun snapshot(): ScreenSnapshot = ScreenSnapshot(null, 1080, 2400, emptyList())
        override suspend fun screenshot(): ByteArray? = null
        override suspend fun tap(x: Int, y: Int): Boolean = true
        override suspend fun longPress(x: Int, y: Int): Boolean = true
        override suspend fun click(node: UiNode, long: Boolean): Boolean = true
        override suspend fun setText(node: UiNode, text: String): Boolean = true
        override suspend fun imeEnter(node: UiNode): Boolean = true
        override suspend fun scroll(node: UiNode?, direction: String): Boolean = true
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Boolean = true
        override suspend fun pinch(x: Int, y: Int, zoomIn: Boolean, durationMs: Long): Boolean = true
        override suspend fun globalAction(action: GlobalAction): Boolean = true
        override suspend fun launchApp(packageName: String, fresh: Boolean): Boolean = true
        override suspend fun openUri(uri: String): Boolean = true
        override suspend fun installedApps(): List<AppInfo> = emptyList()
        override suspend fun waitForIdle(timeoutMs: Long) = Unit
    }
}
