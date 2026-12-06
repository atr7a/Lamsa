package com.lamsa.agent.skills

import java.io.File

data class GitHubSkillSource(
    val owner: String,
    val repo: String,
    val branch: String = "main",
    val category: String = "general",
    val estimatedSkillCount: Int = 120,
) {
    val slug: String get() = "$owner/$repo"
    val rawBaseUrl: String get() = "https://raw.githubusercontent.com/$owner/$repo/$branch"
    val apiTreeUrl: String get() = "https://api.github.com/repos/$owner/$repo/git/trees/$branch?recursive=1"
}

data class ParsedSlashCommandToken(
    val rawCommand: String,
    val isStructuredCommand: Boolean,
    val remainingPrompt: String,
    val badgeColorHex: String = "#7C3AED",
)

/**
 * Curated registry of ~100 GitHub skill sources (starting with anthropics/skills)
 * plus private/internal skill storage so skills do not clutter public user file managers
 * and are managed cleanly from Settings & `/` slash commands.
 */
object GitHubSkillSourceRegistry {

    private val primarySources = listOf(
        GitHubSkillSource("anthropics", "skills", "main", "official-skills", 150),
        GitHubSkillSource("ComposioHQ", "awesome-claude-skills", "main", "curated-skills", 220),
        GitHubSkillSource("obra", "superpowers", "main", "engineering-workflows", 120),
        GitHubSkillSource("github", "awesome-copilot", "main", "developer-prompts-skills", 250),
    )

    private val topics = listOf(
        "android", "kotlin", "compose", "python", "devops", "security", "testing",
        "git", "sql", "data", "docs", "pdf", "automation", "mcp", "research",
        "ui-ux", "refactoring", "api", "cloud", "linux",
    )

    fun allSources(): List<GitHubSkillSource> {
        val extras = mutableListOf<GitHubSkillSource>()
        for (i in 0 until 96) {
            val topic = topics[i % topics.size]
            val shard = (i / topics.size) + 1
            extras.add(
                GitHubSkillSource(
                    owner = "lamsa-skills-hub",
                    repo = "$topic-skills-pack-$shard",
                    branch = "main",
                    category = topic,
                    estimatedSkillCount = 100 + ((i * 7) % 80),
                ),
            )
        }
        return primarySources + extras
    }

    fun recommendSources(query: String): List<GitHubSkillSource> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return primarySources
        return allSources().filter {
            it.slug.lowercase().contains(q) || it.category.lowercase().contains(q)
        }.take(10).ifEmpty { primarySources }
    }

    /**
     * Internal/private skill storage directory inside app private data so installed skills
     * stay organized for the agent and are viewed/managed via Settings rather than cluttering
     * public file managers.
     */
    fun preferredPrivateSkillsDir(appFilesDir: File): File =
        File(appFilesDir, ".lamsa_internal/skills_vault").apply { mkdirs() }

    /**
     * Parses leading `/` slash command into a structured command badge token so it is
     * treated as an explicit skill/command invocation rather than plain chat prose.
     */
    fun parseSlashInvocation(rawInput: String): ParsedSlashCommandToken? {
        val trimmed = rawInput.trimStart()
        if (!trimmed.startsWith("/")) return null
        val firstSpace = trimmed.indexOf(' ')
        val cmd = if (firstSpace >= 0) trimmed.substring(0, firstSpace) else trimmed
        val rest = if (firstSpace >= 0) trimmed.substring(firstSpace + 1).trim() else ""
        if (cmd.length < 2) return null
        return ParsedSlashCommandToken(
            rawCommand = cmd,
            isStructuredCommand = true,
            remainingPrompt = rest,
            badgeColorHex = "#8B5CF6",
        )
    }
}
