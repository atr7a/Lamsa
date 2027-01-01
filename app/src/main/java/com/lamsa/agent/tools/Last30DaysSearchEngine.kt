package com.lamsa.agent.tools

import com.lamsa.agent.core.RunEvent
import com.lamsa.agent.core.RunEventKind
import com.lamsa.agent.core.RunEventStatus
import com.lamsa.agent.core.runEventDomains
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import javax.net.ssl.SSLException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ln

data class Last30DaysEndpoints(
    val reddit: String = "https://www.reddit.com/search.json",
    val hackerNews: String = "https://hn.algolia.com/api/v1/search_by_date",
    val githubRepositories: String = "https://api.github.com/search/repositories",
    val githubIssues: String = "https://api.github.com/search/issues",
    val githubReleases: String = "https://api.github.com/repos",
    val arxiv: String = "https://export.arxiv.org/api/query",
    val polymarket: String = "https://gamma-api.polymarket.com/public/events",
)

data class Last30DaysItem(
    val title: String,
    val url: String,
    val source: String,
    val publishedAt: Long = 0L,
    val engagement: Long = 0L,
    val snippet: String = "",
    val score: Double = 0.0,
    val sources: List<String> = emptyList(),
)

data class Last30DaysSourceResult(
    val source: String,
    val items: List<Last30DaysItem> = emptyList(),
    val error: String? = null,
)

data class Last30DaysSearchOutcome(
    val output: String,
    val items: List<Last30DaysItem>,
    val events: List<RunEvent>,
) {
    val success: Boolean get() = items.isNotEmpty()
}

/** Keyless, read-only public-source discovery for the last 30 days. */
class Last30DaysSearchEngine(
    private val http: OkHttpClient = OkHttpClient(),
    private val endpoints: Last30DaysEndpoints = Last30DaysEndpoints(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun search(query: String, mode: String = "brief"): Last30DaysSearchOutcome {
        val cleanQuery = query.trim()
        val now = clock()
        if (cleanQuery.isEmpty()) {
            val event = sourceEvent("query", "ERROR: query is required", emptyList(), now)
            return Last30DaysSearchOutcome("ERROR: query is required", emptyList(), listOf(event))
        }
        val cutoff = now - THIRTY_DAYS_MS
        val calls = mutableListOf<suspend () -> Last30DaysSourceResult>(
            { source("reddit") { fetchReddit(cleanQuery, cutoff, now) } },
            { source("hackernews") { fetchHackerNews(cleanQuery, cutoff, now) } },
            { source("github") { fetchGitHub(cleanQuery, cutoff, now) } },
            { source("arxiv") { fetchArxiv(cleanQuery, cutoff, now) } },
        )
        if (isRelevantToPolymarket(cleanQuery)) {
            calls += { source("polymarket") { fetchPolymarket(cleanQuery, cutoff, now) } }
        }
        val sourceResults = supervisorScope {
            calls.map { call -> async(Dispatchers.IO) { call() } }.map { it.await() }
        }
        val items = mergeRanked(sourceResults, now)
        val events = sourceResults.map { result ->
            sourceEvent(result.source, result.error ?: "OK: ${result.items.size} results", result.items, now)
        }
        val output = buildString {
            if (items.isEmpty()) {
                appendLine("ERROR: No last-30-days results for '$cleanQuery'.")
            } else {
                appendLine("OK: Last 30 days ($mode) for '$cleanQuery': ${items.size} unique results")
            }
            sourceResults.forEach { result ->
                appendLine("SOURCE ${result.source}: ${result.error ?: "OK ${result.items.size}"}")
            }
            items.forEach { item ->
                appendLine("• ${item.title} [${item.sources.joinToString("+")}] score=${"%.3f".format(item.score)} ${item.url}")
            }
        }
        return Last30DaysSearchOutcome(output.trim(), items, events)
    }

    private suspend fun source(name: String, block: suspend () -> List<Last30DaysItem>): Last30DaysSourceResult = try {
        Last30DaysSourceResult(name, block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Last30DaysSourceResult(name, error = error.message ?: error::class.simpleName ?: "source failed")
    }

    private suspend fun fetchReddit(query: String, cutoff: Long, now: Long): List<Last30DaysItem> {
        val url = endpoint(
            endpoints.reddit,
            mapOf(
                "q" to query,
                "sort" to "new",
                "t" to "month",
                "limit" to "10",
                "raw_json" to "1",
            ),
        )
        val root = JSONObject(get(url, "application/json"))
        val children = root.optJSONObject("data")?.optJSONArray("children") ?: return emptyList()
        return children.toJsonObjects().mapNotNull { element ->
            val data = element.optJSONObject("data") ?: element
            val permalink = data.optString("permalink")
            val link = when {
                permalink.startsWith("http") -> permalink
                permalink.isNotBlank() -> "https://www.reddit.com$permalink"
                else -> data.optString("url")
            }
            if (link.isBlank()) return@mapNotNull null
            val published = data.optLong("created_utc") * 1000L
            if (!inWindow(published, cutoff, now)) return@mapNotNull null
            Last30DaysItem(
                title = data.optString("title").ifBlank { "Reddit discussion" },
                url = link,
                source = "reddit",
                publishedAt = published,
                engagement = data.optLong("score") + data.optLong("num_comments") * 2L,
                snippet = data.optString("selftext").take(500),
            )
        }
    }

    private suspend fun fetchHackerNews(query: String, cutoff: Long, now: Long): List<Last30DaysItem> {
        val url = endpoint(
            endpoints.hackerNews,
            mapOf(
                "query" to query,
                "tags" to "story",
                "numericFilters" to "created_at_i>$cutoff",
                "hitsPerPage" to "10",
            ),
        )
        val root = JSONObject(get(url, "application/json"))
        return root.optJSONArray("hits").orEmptyArray().toJsonObjects().mapNotNull { element ->
            val hit = element as? JSONObject ?: return@mapNotNull null
            val id = hit.optString("objectID")
            val link = hit.optString("url").ifBlank {
                if (id.isBlank()) "" else "https://news.ycombinator.com/item?id=$id"
            }
            if (link.isBlank()) return@mapNotNull null
            val published = hit.optLong("created_at_i") * 1000L
            if (!inWindow(published, cutoff, now)) return@mapNotNull null
            Last30DaysItem(
                title = hit.optString("title").ifBlank { "Hacker News story $id" },
                url = link,
                source = "hackernews",
                publishedAt = published,
                engagement = hit.optLong("points") + hit.optLong("num_comments") * 2L,
                snippet = "by ${hit.optString("author")}",
            )
        }
    }

    private suspend fun fetchGitHub(query: String, cutoff: Long, now: Long): List<Last30DaysItem> {
        val repositories = JSONObject(
            get(
                endpoint(
                    endpoints.githubRepositories,
                    mapOf("q" to query, "sort" to "updated", "order" to "desc", "per_page" to "10"),
                ),
                "application/vnd.github+json",
            ),
        ).optJSONArray("items").orEmptyArray()
        val issues = JSONObject(
            get(
                endpoint(
                    endpoints.githubIssues,
                    mapOf("q" to query, "sort" to "updated", "order" to "desc", "per_page" to "10"),
                ),
                "application/vnd.github+json",
            ),
        ).optJSONArray("items").orEmptyArray()
        val repoItems = repositories.toJsonObjects().mapNotNull { element ->
            val repo = element as? JSONObject ?: return@mapNotNull null
            itemFromJson(
                source = "github",
                title = repo.optString("full_name").ifBlank { repo.optString("name") },
                url = repo.optString("html_url"),
                published = parseDate(repo.optString("updated_at").ifBlank { repo.optString("created_at") }),
                engagement = repo.optLong("stargazers_count") + repo.optLong("forks_count"),
                snippet = repo.optString("description"),
                cutoff = cutoff,
                now = now,
            )
        }
        val issueItems = issues.toJsonObjects().mapNotNull { element ->
            val issue = element as? JSONObject ?: return@mapNotNull null
            itemFromJson(
                source = "github",
                title = issue.optString("title"),
                url = issue.optString("html_url"),
                published = parseDate(issue.optString("updated_at").ifBlank { issue.optString("created_at") }),
                engagement = issue.optLong("comments"),
                snippet = "GitHub issue: ${issue.optString("state")}",
                cutoff = cutoff,
                now = now,
            )
        }
        val releaseItems = repositories.toJsonObjects().firstOrNull()?.let { repository ->
            val fullName = repository.optString("full_name")
            if (fullName.isBlank()) return@let null
            try {
                val releases = JSONArray(
                    get(
                        endpoint(
                            "${endpoints.githubReleases.trimEnd('/')}/$fullName/releases",
                            mapOf("per_page" to "5"),
                        ),
                        "application/vnd.github+json",
                    ),
                )
                releases.toJsonObjects().mapNotNull { release ->
                    itemFromJson(
                        source = "github",
                        title = "$fullName ${release.optString("tag_name")}".trim(),
                        url = release.optString("html_url"),
                        published = parseDate(release.optString("published_at").ifBlank { release.optString("created_at") }),
                        engagement = 0L,
                        snippet = release.optString("body"),
                        cutoff = cutoff,
                        now = now,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                emptyList()
            }
        }.orEmpty()
        return repoItems + issueItems + releaseItems
    }

    private suspend fun fetchArxiv(query: String, cutoff: Long, now: Long): List<Last30DaysItem> {
        val url = endpoint(
            endpoints.arxiv,
            mapOf(
                "search_query" to "all:${query.replace(" ", "+")}",
                "sortBy" to "submittedDate",
                "sortOrder" to "descending",
                "max_results" to "10",
            ),
        )
        val document = newXmlParser().parse(InputSource(StringReader(get(url, "application/atom+xml"))))
        val entries = document.getElementsByTagName("entry")
        return (0 until entries.length).mapNotNull { index ->
            val entry = entries.item(index) as? org.w3c.dom.Element ?: return@mapNotNull null
            val link = entry.childText("id")
            val published = parseDate(entry.childText("published"))
            if (link.isBlank() || !inWindow(published, cutoff, now)) return@mapNotNull null
            Last30DaysItem(
                title = entry.childText("title").replace(Regex("\\s+"), " ").trim(),
                url = link,
                source = "arxiv",
                publishedAt = published,
                snippet = entry.childText("summary").take(500),
            )
        }
    }

    private suspend fun fetchPolymarket(query: String, cutoff: Long, now: Long): List<Last30DaysItem> {
        val root = get(
            endpoint(endpoints.polymarket, mapOf("limit" to "10", "order" to "newest")),
            "application/json",
        )
        val array = when {
            root.trimStart().startsWith("[") -> JSONArray(root)
            else -> JSONObject(root).optJSONArray("data")
                ?: JSONObject(root).optJSONArray("events")
                ?: JSONArray()
        }
        return array.toJsonObjects().mapNotNull { element ->
            val event = element as? JSONObject ?: return@mapNotNull null
            val slug = event.optString("slug")
            val link = event.optString("url").ifBlank {
                when {
                    slug.isNotBlank() -> "https://polymarket.com/event/$slug"
                    event.optString("id").isNotBlank() -> "https://polymarket.com/event/${event.optString("id")}"
                    else -> ""
                }
            }
            if (link.isBlank()) return@mapNotNull null
            val published = parseDate(event.optString("startDate").ifBlank { event.optString("endDate") })
            if (!inWindow(published, cutoff, now)) return@mapNotNull null
            Last30DaysItem(
                title = event.optString("title").ifBlank { event.optString("question") }.ifBlank { "Polymarket event" },
                url = link,
                source = "polymarket",
                publishedAt = published,
                engagement = event.optString("volume").toDoubleOrNull()?.toLong().orZero(),
                snippet = "Public prediction market event",
            )
        }
    }

    private fun itemFromJson(
        source: String,
        title: String,
        url: String,
        published: Long,
        engagement: Long,
        snippet: String,
        cutoff: Long,
        now: Long,
    ): Last30DaysItem? {
        if (url.isBlank() || !inWindow(published, cutoff, now)) return null
        return Last30DaysItem(title.ifBlank { "GitHub result" }, url, source, published, engagement, snippet.take(500))
    }

    private suspend fun get(url: String, accept: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", "LamsaAndroid/0.5 (public last-30-days text research)")
            .get()
            .build()
        try {
            withTimeout(15_000L) {
                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw Last30DaysHttpException(response.code, errorPreview(body))
                    }
                    body
                }
            }
        } catch (error: Last30DaysHttpException) {
            throw error
        } catch (error: TimeoutCancellationException) {
            throw Last30DaysHttpException("timeout")
        } catch (error: CancellationException) {
            throw error
        } catch (error: SSLException) {
            throw Last30DaysHttpException("TLS: ${error.message ?: "TLS failure"}")
        } catch (error: Exception) {
            throw Last30DaysHttpException("${error::class.simpleName}: ${error.message ?: "network failure"}")
        }
    }

    private fun endpoint(base: String, params: Map<String, String>): String {
        val builder = base.toHttpUrl().newBuilder()
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private fun newXmlParser() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newDocumentBuilder()

    private fun org.w3c.dom.Element.childText(tag: String): String =
        getElementsByTagName(tag).item(0)?.textContent.orEmpty()

    private fun parseDate(value: String): Long = value.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
            ?: runCatching { it.toLong() * if (it.length <= 10) 1000L else 1L }.getOrNull()
            ?: 0L
    } ?: 0L

    private fun inWindow(published: Long, cutoff: Long, now: Long): Boolean =
        published == 0L || published in cutoff..now

    private fun isRelevantToPolymarket(query: String): Boolean =
        Regex("crypto|bitcoin|ethereum|politimarket|polymarket|president|election|market|توقعات|انتخابات|عملة", RegexOption.IGNORE_CASE)
            .containsMatchIn(query)

    private fun sourceEvent(source: String, output: String, items: List<Last30DaysItem>, now: Long): RunEvent {
        val links = items.map { it.url }
        return RunEvent(
            id = "last30days-$source",
            kind = RunEventKind.SEARCH,
            title = "Last 30 days: $source",
            subtitle = output,
            status = if (output.startsWith("OK:")) RunEventStatus.OK else RunEventStatus.FAILED,
            output = output,
            domains = runEventDomains(links),
            links = links,
            timestampMs = now,
            phase = "last30days",
        )
    }

    companion object {
        private const val THIRTY_DAYS_MS = 30L * 24L * 60L * 60L * 1000L

        fun hasExplicitLast30DaysIntent(query: String): Boolean {
            val clean = query.trim()
            return Regex(
                "last\\s+30\\s+days|past\\s+30\\s+days|last\\s+month|آراء\\s+الناس|what\\s+people\\s+think|نقاشات\\s+آخر\\s+30",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(clean) || Regex("\\b[\\p{L}\\p{N}]+\\s+vs\\.?\\s+[\\p{L}\\p{N}]+\\b", RegexOption.IGNORE_CASE)
                .containsMatchIn(clean)
        }

        fun shouldTriggerAutomatically(query: String, hasPaidSearchKey: Boolean = false): Boolean =
            !hasPaidSearchKey || hasExplicitLast30DaysIntent(query)

        fun mergeRanked(sourceResults: List<Last30DaysSourceResult>, now: Long = System.currentTimeMillis()): List<Last30DaysItem> {
            data class Candidate(
                var item: Last30DaysItem,
                var score: Double = 0.0,
                val sources: MutableSet<String> = linkedSetOf(),
            )
            val candidates = linkedMapOf<String, Candidate>()
            sourceResults.forEach { source ->
                source.items.forEachIndexed { index, item ->
                    val key = normalizeKey(item)
                    val current = candidates[key]
                    if (current == null) {
                        candidates[key] = Candidate(
                            item = item.copy(sources = listOf(source.source)),
                            score = rrf(index),
                            sources = linkedSetOf(source.source),
                        )
                    } else {
                        current.score += rrf(index)
                        current.sources += source.source
                        if (item.engagement > current.item.engagement) current.item = item
                    }
                }
            }
            return candidates.values.map { candidate ->
                val recency = if (candidate.item.publishedAt == 0L) 0.0 else {
                    val ageDays = ((now - candidate.item.publishedAt).coerceAtLeast(0L)).toDouble() / THIRTY_DAYS_MS
                    (1.0 - ageDays.coerceIn(0.0, 1.0)) * 0.05
                }
                val engagement = ln(1.0 + candidate.item.engagement.coerceAtLeast(0L)) * 0.01
                candidate.item.copy(
                    score = candidate.score + recency + engagement,
                    sources = candidate.sources.toList(),
                )
            }.sortedWith(compareByDescending<Last30DaysItem> { it.score }.thenByDescending { it.engagement }).take(20)
        }

        fun normalizeKey(item: Last30DaysItem): String {
            val normalizedUrl = runCatching { normalizeUrl(item.url) }.getOrNull()
            return normalizedUrl?.ifBlank { null } ?: normalizeTitle(item.title)
        }

        fun normalizeUrl(value: String): String {
            val uri = URI(value.trim())
            val scheme = uri.scheme?.lowercase() ?: return value
            val host = uri.host?.lowercase() ?: return value
            val path = uri.rawPath?.trimEnd('/')?.ifEmpty { "/" }.orEmpty()
            val query = uri.rawQuery.orEmpty().split('&')
                .filter { it.isNotBlank() }
                .filterNot { it.substringBefore('=').lowercase().startsWith("utm_") }
                .sorted()
                .joinToString("&")
            return "$scheme://$host$path${if (query.isBlank()) "" else "?$query"}"
        }

        private fun normalizeTitle(value: String): String = value.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        private fun rrf(rank: Int): Double = 1.0 / (60.0 + rank + 1)
        private fun JSONArray?.orEmptyArray(): JSONArray = this ?: JSONArray()
        private fun Long?.orZero(): Long = this ?: 0L
    }

    private class Last30DaysHttpException : Exception {
        constructor(code: Int, body: String) : super("HTTP $code: $body")
        constructor(message: String) : super(message)
    }
}

private fun JSONArray.toJsonObjects(): List<JSONObject> = buildList {
    for (index in 0 until length()) {
        (opt(index) as? JSONObject)?.let { add(it) }
    }
}
