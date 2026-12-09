package com.lamsa.agent.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubResearchEngineTest {

    private val repoJson = """
        {
          "total_count": 1,
          "items": [{
            "full_name": "modelcontextprotocol/servers",
            "description": "MCP reference servers",
            "stargazers_count": 42000,
            "language": "TypeScript",
            "html_url": "https://github.com/modelcontextprotocol/servers"
          }]
        }
    """.trimIndent()

    private val issuesJson = """
        [
          {"number": 42, "title": "Server hangs on initialize", "state": "open",
           "pull_request": {"url": "x"}, "html_url": "https://github.com/m/s/p/42"},
          {"number": 7, "title": "Add pagination", "state": "closed",
           "html_url": "https://github.com/m/s/i/7"}
        ]
    """.trimIndent()

    private fun engine(log: MutableList<String>) = GitHubResearchEngine({ url ->
        log += url
        when {
            "/search/repositories" in url -> repoJson
            "/issues" in url -> issuesJson
            else -> """{"full_name":"modelcontextprotocol/servers","description":"MCP reference servers","stargazers_count":42000,"language":"TypeScript","html_url":"https://github.com/modelcontextprotocol/servers"}"""
        }
    })

    @Test
    fun `search parses repositories and queries the right endpoint`() {
        val log = mutableListOf<String>()
        val repos = engine(log).searchRepositories("mcp servers", 3)
        assertEquals(1, repos.size)
        assertEquals("modelcontextprotocol/servers", repos.single().fullName)
        assertEquals(42000L, repos.single().stars)
        assertTrue(log.single().startsWith("https://api.github.com/search/repositories?q=mcp%20servers"))
    }

    @Test
    fun `issues and pulls are separated`() {
        val items = engine(mutableListOf()).listIssuesAndPulls("m", "s")
        assertEquals(2, items.size)
        assertTrue(items.first().isPullRequest)
        assertEquals(listOf(42L), engine(mutableListOf()).listPullRequests("m", "s").map { it.number })
    }

    @Test
    fun `research digest renders markdown and redacts secrets`() {
        val leaky = GitHubResearchEngine({ url ->
            if ("/issues" in url) {
                issuesJson.replace("Add pagination", "use token ghp_abcdefghijklmnopqrst here")
            } else {
                repoJson
            }
        })
        val report = leaky.research("mcp")
        assertTrue(report.contains("# GitHub research: mcp"))
        assertTrue(report.contains("modelcontextprotocol/servers"))
        assertTrue(report.contains("[PR/open]"))
        assertTrue(!report.contains("ghp_abcdefghijklmnopqrst"))
        assertTrue(report.contains("[REDACTED]"))
    }
}
