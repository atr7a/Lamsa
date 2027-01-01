package com.lamsa.agent.model

import com.lamsa.agent.core.ModelTurnDecision
import com.lamsa.agent.models.LamsaLiveLlmPlanner
import com.lamsa.agent.models.LlmEndpointConfig
import com.lamsa.agent.models.RuntimeModelFallback
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderFailureAcceptanceTest {
    @Test
    fun http200ProviderErrorIncludesProviderModelStatusAndStopsImmediately() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"message":"Provider returned error: quota exhausted"}}"""),
        )
        server.start()
        try {
            val planner = LamsaLiveLlmPlanner(
                config = LlmEndpointConfig(
                    baseUrl = server.url("/v1/").toString(),
                    apiKey = "test-key",
                    modelId = "openrouter/free-model",
                    providerName = "openrouter/free",
                ),
                http = OkHttpClient(),
            )

            val decision = planner.nextTurn("hello", emptyList(), emptyList(), 1)

            assertTrue(decision is ModelTurnDecision.FinalAnswer)
            val message = (decision as ModelTurnDecision.FinalAnswer).message
            assertTrue(message.contains("openrouter/free"))
            assertTrue(message.contains("openrouter/free-model"))
            assertTrue(message.contains("HTTP 200"))
            assertTrue(message.contains("quota exhausted"))
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun defaultFallbackBudgetStopsAfterTwoFailedAttempts() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(429).setBody("rate limited"))
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server.start()
        try {
            val engine = UnifiedMultiApiEngine(OkHttpClient())
            val fallback = RuntimeModelFallback(
                fallbackChain = listOf("model-a", "model-b", "model-c"),
                cooldownMs = 60_000L,
            )

            val error = runCatching {
                engine.streamOpenAiSseWithFallback(
                    baseUrl = server.url("/v1").toString(),
                    apiKey = "test",
                    preferredModel = "model-a",
                    systemPrompt = "test",
                    userMessage = "hello",
                    fallback = fallback,
                )
            }.exceptionOrNull()

            assertTrue(error is ModelException)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
