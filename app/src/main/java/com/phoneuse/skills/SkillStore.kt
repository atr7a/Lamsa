package com.phoneuse.skills

import java.io.File

/** User skills on disk, one folder per skill: `<root>/<name>/SKILL.md`. Names are validated, so no path escapes. */
class SkillStore(private val root: File) {
    fun list(): List<Skill> = root.listFiles()
        .orEmpty()
        .mapNotNull { dir ->
            val file = File(dir, FILE)
            if (!file.isFile) return@mapNotNull null
            (SkillParser.parse(file.readText()) as? SkillParser.Result.Ok)?.skill
        }
        .sortedBy { it.name }

    /** Saves [markdown], replacing a skill of the same name, and returns the parse result. */
    fun save(markdown: String): SkillParser.Result {
        val result = SkillParser.parse(markdown)
        if (result is SkillParser.Result.Ok) {
            val dir = File(root, result.skill.name).apply { mkdirs() }
            File(dir, FILE).writeText(markdown)
        }
        return result
    }

    fun delete(name: String): Boolean = list().any { it.name == name } && File(root, name).deleteRecursively()

    private companion object {
        const val FILE = "SKILL.md"
    }
}
