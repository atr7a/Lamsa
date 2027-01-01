package com.lamsa.agent.model

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderProbeTest {
    @Test
    fun errorPayloadWithHttp200NeverProducesOk() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"error":{"message":"Invalid API key"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"error":{"message":"Invalid API key"}}"""))
        server.start()
        try {
            val engine = UnifiedMultiApiEngine()
            val probe = engine.testConnectionAndToolCalling(server.url("/v1").toString(), "wrong-key", "model")
            val models = engine.fetchModels(server.url("/v1").toString(), "wrong-key")

            assertFalse(probe.ok)
            assertTrue(probe.message.contains("Invalid API key"))
            assertFalse(models.isSuccess)
            assertTrue(models.exceptionOrNull()?.message.orEmpty().contains("Invalid API key"))
        } finally {
            server.shutdown()
        }
    }
}
