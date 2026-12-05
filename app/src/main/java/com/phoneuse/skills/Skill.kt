package com.phoneuse.skills

/** A task playbook in the Agent Skills format: `SKILL.md` with `name` and `description` front matter. */
data class Skill(
    val name: String,
    val description: String,
    val category: SkillCategory,
    val instructions: String,
)

enum class SkillCategory { PRODUCTIVITY, CODING, MEDIA, SYSTEM }

object SkillParser {
    const val MAX_CHARS = 16_000
    private val NAME = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")

    sealed interface Result {
        data class Ok(val skill: Skill) : Result
        data class Invalid(val reason: Reason) : Result
    }

    enum class Reason { TOO_LARGE, NO_FRONT_MATTER, BAD_NAME, NO_DESCRIPTION, NO_BODY }

    fun parse(markdown: String): Result {
        if (markdown.length > MAX_CHARS) return Result.Invalid(Reason.TOO_LARGE)
        val lines = markdown.removePrefix("\uFEFF").replace("\r\n", "\n").trim().split("\n")
        if (lines.firstOrNull()?.trim() != "---") return Result.Invalid(Reason.NO_FRONT_MATTER)
        val end = (1 until lines.size).firstOrNull { lines[it].trim() == "---" }
            ?: return Result.Invalid(Reason.NO_FRONT_MATTER)
        val fields = HashMap<String, String>()
        var key: String? = null
        for (line in lines.subList(1, end)) {
            val colon = line.indexOf(':')
            if (line.isNotEmpty() && !line.first().isWhitespace() && colon > 0) {
                key = line.substring(0, colon).trim()
                // ">" and "|" announce a block on the following indented lines.
                fields[key] = line.substring(colon + 1).trim().takeUnless { it in setOf(">", "|", ">-", "|-") }.orEmpty()
            } else if (key != null && line.isNotBlank()) {
                fields[key] = (fields.getValue(key) + " " + line.trim()).trim()
            }
        }
        fun field(name: String) = fields[name].orEmpty().trim().removeSurrounding("\"").removeSurrounding("'")
        val name = field("name")
        if (name.length > 64 || !NAME.matches(name)) return Result.Invalid(Reason.BAD_NAME)
        val description = field("description")
        if (description.isEmpty() || description.length > 1024) return Result.Invalid(Reason.NO_DESCRIPTION)
        val body = lines.drop(end + 1).joinToString("\n").trim()
        if (body.isEmpty()) return Result.Invalid(Reason.NO_BODY)
        val category = SkillCategory.entries.firstOrNull { it.name.equals(field("category"), ignoreCase = true) }
            ?: SkillCategory.PRODUCTIVITY
        return Result.Ok(Skill(name, description, category, body))
    }

    fun write(skill: Skill): String = buildString {
        append("---\nname: ").append(skill.name)
        append("\ndescription: ").append(skill.description.replace('\n', ' '))
        append("\ncategory: ").append(skill.category.name.lowercase())
        append("\n---\n\n").append(skill.instructions.trim()).append('\n')
    }

    /** The message that starts a chat with [skill]; it grants no tool or permission. */
    fun prompt(skill: Skill): String =
        "Follow this skill for my next request. It grants no permissions and does not replace confirmations. " +
            "Ask me what I need first.\n\n# ${skill.name}\n${skill.instructions}"
}
