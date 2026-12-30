package com.lamsa.agent.skills

/** Reads a link the user gave into what to fetch: a single SKILL.md file, or a GitHub repository to search. */
object SkillLinks {
    data class Repo(val owner: String, val name: String, val branch: String?, val path: String)

    private val repoLink = Regex(
        """^https://github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?(?:/(?:tree|blob)/([^/]+)(?:/(.+))?)?$""",
    )

    private fun clean(url: String) = url.trim().substringBefore('#').substringBefore('?').removeSuffix("/")

    fun repo(url: String): Repo? {
        val m = repoLink.matchEntire(clean(url)) ?: return null
        return Repo(m.groupValues[1], m.groupValues[2], m.groupValues[3].ifEmpty { null }, m.groupValues[4])
    }

    /** The raw address when [url] points at one SKILL.md file, else null. */
    fun directFile(url: String): String? {
        val u = clean(url)
        if (!u.startsWith("https://") || !u.endsWith(".md", ignoreCase = true)) return null
        val r = repo(u) ?: return u
        val branch = r.branch ?: return null
        return "https://raw.githubusercontent.com/${r.owner}/${r.name}/$branch/${r.path}"
    }

    /** The SKILL.md paths in [paths] that lie at or below [under]. */
    fun skillFiles(paths: List<String>, under: String): List<String> = paths.filter { p ->
        p.substringAfterLast('/').equals("SKILL.md", ignoreCase = true) &&
            (under.isEmpty() || p == under || p.startsWith("$under/"))
    }
}
