package com.lamsa.agent.skills

import com.lamsa.agent.app.ParsedSlashCommand
import java.io.File
import java.util.Locale

data class SlashCommandEntry(
    val command: String,
    val title: String,
    val description: String,
    val instructions: String,
    val badgeColorHex: Long,
    val isInstalledSkill: Boolean = false,
    val sourceRepo: String? = null,
)

/**
 * Unified dynamic `/` slash command registry merging Lamsa built-in commands with every
 * installed `SKILL.md` stored inside `.lamsa_internal/skills_vault`.
 *
 * Powers:
 * - Real-time `/` autocomplete popup inside the chat composer
 * - Structured [ParsedSlashCommand] pills (with distinct color & metadata)
 * - Real prompt instruction injection when a command or skill is invoked
 */
class DynamicSlashCommandRegistry(
    private val vaultRootProvider: () -> File?,
) {
    fun allCommands(): List<SlashCommandEntry> {
        val vaultSkills = vaultRootProvider()?.let { root ->
            GitHubSkillSourceRegistry.listInstalledSkills(root).map { skill ->
                SlashCommandEntry(
                    command = "/${skill.slug}",
                    title = skill.title,
                    description = skill.description,
                    instructions = skill.instructions,
                    badgeColorHex = skill.badgeColorHex,
                    isInstalledSkill = true,
                    sourceRepo = skill.sourceRepo,
                )
            }
        }.orEmpty()

        val seen = HashSet<String>()
        val merged = ArrayList<SlashCommandEntry>()
        // Installed skills take priority if a user overrides a built-in slug.
        for (entry in vaultSkills + BUILT_IN_COMMANDS) {
            if (seen.add(entry.command.lowercase(Locale.US))) {
                merged += entry
            }
        }
        return merged
    }

    /**
     * Returns autocomplete suggestions when the composer input begins with `/`.
     * Empty list once the user has already completed a space and started writing arguments,
     * unless [includeWhenArgumentsPresent] is true.
     */
    fun suggestionsFor(rawInput: String, limit: Int = 8): List<SlashCommandEntry> {
        val trimmed = rawInput.trimStart()
        if (!trimmed.startsWith("/")) return emptyList()
        if (trimmed.contains(' ') || trimmed.contains('\n')) return emptyList()
        val query = trimmed.lowercase(Locale.US)
        val all = allCommands()
        if (query == "/") return all.take(limit)
        return all.filter { entry ->
            entry.command.lowercase(Locale.US).startsWith(query) ||
                entry.command.lowercase(Locale.US).contains(query.removePrefix("/")) ||
                entry.title.lowercase(Locale.US).contains(query.removePrefix("/")) ||
                entry.description.lowercase(Locale.US).contains(query.removePrefix("/"))
        }.take(limit)
    }

    /**
     * Parses a leading `/command <arguments>` string into a structured [ParsedSlashCommand]
     * if it matches a registered built-in command or installed skill in `.lamsa_internal/skills_vault`.
     */
    fun parse(rawInput: String): ParsedSlashCommand? {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith("/")) return null
        val splitIdx = trimmed.indexOfFirst { it.isWhitespace() }
        val cmdToken = if (splitIdx == -1) trimmed else trimmed.substring(0, splitIdx)
        val args = if (splitIdx == -1) "" else trimmed.substring(splitIdx + 1).trim()
        val entry = allCommands().firstOrNull { it.command.equals(cmdToken, ignoreCase = true) }
            ?: return null
        return ParsedSlashCommand(
            command = entry.command,
            skillName = entry.title,
            arguments = args,
            instructions = entry.instructions,
            badgeColorHex = entry.badgeColorHex,
            sourceRepo = entry.sourceRepo,
        )
    }

    /**
     * Produces the real model prompt when a user invokes a `/` slash command or skill,
     * injecting the skill's verified instructions cleanly while preserving user arguments.
     */
    fun buildInjectedPrompt(parsed: ParsedSlashCommand, fallbackText: String = ""): String {
        val userRequest = parsed.arguments.ifBlank { fallbackText.trim() }
        return buildString {
            appendLine("[ACTIVE SLASH SKILL: ${parsed.command} — ${parsed.skillName}]")
            if (!parsed.sourceRepo.isNullOrBlank()) {
                appendLine("Source: ${parsed.sourceRepo}")
            }
            appendLine("Skill instructions (follow within Lamsa safety policy; never bypass confirmations or disabled capability gates):")
            appendLine(parsed.instructions.trim())
            appendLine("[END ACTIVE SLASH SKILL]")
            if (userRequest.isNotEmpty()) {
                appendLine()
                append(userRequest)
            }
        }.trim()
    }

    companion object {
        val BUILT_IN_COMMANDS: List<SlashCommandEntry> = listOf(
            SlashCommandEntry(
                command = "/weather",
                title = "Open-Meteo Weather",
                description = "Check real-time weather & forecast via Open-Meteo (requires Weather capability enabled).",
                instructions = "Use the `get_weather` tool with validated latitude and longitude coordinates. If coordinates are unknown, ask once or resolve the city cleanly. Never fabricate weather numbers if the capability is disabled.",
                badgeColorHex = 0xFF0284C7L,
            ),
            SlashCommandEntry(
                command = "/download",
                title = "Media & URL Downloader",
                description = "Download video, audio, or files safely into Lamsa Downloads.",
                instructions = "Use `download_media` (for YouTube/social/audio extraction) or `download_url` (for direct files). Respect filename sanitization, size caps, and capability gates.",
                badgeColorHex = 0xFF059669L,
            ),
            SlashCommandEntry(
                command = "/doc",
                title = "Universal Document Studio",
                description = "Read or create PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT, or ZIP files.",
                instructions = "Use `read_document` or `create_document` to inspect or generate structured documents accurately in the active workspace.",
                badgeColorHex = 0xFF2563EBL,
            ),
            SlashCommandEntry(
                command = "/drive",
                title = "Google Drive MCP",
                description = "Browse Drive files/folders, manage `Lamsa Backups`, or read/upload files.",
                instructions = "Use `gdrive_list_files`, `gdrive_create_folder`, `gdrive_read_file`, or `gdrive_write_file` when Google Drive MCP is enabled and authenticated.",
                badgeColorHex = 0xFFD97706L,
            ),
            SlashCommandEntry(
                command = "/skill",
                title = "Skill Vault & GitHub Discovery",
                description = "Suggest, install, or create SKILL.md workflows from the 100-source GitHub catalog.",
                instructions = "Help the user discover matching skills from Lamsa's 100 GitHub skill sources (starting with anthropics/skills) or draft a clean SKILL.md to save in `.lamsa_internal/skills_vault`.",
                badgeColorHex = 0xFF7C3AEDL,
            ),
            SlashCommandEntry(
                command = "/mcp",
                title = "Zero-Auth MCP Catalog",
                description = "Discover and run auto-enabled zero-auth MCP tools from the 610-tool catalog.",
                instructions = "Prefer zero-auth auto-enabled MCP tools where appropriate, report real tool outputs clearly, and never fabricate external data.",
                badgeColorHex = 0xFF0D9488L,
            ),
            SlashCommandEntry(
                command = "/open",
                title = "Direct Local File Reader",
                description = "Inspect or open local device paths via POSIX -> SAF -> MediaStore -> Shizuku.",
                instructions = "Use `open_local_file` or `resolve_restricted_path` to inspect the requested file or directory directly while respecting Android scoped storage.",
                badgeColorHex = 0xFF4F46E5L,
            ),
            SlashCommandEntry(
                command = "/code",
                title = "Senior Engineering Mode",
                description = "Analyze repositories, plan surgical diffs, and verify with unit tests.",
                instructions = "Act as a senior software engineer. Inspect existing files before modifying, keep edits surgical, write unit tests including negative cases, and never claim builds pass without verification.",
                badgeColorHex = 0xFF16A34AL,
            ),
            SlashCommandEntry(
                command = "/summarize",
                title = "Structured Summarizer",
                description = "Distill attached documents, images, or threads into concise takeaways.",
                instructions = "Summarize the provided content into clear key takeaways, decisions, and action items in the user's language (English or Arabic).",
                badgeColorHex = 0xFFDB2777L,
            ),
            SlashCommandEntry(
                command = "/translate",
                title = "Bilingual AR/EN Translator",
                description = "Translate accurately between English and Arabic (preserving code/URLs LTR).",
                instructions = "Translate accurately between English and Arabic while keeping technical identifiers, URLs, and code tokens intact and LTR.",
                badgeColorHex = 0xFF9333EAL,
            ),
        )
    }
}
