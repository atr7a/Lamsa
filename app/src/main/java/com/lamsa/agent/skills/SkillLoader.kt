package com.lamsa.agent.skills

import java.io.File

/**
 * Dynamic Agent Skills loader implementing Progressive Disclosure from SKILL.md files.
 * Users can drop new skill folders (containing SKILL.md) into the skills directory
 * without rebuilding or updating the APK.
 */
data class LoadedSkill(
    val name: String,
    val description: String,
    val triggers: List<String>,
    val instructions: String,
    val sourcePath: String,
)

class SkillLoader(private val skillsRoot: File) {

    fun loadAll(): List<LoadedSkill> {
        if (!skillsRoot.exists() || !skillsRoot.isDirectory) return emptyList()
        return skillsRoot.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val md = File(dir, "SKILL.md")
                if (md.exists() && md.isFile) parseSkillMarkdown(md.readText(Charsets.UTF_8), md.path) else null
            }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    /**
     * WP-4 on-demand skill catalog: every installed skill with its one-line description, for [AgentPrompt].
     * At most [max] entries, so a big skills vault cannot blow up the system prompt.
     */
    fun catalog(max: Int = 24): List<LoadedSkill> = loadAll().take(max)

    fun matchForPrompt(userPrompt: String, maxSkills: Int = 6): List<LoadedSkill> {
        val lower = userPrompt.lowercase()
        return loadAll()
            .filter { skill ->
                skill.triggers.any { t -> t.isNotBlank() && lower.contains(t.lowercase()) } ||
                    lower.contains(skill.name.lowercase())
            }
            .take(maxSkills)
    }

    companion object {

        /**
         * Merged progressive-disclosure catalog over several roots (primary first), deduped by name.
         * The agent prompt uses this so a skill installed from the Skills Vault
         * (`.lamsa_internal/skills_vault`) is invocable, not just visible.
         */
        fun mergedCatalog(roots: List<File>, max: Int = 24): List<LoadedSkill> {
            val seen = HashSet<String>()
            val out = ArrayList<LoadedSkill>(max)
            for (root in roots) {
                for (skill in SkillLoader(root).loadAll()) {
                    if (seen.add(skill.name.lowercase())) {
                        out += skill
                        if (out.size >= max) return out
                    }
                }
            }
            return out
        }

        fun parseSkillMarkdown(raw: String, sourcePath: String = "SKILL.md"): LoadedSkill {
            val trimmed = raw.trimStart()
            var name = File(sourcePath).parentFile?.name ?: "unnamed-skill"
            var description = ""
            val triggers = mutableListOf<String>()
            var body = raw

            if (trimmed.startsWith("---")) {
                val endIdx = trimmed.indexOf("\n---", startIndex = 3)
                if (endIdx > 0) {
                    val frontmatter = trimmed.substring(3, endIdx).trim()
                    body = trimmed.substring(endIdx + 4).trim()
                    frontmatter.lines().forEach { line ->
                        val parts = line.split(":", limit = 2)
                        if (parts.size == 2) {
                            val key = parts[0].trim().lowercase()
                            val value = parts[1].trim().removeSurrounding("\"").removeSurrounding("'")
                            when (key) {
                                "name" -> if (value.isNotBlank()) name = value
                                "description" -> description = value
                                "triggers" -> value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach(triggers::add)
                            }
                        }
                    }
                }
            }
            return LoadedSkill(
                name = name,
                description = description,
                triggers = triggers,
                instructions = body,
                sourcePath = sourcePath,
            )
        }
    }
}
