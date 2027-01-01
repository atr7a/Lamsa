package com.lamsa.agent.model

import com.lamsa.agent.app.CompatibleEndpoints
import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.SovereignSessionCoordinator
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.core.ModelTurnDecision
import com.lamsa.agent.core.PLAN_READ_ONLY_TOOL_NAMES
import com.lamsa.agent.models.LamsaLiveLlmPlanner
import com.lamsa.agent.models.LlmEndpointConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkingAndMultiApiTest {

    @Test
    fun thinkingStreamParserSplitsTagsAcrossArbitraryChunkBoundaries() {
        val parser = ThinkingStreamParser()
        val thinking = StringBuilder()
        val answer = StringBuilder()

        val chunks = listOf(
            "Hello ",
            "<thi",
            "nk>first step",
            " + second step</th",
            "ink>Final answer!",
        )
        for (chunk in chunks) {
            val out = parser.feedContent(chunk)
            thinking.append(out.thinkingDelta)
            answer.append(out.answerDelta)
        }
        val flushed = parser.flush()
        thinking.append(flushed.thinkingDelta)
        answer.append(flushed.answerDelta)

        assertEquals("first step + second step", thinking.toString())
        assertEquals("Hello Final answer!", answer.toString())
    }

    @Test
    fun thinkingStreamParserHandlesDirectReasoningDeltasSeparately() {
        val parser = ThinkingStreamParser()
        val r = parser.feedReasoning("Checking Algiers coordinates...")
        val c = parser.feedContent("It is 24°C in Algiers.")
        assertEquals("Checking Algiers coordinates...", r.thinkingDelta)
        assertEquals("", r.answerDelta)
        assertEquals("", c.thinkingDelta)
        assertEquals("It is 24°C in Algiers.", c.answerDelta)
    }

    @Test
    fun compatibleEndpointsAllowsNvidiaNimAndPrivateLanHostsOnly() {
        assertTrue(CompatibleEndpoints.PRESETS.any { it.name.contains("NVIDIA", ignoreCase = true) && it.baseUrl.contains("integrate.api.nvidia.com") })
        assertTrue(CompatibleEndpoints.parse("https://integrate.api.nvidia.com/v1") is CompatibleEndpoints.Parsed.Ok)
        assertTrue(CompatibleEndpoints.parse("http://192.168.1.42:11434/v1") is CompatibleEndpoints.Parsed.Ok)
        assertTrue(CompatibleEndpoints.parse("http://10.0.0.5:1234/v1") is CompatibleEndpoints.Parsed.Ok)
        assertTrue(CompatibleEndpoints.parse("http://example.com/v1") is CompatibleEndpoints.Parsed.NeedsHttps)
    }

    @Test
    fun unifiedMultiApiEngineFetchesModelsTestsToolsAndStreamsSseAndOllamaNdjson() = runBlocking {
        val engine = UnifiedMultiApiEngine()
        assertTrue(UnifiedMultiApiEngine.TEMPLATES.any { it.id == "nvidia_nim" && it.baseUrl.contains("integrate.api.nvidia.com") })
        assertTrue(UnifiedMultiApiEngine.TEMPLATES.any { it.id == "ollama_lan" })

        val server = MockWebServer()
        server.start()
        try {
            // 1. OpenAI /models
            server.enqueue(MockResponse().setBody("""{"data":[{"id":"deepseek-ai/deepseek-r1"},{"id":"meta/llama-3.3-70b"}]}"""))
            val openAiModels = engine.fetchModels(server.url("/v1").toString(), "nvapi-test").getOrThrow()
            assertEquals(listOf("deepseek-ai/deepseek-r1", "meta/llama-3.3-70b"), openAiModels)

            // 2. Ollama /api/tags
            server.enqueue(MockResponse().setBody("""{"models":[{"name":"qwen3:8b"},{"name":"deepseek-r1:7b"}]}"""))
            val ollamaModels = engine.fetchModels(
                baseUrl = server.url("").toString(),
                apiKey = "",
                protocol = ProviderProtocol.OLLAMA_NDJSON,
            ).getOrThrow()
            assertEquals(listOf("qwen3:8b", "deepseek-r1:7b"), ollamaModels)

            // 3. Test connection + tool calling
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"t1","type":"function","function":{"name":"ping_probe","arguments":"{}"}}]}}]}""",
                ),
            )
            val probe = engine.testConnectionAndToolCalling(server.url("/v1").toString(), "key", "deepseek-ai/deepseek-r1")
            assertTrue(probe.ok)
            assertTrue(probe.toolCallingSupported)

            // 4. Stream OpenAI SSE with reasoning_content + content
            val sseBody = listOf(
                """data: {"choices":[{"delta":{"reasoning_content":"Thinking deeply..."}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"Answer ready."}}]}""",
                "",
                "data: [DONE]",
                "",
            ).joinToString("\n")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseBody))
            val sseThinking = StringBuilder()
            val sseAnswer = StringBuilder()
            val sseRes = engine.streamOpenAiSse(
                baseUrl = server.url("/v1").toString(),
                apiKey = "key",
                model = "deepseek-r1",
                systemPrompt = "You are Lamsa.",
                userMessage = "hi",
                onThinkingDelta = { sseThinking.append(it) },
                onAnswerDelta = { sseAnswer.append(it) },
            )
            assertEquals("Thinking deeply...", sseRes.thinking)
            assertEquals("Answer ready.", sseRes.answer)
            assertEquals("Thinking deeply...", sseThinking.toString())
            assertEquals("Answer ready.", sseAnswer.toString())

            // 5. Stream Ollama NDJSON with thinking + num_ctx + keep_alive
            val ndjsonBody = listOf(
                """{"message":{"role":"assistant","thinking":"Local reasoning","content":""},"done":false}""",
                """{"message":{"role":"assistant","content":"Local answer"},"done":true}""",
            ).joinToString("\n")
            server.enqueue(MockResponse().setHeader("Content-Type", "application/x-ndjson").setBody(ndjsonBody))
            val ollamaRes = engine.streamOllamaNdjson(
                baseUrl = server.url("").toString(),
                model = "qwen3:8b",
                systemPrompt = "You are Lamsa.",
                userMessage = "hello",
                ollamaOptions = OllamaRuntimeOptions(numCtx = 16384, keepAlive = "15m"),
            )
            assertEquals("Local reasoning", ollamaRes.thinking)
            assertEquals("Local answer", ollamaRes.answer)
            // Drain the 4 prior requests, then inspect the 5th (Ollama /api/chat POST)
            repeat(4) { server.takeRequest() }
            val ollamaReqBody = server.takeRequest().body.readUtf8()
            assertTrue(ollamaReqBody.contains("16384"))
            assertTrue(ollamaReqBody.contains("15m"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun wrongProviderKeyReturnsAnErrorAndNoModelList() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"error":{"message":"Invalid API key"}}"""),
            )

            val result = UnifiedMultiApiEngine().fetchModels(
                baseUrl = server.url("/v1").toString(),
                apiKey = "wrong-key",
            )

            assertFalse(result.isSuccess)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("HTTP 401"))
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Invalid API key"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openRouter429AndServerFailuresRotateToAnotherModel() = runBlocking {
        for (status in listOf(429, 503)) {
            val server = MockWebServer()
            server.start()
            try {
                server.enqueue(
                    MockResponse()
                        .setResponseCode(status)
                        .setBody("""{"error":{"message":"temporarily unavailable"}}"""),
                )
                server.enqueue(
                    MockResponse()
                        .setBody("""{"choices":[{"message":{"role":"assistant","content":"Fallback answer"}}]}"""),
                )
                val http = OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        chain.proceed(
                            request.newBuilder()
                                .url(server.url("/v1/chat/completions"))
                                .build(),
                        )
                    }
                    .build()
                val planner = LamsaLiveLlmPlanner(
                    config = LlmEndpointConfig(
                        baseUrl = "https://openrouter.ai/api/v1/",
                        apiKey = "test",
                        modelId = "primary-model",
                        providerName = "OpenRouter",
                    ),
                    http = http,
                )

                val decision = planner.nextTurn("hello", emptyList(), emptyList(), 1)

                assertTrue(decision is ModelTurnDecision.FinalAnswer)
                assertEquals("Fallback answer", (decision as ModelTurnDecision.FinalAnswer).message)
                val primaryRequest = server.takeRequest()
                val fallbackRequest = server.takeRequest()
                assertTrue(primaryRequest.body.readUtf8().contains("\"model\":\"primary-model\""))
                assertFalse(fallbackRequest.body.readUtf8().contains("\"model\":\"primary-model\""))
            } finally {
                server.shutdown()
            }
        }
    }

    @Test
    fun planModeOmitsEveryMutatingToolButKeepsFolderInspection() {
        val tools = LamsaLiveLlmPlanner.buildToolsSchemaJson(readOnly = true)
        val names = (0 until tools.length()).map { index ->
            tools.getJSONObject(index).getJSONObject("function").getString("name")
        }

        assertTrue("summarize_folder" in names)
        assertTrue("web_search" in names)
        assertTrue("youtube_inspect" in names)
        assertTrue("social_inspect" in names)
        assertTrue(names.all { it in PLAN_READ_ONLY_TOOL_NAMES })
    }

    @Test
    fun responsesGatewayUsesStreamedTextWhenCompletedPayloadOmitsOutput() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val events = listOf(
                "event: response.output_text.delta",
                """data: {"type":"response.output_text.delta","delta":"This answer arrived in the stream."}""",
                "",
                "event: response.completed",
                """data: {"type":"response.completed","response":{"output":[],"usage":{"input_tokens":12,"output_tokens":7}}}""",
                "",
            ).joinToString("\n")
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(events),
            )
            val auth = object : ModelAuth {
                override val baseUrl = server.url("/v1/").toString()
                override val unauthorizedMessage = "bad key"
                override suspend fun headers() = emptyMap<String, String>()
                override suspend fun onUnauthorized() = false
            }
            val client = OpenAiResponsesClient(
                auth = auth,
                options = ModelOptions(model = "test-model", fast = false, effort = "low"),
                http = okhttp3.OkHttpClient(),
            )
            val deltas = StringBuilder()
            val turn = client.next("system", listOf(InputItem.UserText("hello")), emptyList()) {
                deltas.append(it)
            }
            assertEquals("This answer arrived in the stream.", turn.text)
            assertEquals("This answer arrived in the stream.", deltas.toString())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatCompletionsAcceptsStructuredTextContentBlocks() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val body = listOf(
                """data: {"choices":[{"delta":{"content":[{"type":"text","text":"Structured "},{"type":"text","text":"answer"}]}}]}""",
                "",
                """data: {"choices":[{"delta":{},"finish_reason":"stop"}]}""",
                "",
                "data: [DONE]",
                "",
            ).joinToString("\n")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body))
            val client = ChatCompletionsClient(
                endpoint = ChatCompletionsClient.Endpoint(server.url("/v1/").toString(), "bad key"),
                apiKey = "test",
                options = ModelOptions(model = "test-model", fast = false, effort = "low"),
                http = okhttp3.OkHttpClient(),
            )
            val deltas = StringBuilder()
            val turn = client.next("system", listOf(InputItem.UserText("hello")), emptyList()) {
                deltas.append(it)
            }
            assertEquals("Structured answer", turn.text)
            assertEquals("Structured answer", deltas.toString())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun finishReasonLengthAddsAVisibleTruncationWarningToThePartialAnswer() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val body = listOf(
                """data: {"choices":[{"delta":{"content":"Partial answer"},"finish_reason":null}]}""",
                "",
                """data: {"choices":[{"delta":{},"finish_reason":"length"}]}""",
                "",
                "data: [DONE]",
                "",
            ).joinToString("\n")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body))
            val client = ChatCompletionsClient(
                endpoint = ChatCompletionsClient.Endpoint(server.url("/v1/").toString(), "bad key"),
                apiKey = "test",
                options = ModelOptions(model = "test-model", fast = false, effort = "low"),
                http = okhttp3.OkHttpClient(),
            )
            val deltas = StringBuilder()

            val turn = client.next("system", listOf(InputItem.UserText("hello")), emptyList()) {
                deltas.append(it)
            }

            assertTrue(turn.text.orEmpty().contains("Partial answer"))
            assertTrue(turn.text.orEmpty().contains("Error: this reply is incomplete"))
            assertTrue(deltas.toString().contains("Error: this reply is incomplete"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sovereignSessionCoordinatorTracksTimerBadgesAndAbortHook() {
        var now = 1_000L
        val coord = SovereignSessionCoordinator(clock = { now })
        var aborted = false
        coord.startRun()
        coord.registerAbortHook { aborted = true }
        now = 2_500L
        coord.appendThinking("Plan step 1")
        coord.recordToolBadge(LiveToolBadgeEvent("b1", "get_weather", "Lamsa", ToolBadgeStatus.RUNNING))
        coord.recordToolBadge(LiveToolBadgeEvent("b1", "get_weather", "Lamsa", ToolBadgeStatus.SUCCEEDED, durationMs = 120L))

        val state = coord.state.value
        assertTrue(state.isActive)
        assertEquals(1_500L, state.elapsedMs(now))
        assertEquals("Plan step 1", state.thinkingText)
        val call = state.traceBeats.filterIsInstance<TraceBeat.Call>().single()
        assertEquals("get_weather", call.tool)
        assertEquals(120L, call.ms)
        assertTrue(call.ok)

        coord.abortImmediately()
        assertTrue(aborted)
        assertFalse(coord.state.value.isActive)
    }
}
