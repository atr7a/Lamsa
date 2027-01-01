package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.memory.PersistentChatMemoryStore
import com.lamsa.agent.ui.chat.ChatLinks
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WebToolsAcceptanceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun webfetchReturnsRealTextAndDoesNotTurnPageLinksIntoSources() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody(
                    "<html><head><title>Real page</title></head><body>Real body " +
                        "<a href=\"https://www.freecodecamp.org/\">unrelated</a></body></html>",
                ),
        )
        server.start()
        try {
            val outcome = WebFetchTool(OkHttpClient()).fetch(server.url("/page").toString())

            assertTrue(outcome.output, outcome.output.startsWith("OK:"))
            assertTrue(outcome.output.contains("Real page"))
            assertTrue(outcome.output.contains("Real body"))
            assertEquals(server.url("/page").toString(), outcome.sourceUrl)
            assertFalse(outcome.output.contains("freecodecamp.org"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun webfetchReturnsHttpStatusWithoutLeakingErrorBodyLinks() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("Forbidden https://www.freecodecamp.org/"),
        )
        server.start()
        try {
            val outcome = WebFetchTool(OkHttpClient()).fetch(server.url("/private").toString())

            assertTrue(outcome.output, outcome.output.startsWith("ERROR: HTTP 403"))
            assertFalse(outcome.output.contains("freecodecamp.org"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun webfetchReportsTimeoutAndRejectsBinaryMedia() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "video/mp4")
                .setBody("not-text"),
        )
        server.start()
        try {
            val tool = WebFetchTool(OkHttpClient())
            val timeout = tool.fetch(server.url("/slow").toString(), timeoutSeconds = 1)
            val binary = tool.fetch(server.url("/movie.mp4").toString())

            assertTrue(timeout.output, timeout.output.contains("timeout"))
            assertTrue(binary.output, binary.output.contains("binary media"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun missingSearchProviderFailsClosedWithRequiredArabicMessage() = runBlocking {
        val executor = SovereignToolKitExecutor(
            workspaceRoot = temp.newFolder("no-search"),
            webSearchProvider = null,
        )

        val result = executor.execute(SovereignToolCall("websearch", mapOf("query" to "Kotlin")))

        assertFalse(result.success)
        assertTrue(result.output.contains(WEB_SEARCH_PROVIDER_MISSING))
    }

    @Test
    fun searchHttpFailureIsNotReportedAsSuccess() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server.start()
        try {
            val provider = object : WebSearchProvider {
                override fun search(query: String, maxResults: Int, apiBaseUrl: String?): String =
                    DuckDuckGoWebSearchProvider(OkHttpClient()).search(query, maxResults, server.url("/").toString())
            }
            val executor = SovereignToolKitExecutor(
                workspaceRoot = temp.newFolder("search-error"),
                http = OkHttpClient(),
                webSearchProvider = provider,
            )
            val result = executor.execute(
                SovereignToolCall(
                    "web_search",
                    mapOf("query" to "Kotlin"),
                ),
            )

            assertTrue(result.output.contains("503"))
            assertTrue(result.output.startsWith("ERROR:"))
            assertFalse(result.success)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun localMemoryAndSessionSearchUseRealStoredTurns() = runBlocking {
        val store = PersistentChatMemoryStore(File(temp.newFolder("memory"), "chat.jsonl"))
        val executor = SovereignToolKitExecutor(temp.newFolder("memory-workspace"), memoryStore = store)

        val saved = executor.execute(
            SovereignToolCall("memory", mapOf("action" to "add", "text" to "Portfolio color is blue")),
        )
        val read = executor.execute(SovereignToolCall("memory", mapOf("action" to "read")))
        val search = executor.execute(SovereignToolCall("session_search", mapOf("query" to "Portfolio")))

        assertTrue(saved.success)
        assertTrue(read.output.contains("Portfolio color is blue"))
        assertTrue(search.output.contains("Portfolio color is blue"))
    }

    @Test
    fun portfolioWriteReadEditCreatesRealOpenableFileMetadata() = runBlocking {
        val root = temp.newFolder("portfolio")
        val executor = SovereignToolKitExecutor(root)
        val html = "<html><body><h1>Portfolio</h1><p>Before</p></body></html>"

        val written = executor.execute(
            SovereignToolCall("write", mapOf("path" to "portfolio.html", "content" to html)),
        )
        val read = executor.execute(SovereignToolCall("read", mapOf("path" to "portfolio.html")))
        val edited = executor.execute(
            SovereignToolCall(
                "edit",
                mapOf(
                    "path" to "portfolio.html",
                    "oldString" to "Before",
                    "newString" to "After",
                ),
            ),
        )

        val file = File(root, "portfolio.html")
        val meta = ChatLinks.fileMeta(file.absolutePath, listOf(root))
        assertTrue(written.success)
        assertTrue(read.success)
        assertTrue(read.output.contains("1: <html>"))
        assertTrue(edited.success)
        assertTrue(file.readText().contains("After"))
        assertEquals(1, executor.fileArtifacts.size)
        assertEquals("portfolio.html", executor.fileArtifacts.single().relativePath)
        assertEquals("text/html", meta?.mimeType)
        assertTrue(meta?.htmlContent?.contains("After") == true)
        assertTrue(written.output.contains(file.absolutePath))
    }
}
