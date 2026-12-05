package com.lamsa.agent.models

import com.lamsa.agent.core.LoopStopReason
import com.lamsa.agent.core.SovereignExecutionMode
import com.lamsa.agent.core.SovereignLoop
import com.lamsa.agent.tools.SovereignToolKitExecutor
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LiveLlmLoopIntegrationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun missingApiKeyPromptsUserToConfigureSettings() = runBlocking {
        val root = temp.newFolder("ws_nokey")
        val planner = LamsaLiveLlmPlanner(
            config = LlmEndpointConfig(
                baseUrl = "https://openrouter.ai/api/v1/",
                apiKey = "",
                modelId = "stealth/tinsel-alpha",
                providerName = "OpenRouter",
            ),
            http = OkHttpClient(),
        )
        val loop = SovereignLoop(planner = planner, dispatcher = SovereignToolKitExecutor(root))
        val result = loop.run("مرحباً", SovereignExecutionMode.FLOW)
        assertEquals(LoopStopReason.COMPLETED, result.stopReason)
        assertTrue(result.finalMessage.contains("الرجاء إدخال مفتاح API"))
    }

    @Test fun realHttpToolCallLoopReadsFileAndExplainsIt() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val root = temp.newFolder("ws_read")
            File(root, "App.kt").writeText("fun greet() = \"Hello from Lamsa\"\n")

            // Turn 1: LLM calls read_file("App.kt")
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "choices": [{
                        "message": {
                          "role": "assistant",
                          "tool_calls": [{
                            "id": "call_1",
                            "type": "function",
                            "function": {
                              "name": "read_file",
                              "arguments": "{\"path\":\"App.kt\"}"
                            }
                          }]
                        }
                      }]
                    }
                    """.trimIndent(),
                ),
            )
            // Turn 2: LLM receives real file contents and explains it
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "choices": [{
                        "message": {
                          "role": "assistant",
                          "content": "File App.kt defines greet() returning Hello from Lamsa."
                        }
                      }]
                    }
                    """.trimIndent(),
                ),
            )

            val planner = LamsaLiveLlmPlanner(
                config = LlmEndpointConfig(
                    baseUrl = server.url("/api/v1/").toString(),
                    apiKey = "sk-or-test-key",
                    modelId = "stealth/tinsel-alpha",
                    providerName = "OpenRouter",
                ),
                http = OkHttpClient(),
            )
            val exec = SovereignToolKitExecutor(root)
            val loop = SovereignLoop(planner = planner, dispatcher = exec)
            val result = loop.run("Read App.kt and explain it", SovereignExecutionMode.FLOW)

            assertEquals(LoopStopReason.COMPLETED, result.stopReason)
            assertTrue(result.finalMessage.contains("Hello from Lamsa"))

            val req1 = server.takeRequest()
            assertEquals("Bearer sk-or-test-key", req1.getHeader("Authorization"))
            val req2Body = server.takeRequest().body.readUtf8()
            assertTrue(req2Body.contains("Hello from Lamsa"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun rateLimit429AutomaticallyFallsBackToBackupModelOverHttp() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val root = temp.newFolder("ws_429")
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limited"}}"""))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"Recovered via backup model!"}}]}""",
                ),
            )

            val planner = LamsaLiveLlmPlanner(
                config = LlmEndpointConfig(
                    baseUrl = server.url("/api/v1/").toString(),
                    apiKey = "sk-or-test-key",
                    modelId = "nvidia/nemotron-3.5-super-vl:free",
                    providerName = "OpenRouter",
                ),
                http = OkHttpClient(),
            )
            val loop = SovereignLoop(planner = planner, dispatcher = SovereignToolKitExecutor(root))
            val result = loop.run("Hello", SovereignExecutionMode.FLOW)

            assertEquals(LoopStopReason.COMPLETED, result.stopReason)
            assertEquals("Recovered via backup model!", result.finalMessage)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
