package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicLinkInspectionToolTest {
    private val context = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) =
            ToolResult(head, null, null, null)
    }

    @Test
    fun youtubeMissingCaptionsIsAnExplicitErrorAndKeepsMetadata() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """<script>var ytInitialPlayerResponse = {"videoDetails":{"title":"Title","author":"Channel","shortDescription":"Description"}};</script>""",
            ),
        )
        server.start()
        try {
            val tool = PublicLinkInspectionTool(http = OkHttpClient(), youtubeBaseUrl = server.url("/").toString().trimEnd('/'))
            val result = tool.run(
                "youtube_inspect",
                buildJsonObject { put("url", "https://youtu.be/abcdefghijk") },
                context,
            )
            assertTrue(result.output, result.output.startsWith("ERROR: لا تفريغ"))
            assertTrue(result.output, result.output.contains("SOURCE: https://youtu.be/abcdefghijk"))
            assertTrue(result.output, result.output.contains("Title"))
            assertTrue(result.output, result.output.contains("Channel"))
            assertTrue(result.output, result.output.contains("Description"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun socialOembedTextIsReturnedWithSourceAndLiteralResponse() = runTest {
        val server = MockWebServer()
        val rawBody = """{"title":"Shown title","author_name":"public-account","html":"<blockquote>Visible caption</blockquote>"}"""
        server.enqueue(MockResponse().setBody(rawBody))
        server.start()
        try {
            val endpoint = server.url("/").toString().trimEnd('/')
            val tool = PublicLinkInspectionTool(http = OkHttpClient(), tiktokBaseUrl = endpoint)
            val result = tool.run(
                "social_inspect",
                buildJsonObject { put("url", "https://www.tiktok.com/@user/video/123") },
                context,
            )
            assertTrue(result.output, result.output.startsWith("OK:"))
            assertTrue(result.output, result.output.contains("Shown title"))
            assertTrue(result.output, result.output.contains("public-account"))
            assertTrue(result.output, result.output.contains("Visible caption"))
            assertTrue(result.output, result.output.contains(rawBody))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun socialApiWithoutTextReturnsRequiredUnavailableError() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"token required"}"""))
        server.start()
        try {
            val endpoint = server.url("/").toString().trimEnd('/')
            val tool = PublicLinkInspectionTool(http = OkHttpClient(), graphBaseUrl = endpoint)
            val result = tool.run(
                "social_inspect",
                buildJsonObject { put("url", "https://www.instagram.com/p/ABC/") },
                context,
            )
            assertTrue(result.output, result.output.startsWith("ERROR: المحتوى غير متاح للجلب"))
            assertFalse(result.output.contains("token required"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lookalikeYoutubeHostIsRejectedBeforeAnyRequest() = runTest {
        val tool = PublicLinkInspectionTool(http = OkHttpClient())
        val result = tool.run(
            "youtube_inspect",
            buildJsonObject { put("url", "https://youtube.com.evil.example/watch?v=abcdefghijk") },
            context,
        )

        assertTrue(result.output, result.output.startsWith("ERROR: Use a YouTube watch or youtu.be URL."))
    }
}
