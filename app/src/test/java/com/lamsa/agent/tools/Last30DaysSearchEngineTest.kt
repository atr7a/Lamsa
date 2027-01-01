package com.lamsa.agent.tools

import com.lamsa.agent.core.RunEventStatus
import com.lamsa.agent.core.SovereignToolCall
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.time.Instant

class Last30DaysSearchEngineTest {
    @Test
    fun parallelSourcesSurviveOneFailureAndEmitRealSourceEvents() = runBlocking {
        val server = MockWebServer()
        val now = System.currentTimeMillis()
        val recentSeconds = (now - TimeUnit.DAYS.toMillis(1)) / 1000
        val recentIso = Instant.ofEpochMilli(now - TimeUnit.DAYS.toMillis(1)).toString()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/reddit") -> json(
                        """{"data":{"children":[{"data":{"title":"Reddit Kotlin discussion","permalink":"/r/kotlin/comments/1/kotlin","created_utc":$recentSeconds,"score":20,"num_comments":4,"selftext":"native tools"}}]}}""",
                    )
                    path.startsWith("/hn") -> MockResponse().setResponseCode(403).setBody("Forbidden https://www.freecodecamp.org/")
                    path.startsWith("/github/repositories") -> json(
                        """{"items":[{"full_name":"atr7a/Lamsa","html_url":"https://github.com/atr7a/Lamsa","updated_at":"$recentIso","stargazers_count":10,"forks_count":2,"description":"Android agent"}]}""",
                    )
                    path.startsWith("/github/issues") -> json("""{"items":[]}""")
                    path.startsWith("/github/repos/") -> json(
                        """[{"tag_name":"v1.0.0","html_url":"https://github.com/atr7a/Lamsa/releases/v1.0.0","published_at":"$recentIso","body":"release"}]""",
                    )
                    path.startsWith("/arxiv") -> MockResponse()
                        .setHeader("Content-Type", "application/atom+xml")
                        .setBody(
                            "<feed><entry><id>https://arxiv.org/abs/1234.5678</id><title>Recent Kotlin research</title>" +
                                "<published>$recentIso</published><summary>Local agent architecture</summary></entry></feed>",
                        )
                    path.startsWith("/polymarket") -> json(
                        """[{"title":"Crypto prediction","slug":"crypto-prediction","startDate":"$recentIso","volume":"125"}]""",
                    )
                    else -> MockResponse().setResponseCode(404).setBody("not found")
                }
            }
        }
        server.start()
        try {
            val engine = Last30DaysSearchEngine(
                http = OkHttpClient(),
                endpoints = Last30DaysEndpoints(
                    reddit = server.url("/reddit").toString(),
                    hackerNews = server.url("/hn").toString(),
                    githubRepositories = server.url("/github/repositories").toString(),
                    githubIssues = server.url("/github/issues").toString(),
                    githubReleases = server.url("/github/repos").toString(),
                    arxiv = server.url("/arxiv").toString(),
                    polymarket = server.url("/polymarket").toString(),
                ),
                clock = { now },
            )
            val outcome = engine.search("crypto vs Kotlin", mode = "compare")

            assertTrue(outcome.output, outcome.success)
            assertTrue(outcome.output, outcome.items.any { it.source == "reddit" })
            assertTrue(outcome.output, outcome.items.any { it.source == "github" })
            assertTrue(outcome.output, outcome.items.any { it.title.contains("v1.0.0") })
            assertTrue(outcome.output, outcome.items.any { it.source == "arxiv" })
            assertTrue(outcome.output, outcome.items.any { it.source == "polymarket" })
            val hnEvent = outcome.events.single { it.id == "last30days-hackernews" }
            assertEquals(RunEventStatus.FAILED, hnEvent.status)
            assertTrue(hnEvent.output.orEmpty().contains("HTTP 403"))
            assertTrue(outcome.output.contains("HTTP 403"))
            assertFalse(outcome.output.contains("freecodecamp.org"))
            assertTrue(outcome.events.none { it.links.any { link -> link.contains("freecodecamp.org") } })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun reciprocalRankFusionDeduplicatesUrlsAndCombinesSources() {
        val first = Last30DaysItem("Shared title", "https://example.com/story?utm_source=reddit", "reddit", engagement = 4)
        val duplicate = Last30DaysItem("Shared title", "https://example.com/story", "hackernews", engagement = 9)
        val merged = Last30DaysSearchEngine.mergeRanked(
            listOf(
                Last30DaysSourceResult("reddit", listOf(first)),
                Last30DaysSourceResult("hackernews", listOf(duplicate)),
            ),
            now = System.currentTimeMillis(),
        )

        assertEquals(1, merged.size)
        assertEquals(setOf("reddit", "hackernews"), merged.single().sources.toSet())
        assertEquals(9L, merged.single().engagement)
        assertTrue(merged.single().score > 0.0)
    }

    @Test
    fun automaticTriggerHonorsExplicitRecencyComparisonAndMissingPaidKey() {
        assertTrue(Last30DaysSearchEngine.hasExplicitLast30DaysIntent("what are people saying in the last 30 days?"))
        assertTrue(Last30DaysSearchEngine.hasExplicitLast30DaysIntent("Kotlin vs Swift"))
        assertTrue(Last30DaysSearchEngine.shouldTriggerAutomatically("Kotlin", hasPaidSearchKey = false))
        assertFalse(Last30DaysSearchEngine.shouldTriggerAutomatically("Kotlin", hasPaidSearchKey = true))
        assertTrue(Last30DaysSearchEngine.shouldTriggerAutomatically("Kotlin vs Swift", hasPaidSearchKey = true))
    }

    @Test
    fun dispatcherRegistersLast30DaysAndReturnsSourceFailures() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(403).setBody("Forbidden https://www.freecodecamp.org/")
        }
        server.start()
        val root = java.nio.file.Files.createTempDirectory("lamsa-last30days").toFile()
        try {
            val engine = Last30DaysSearchEngine(
                http = OkHttpClient(),
                endpoints = Last30DaysEndpoints(
                    reddit = server.url("/reddit").toString(),
                    hackerNews = server.url("/hn").toString(),
                    githubRepositories = server.url("/github/repositories").toString(),
                    githubIssues = server.url("/github/issues").toString(),
                    githubReleases = server.url("/github/repos").toString(),
                    arxiv = server.url("/arxiv").toString(),
                    polymarket = server.url("/polymarket").toString(),
                ),
            )
            val executor = SovereignToolKitExecutor(
                workspaceRoot = root,
                webSearchProvider = null,
                last30DaysEngine = engine,
            )
            val result = executor.execute(SovereignToolCall("last30days", mapOf("query" to "Kotlin")))

            assertFalse(result.success)
            assertTrue(result.output.contains("HTTP 403"))
            assertTrue(result.runEvents.isNotEmpty())
            assertTrue(result.runEvents.all { it.status == RunEventStatus.FAILED })
            assertFalse(result.output.contains("freecodecamp.org"))
        } finally {
            server.shutdown()
            root.deleteRecursively()
        }
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
}
