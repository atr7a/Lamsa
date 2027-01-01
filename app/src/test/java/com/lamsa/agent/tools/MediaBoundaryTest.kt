package com.lamsa.agent.tools

import com.lamsa.agent.cards.VideoCard
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaBoundaryTest {
    private val context = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    @Test
    fun malformedYoutubeMetadataReturnsMetadataErrorInsteadOfThrowing() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """<meta property="og:title" content="Fallback title"><script>var ytInitialPlayerResponse = {"videoDetails":"bad"};</script>""",
            ),
        )
        server.start()
        try {
            val tool = PublicLinkInspectionTool(
                http = OkHttpClient(),
                youtubeBaseUrl = server.url("/").toString().trimEnd('/'),
            )
            val result = tool.run(
                "youtube_inspect",
                buildJsonObject { put("url", "https://youtu.be/abcdefghijk") },
                context,
            )
            assertTrue(result.output, result.output.startsWith("ERROR: لا تفريغ"))
            assertTrue(result.output.contains("Fallback title"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun videoCardAllowsOnlyOfficialYoutubeOrDirectMediaUrls() {
        val social = VideoCard("Social", "https://www.tiktok.com/@user/video/123")
        val direct = VideoCard("Direct", "https://cdn.example.com/demo.mp4")
        val youtube = VideoCard("YouTube", "https://www.youtube.com/watch?v=abcdefghijk")

        assertNotNull(social.validate())
        assertNull(direct.validate())
        assertNull(youtube.validate())
    }
}
