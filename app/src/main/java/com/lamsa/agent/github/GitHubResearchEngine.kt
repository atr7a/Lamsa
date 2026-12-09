package com.lamsa.agent.github

import com.lamsa.agent.security.SecretRedactor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Stage-5 GitHub research unit (spec §16): reads public repositories, issues and pull requests
 * over the REST API through an injected [fetch] (OkHttp on device, a fake in tests). Output is
 * redacted before it is returned, because repository content is untrusted data.
 */
class GitHubResearchEngine(
    private val fetch: (String) -> String,
    private val baseUrl: String = "https://api.github.com",
) {
    private val json = Json { ignoreUnknownKeys = true }

    data class RepoSummary(
        val fullName: String,
        val description: String,
        val stars: Long,
        val language: String,
        val url: String,
    )

    data class IssueSummary(
        val number: Long,
        val title: String,
        val state: String,
        val isPullRequest: Boolean,
        val url: String,
    )

    fun searchRepositories(query: String, limit: Int = 5): List<RepoSummary> {
        val body = fetch("$baseUrl/search/repositories?q=${encode(query)}&per_page=$limit")
        return ((json.parseToJsonElement(body) as? JsonObject)?.get("items") as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { toRepo(it) }
            .orEmpty()
    }

    fun repoOverview(owner: String, repo: String): RepoSummary =
        toRepo(parseObject(fetch("$baseUrl/repos/$owner/$repo")))
            ?: throw IllegalArgumentException("repository payload incomplete for $owner/$repo")

    /** Issues and pull requests, newest first (the API returns both on /issues). */
    fun listIssuesAndPulls(owner: String, repo: String, limit: Int = 10): List<IssueSummary> {
        val body = fetch("$baseUrl/repos/$owner/$repo/issues?state=all&per_page=$limit")
        return (json.parseToJsonElement(body) as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { o ->
                val number = (o["number"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                IssueSummary(
                    number = number,
                    title = (o["title"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    state = (o["state"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    isPullRequest = o["pull_request"] != null,
                    url = (o["html_url"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                )
            }
            .orEmpty()
    }

    fun listPullRequests(owner: String, repo: String, limit: Int = 10): List<IssueSummary> =
        listIssuesAndPulls(owner, repo, limit).filter { it.isPullRequest }

    /** One markdown research digest: matching repos with their top items. */
    fun research(topic: String, repoLimit: Int = 3, issuesPerRepo: Int = 3): String {
        val repos = searchRepositories(topic, repoLimit)
        val sb = StringBuilder()
        sb.appendLine("# GitHub research: $topic")
        sb.appendLine()
        if (repos.isEmpty()) {
            sb.appendLine("(no repositories matched)")
            return SecretRedactor.redact(sb.toString())
        }
        for (repo in repos) {
            val meta = listOfNotNull(
                "★${repo.stars}",
                repo.language.takeIf { it.isNotBlank() }?.let { "· $it" },
            ).joinToString(" ")
            sb.appendLine("## ${repo.fullName} $meta")
            if (repo.description.isNotBlank()) sb.appendLine(repo.description)
            val pulls = runCatching {
                val (owner, name) = repo.fullName.split("/", limit = 2).map { it.trim() }.let { it[0] to (it.getOrNull(1) ?: "") }
                listIssuesAndPulls(owner, name, limit = issuesPerRepo)
            }.getOrDefault(emptyList())
            if (pulls.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("Top items:")
                pulls.forEach { item ->
                    val kind = if (item.isPullRequest) "PR" else "issue"
                    sb.appendLine("- #${item.number} [$kind/${item.state}] ${item.title}")
                }
            }
            sb.appendLine()
        }
        return SecretRedactor.redact(sb.toString().trim() + "\n")
    }

    private fun toRepo(o: JsonObject): RepoSummary? {
        val fullName = (o["full_name"] as? JsonPrimitive)?.contentOrNull ?: return null
        return RepoSummary(
            fullName = fullName,
            description = (o["description"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            stars = (o["stargazers_count"] as? JsonPrimitive)?.longOrNull ?: 0L,
            language = (o["language"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            url = (o["html_url"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        )
    }

    private fun parseObject(body: String): JsonObject =
        json.parseToJsonElement(body) as? JsonObject ?: JsonObject(emptyMap())

    private fun encode(raw: String): String =
        java.net.URLEncoder.encode(raw, Charsets.UTF_8).replace("+", "%20")
}
