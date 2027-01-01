package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeepResearchExecutorTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun deepResearchReturnsMultiplePrimaryPageBrowseOutputs() = runBlocking {
        val server = MockWebServer()
        repeat(3) { index ->
            server.enqueue(
                MockResponse().setBody(
                    """{"Heading":"result $index","AbstractText":"search $index","AbstractURL":"https://primary.example/doc$index"}""",
                ),
            )
        }
        repeat(3) { index ->
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/html")
                    .setBody("<html><head><title>Doc $index</title></head><body>primary page $index</body></html>"),
            )
        }
        server.start()
        try {
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val original = chain.request()
                val target = if (original.url.host == "api.duckduckgo.com") {
                    server.url("/search")
                } else {
                    server.url(original.url.encodedPath)
                }
                chain.proceed(original.newBuilder().url(target).build())
            }.build()
            val executor = SovereignToolKitExecutor(temp.newFolder("research"), http = http)

            val result = executor.execute(SovereignToolCall("deep_research", mapOf("query" to "Kotlin")))

            assertTrue(result.output, result.success)
            assertEquals(3, result.browseEvents.size)
            assertEquals(3, result.browseOutputs.size)
            assertTrue(result.browseOutputs.all { it.contains("primary page") })
            assertTrue(result.browseEvents.all { it.contains("doc") })
        } finally {
            server.shutdown()
        }
    }
}
