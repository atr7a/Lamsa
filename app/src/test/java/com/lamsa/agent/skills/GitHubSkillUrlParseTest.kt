package com.lamsa.agent.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubSkillUrlParseTest {
    @Test
    fun repoRootBecomesSkillMdOnMain() {
        val parsed = GitHubSkillSourceRegistry.parseGitHubSkillUrl("https://github.com/anthropics/skills")
        requireNotNull(parsed)
        assertEquals("anthropics/skills", parsed.repo)
        assertEquals("main", parsed.branch)
        assertEquals("SKILL.md", parsed.skillPath)
    }

    @Test
    fun blobUrlKeepsBranchAndPath() {
        val parsed = GitHubSkillSourceRegistry.parseGitHubSkillUrl(
            "https://github.com/anthropics/skills/blob/main/skills/pdf/SKILL.md",
        )
        requireNotNull(parsed)
        assertEquals("main", parsed.branch)
        assertEquals("skills/pdf/SKILL.md", parsed.skillPath)
        assertEquals("pdf", parsed.slug)
    }

    @Test
    fun rawUrlIsAccepted() {
        val parsed = GitHubSkillSourceRegistry.parseGitHubSkillUrl(
            "https://raw.githubusercontent.com/anthropics/skills/main/skills/docx/SKILL.md",
        )
        requireNotNull(parsed)
        assertEquals("anthropics/skills", parsed.repo)
        assertEquals("skills/docx/SKILL.md", parsed.skillPath)
        assertEquals("docx", parsed.slug)
    }

    @Test
    fun rejectsNonGithub() {
        assertNull(GitHubSkillSourceRegistry.parseGitHubSkillUrl("https://example.com/SKILL.md"))
        assertNull(GitHubSkillSourceRegistry.parseGitHubSkillUrl("not a url"))
    }
}
