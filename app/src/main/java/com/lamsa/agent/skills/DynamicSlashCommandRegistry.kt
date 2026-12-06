package com.lamsa.agent.skills

import com.lamsa.agent.tools.LamsaSlashSkill
import java.io.File

/**
 * Dynamic `/` slash-command registry merging built-in Pocket OS slash commands
 * with live installed `SKILL.md` packages so typing `/` auto-suggests all active skills.
 */
data class SlashCommandEntry(
    val command: String,
    val title: String,
    val description: String,
    val isCustomSkill: Boolean,
    val instructions: String = "",
)

class DynamicSlashCommandRegistry(private val skillsRoot: File) {

    fun listAll(): List<SlashCommandEntry> {
        val builtIn = LamsaSlashSkill.entries.map { s ->
            SlashCommandEntry(
                command = s.command,
                title = s.titleEn,
                description = "${s.titleEn} / ${s.titleAr}",
                isCustomSkill = false,
            )
        } + SlashCommandEntry(
            command = "/download_media",
            title = "Download Media",
            description = "Download video/audio/file directly into Downloads",
            isCustomSkill = false,
        )

        val custom = SkillLoader(skillsRoot).loadAll().map { skill ->
            SlashCommandEntry(
                command = "/${skill.name}",
                title = skill.name,
                description = skill.description.ifBlank { "Custom SKILL.md workflow" },
                isCustomSkill = true,
                instructions = skill.instructions,
            )
        }
        return builtIn + custom
    }

    fun filterByPrefix(input: String): List<SlashCommandEntry> {
        val q = input.trim().lowercase()
        if (!q.startsWith("/")) return emptyList()
        return listAll().filter { entry ->
            entry.command.lowercase().startsWith(q) || entry.title.lowercase().contains(q.removePrefix("/"))
        }
    }
}
