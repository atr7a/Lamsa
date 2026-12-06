package com.lamsa.agent.policy

import com.lamsa.agent.control.ShizukuBackend
import com.lamsa.agent.core.AppInfo
import com.lamsa.agent.core.DeviceController
import com.lamsa.agent.core.GlobalAction
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.model.ChatCompletionsClient
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelOptions
import com.lamsa.agent.model.UnifiedMultiApiEngine
import com.lamsa.agent.models.RuntimeModelFallback
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.screen.ScreenSnapshot
import com.lamsa.agent.screen.UiNode
import com.lamsa.agent.tools.ClipboardMemoryTool
import com.lamsa.agent.tools.ClipboardPort
import com.lamsa.agent.tools.DeviceAndContextTool
import com.lamsa.agent.tools.DirectIntentTool
import com.lamsa.agent.tools.FileWorkbenchToolModule
import com.lamsa.agent.tools.LanHttpTool
import com.lamsa.agent.tools.NotificationBrainTool
import com.lamsa.agent.tools.OpenMeteoWeatherTool
import com.lamsa.agent.tools.RoutineEngineTool
import com.lamsa.agent.tools.ShizukuPowerTool
import com.lamsa.agent.tools.SovereignToolKitExecutor
import com.lamsa.agent.tools.WifiScannerTool
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AllTenSovereignToolsAndFallbackTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun allTenSovereignToolsAreHiddenAndBlockedDisabledByDefault() = runBlocking {
        val ws = tmp.newFolder("ws_denied")
        val gate = CapabilityAccessGate.DENY_ALL
        val enforcer = ZeroPlaceboCapabilityEnforcer(gate)
        val modules = listOf(
            LanHttpTool(enabledProvider = { gate.isEnabled(ToolCapability.LAN_HTTP) }),
            WifiScannerTool(source = null, enabledProvider = { gate.isEnabled(ToolCapability.WIFI_SCANNER) }),
            FileWorkbenchToolModule(ws, gate),
            NotificationBrainTool(source = null, enabledProvider = { gate.isEnabled(ToolCapability.NOTIFICATION_BRAIN) }),
            ClipboardMemoryTool(port = null, enabledProvider = { gate.isEnabled(ToolCapability.CLIPBOARD_MEMORY) }),
            DirectIntentTool(launcher = null, enabledProvider = { gate.isEnabled(ToolCapability.DIRECT_INTENT) }),
            DeviceAndContextTool(bridge = null, enabledProvider = { gate.isEnabled(ToolCapability.DEVICE_CONTEXT) }),
            RoutineEngineTool(enabledProvider = { gate.isEnabled(ToolCapability.ROUTINE_ENGINE) }),
            OpenMeteoWeatherTool(gate = gate),
            ShizukuPowerTool(ShizukuBackend(executor = null, enabledProvider = { gate.isEnabled(ToolCapability.SHIZUKU_POWER) })),
        )

        val executor = ToolExecutor(
            device = StubDeviceController(),
            gate = StubUserGate(),
            capabilityEnforcer = enforcer,
            extraModules = modules,
        )

        val tenToolNames = listOf(
            "lan_http_request",
            "wifi_scan_channels",
            "file_workbench_regex_search",
            "notification_brain_summary",
            "clipboard_read",
            "direct_intent_action",
            "device_context_control",
            "activate_profile",
            "get_weather",
            "shizuku_exec",
        )

        val kit = SovereignToolKitExecutor(
            workspaceRoot = ws,
            capabilityEnforcer = enforcer,
        )

        for (toolName in tenToolNames) {
            assertFalse("Disabled tool '$toolName' must be hidden from LLM specs", executor.specs.any { it.name == toolName })
            val execRes = executor.execute(InputItem.FunctionCall("c_$toolName", toolName, "{}"), current = null)
            assertTrue(
                "ToolExecutor must reject disabled '$toolName' with BLOCKED_DISABLED; got=${execRes.output}",
                execRes.output.contains("BLOCKED_DISABLED"),
            )
            val kitRes = kit.execute(SovereignToolCall(toolName, emptyMap()))
            assertFalse("SovereignToolKitExecutor must fail for disabled '$toolName'", kitRes.success)
            assertTrue(
                "SovereignToolKitExecutor must report BLOCKED_DISABLED for '$toolName'; got=${kitRes.output}",
                kitRes.output.contains("BLOCKED_DISABLED"),
            )
        }
    }

    @Test
    fun enabledFileWorkbenchRoutineAndClipboardToolsExecuteCleanly() = runBlocking {
        val ws = tmp.newFolder("ws_enabled")
        File(ws, "alpha.txt").writeText("Lamsa sovereign engine ready")
        File(ws, "alpha_copy.txt").writeText("Lamsa sovereign engine ready")

        val gate = CapabilityAccessGate.fromSets(
            enabledCore = setOf(
                ToolCapability.FILE_WORKBENCH,
                ToolCapability.ROUTINE_ENGINE,
                ToolCapability.CLIPBOARD_MEMORY,
            ),
        )
        val enforcer = ZeroPlaceboCapabilityEnforcer(gate)
        var clipValue = ""
        val clipPort = object : ClipboardPort {
            override fun read(): String = clipValue
            override fun write(text: String) {
                clipValue = text
            }
        }
        val kit = SovereignToolKitExecutor(
            workspaceRoot = ws,
            capabilityEnforcer = enforcer,
            clipboardMemoryTool = ClipboardMemoryTool(
                port = clipPort,
                enabledProvider = { gate.isEnabled(ToolCapability.CLIPBOARD_MEMORY) },
            ),
        )

        val regexRes = kit.execute(SovereignToolCall(FileWorkbenchToolModule.TOOL_REGEX_SEARCH, mapOf("pattern" to "sovereign")))
        assertTrue(regexRes.output, regexRes.success)
        assertTrue(regexRes.output.contains("alpha.txt"))

        val dupRes = kit.execute(SovereignToolCall(FileWorkbenchToolModule.TOOL_DUPLICATES, emptyMap()))
        assertTrue(dupRes.output, dupRes.success)
        assertTrue(dupRes.output.contains("alpha.txt") && dupRes.output.contains("alpha_copy.txt"))

        val profileRes = kit.execute(SovereignToolCall("activate_profile", mapOf("profile" to "تركيز")))
        assertTrue(profileRes.output, profileRes.success)
        assertTrue(profileRes.output.contains("Focus"))

        val clipWrite = kit.execute(SovereignToolCall("clipboard_write", mapOf("text" to "Hello Lamsa")))
        assertTrue(clipWrite.output, clipWrite.success)
        val clipRead = kit.execute(SovereignToolCall("clipboard_read", emptyMap()))
        assertTrue(clipRead.output, clipRead.success)
        assertEquals("Hello Lamsa", clipRead.output)
    }

    @Test
    fun unifiedMultiApiEngineFallsBackOn429And503AndSendsTemperatureAndMaxTokens() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            // Attempt 1 -> 429 rate limited
            server.enqueue(MockResponse().setResponseCode(429).setBody("rate limit exceeded"))
            // Attempt 2 -> 503 transient failure
            server.enqueue(MockResponse().setResponseCode(503).setBody("upstream overloaded"))
            // Attempt 3 -> 200 SSE stream
            val sseOk = listOf(
                """data: {"choices":[{"delta":{"reasoning_content":"Recovered on backup"}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"Fallback success"}}]}""",
                "",
                "data: [DONE]",
                "",
            ).joinToString("\n")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOk))

            val fallback = RuntimeModelFallback(
                fallbackChain = listOf("model-a", "model-b", "model-c"),
                cooldownMs = 60_000L,
            )
            val chosen = mutableListOf<String>()
            val engine = UnifiedMultiApiEngine()
            val result = engine.streamOpenAiSseWithFallback(
                baseUrl = server.url("/v1").toString(),
                apiKey = "test-key",
                preferredModel = "model-a",
                systemPrompt = "You are Lamsa.",
                userMessage = "Hello",
                fallback = fallback,
                maxAttempts = 3,
                reasoningEffort = "medium",
                temperature = 0.35f,
                maxTokens = 2048,
                onModelSelected = { chosen += it },
            )

            assertEquals(listOf("model-a", "model-b", "model-c"), chosen)
            assertTrue(fallback.isInCooldown("model-a"))
            assertTrue(fallback.isInCooldown("model-b"))
            assertFalse(fallback.isInCooldown("model-c"))
            assertEquals("Recovered on backup", result.thinking)
            assertEquals("Fallback success", result.answer)

            // Verify inference options transmitted on wire
            val req1Body = server.takeRequest().body.readUtf8()
            assertTrue(req1Body.contains("\"reasoning_effort\":\"medium\""))
            assertTrue(req1Body.contains("\"temperature\":0.35"))
            assertTrue(req1Body.contains("\"max_tokens\":2048"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatCompletionsClientSerializesTemperatureAndMaxTokens() {
        val client = ChatCompletionsClient(
            endpoint = ChatCompletionsClient.Endpoint("https://api.example.com/v1/", "Unauthorized"),
            apiKey = "key",
            options = ModelOptions(
                model = "deepseek-reasoner",
                fast = false,
                effort = "high",
                temperature = 0.4f,
                maxTokens = 3072,
            ),
            http = OkHttpClient(),
        )
        val payload = client.body("System prompt", emptyList(), emptyList(), "high")
        assertTrue(payload.contains("\"temperature\":0.4"))
        assertTrue(payload.contains("\"max_tokens\":3072"))
        assertTrue(payload.contains("\"reasoning_effort\":\"high\""))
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
