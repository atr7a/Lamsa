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
    /** Must return the APP FILES ROOT (context.filesDir); the registry resolves
     *  `.lamsa_internal/skills_vault` from it via [GitHubSkillSourceRegistry.vaultDir] itself. */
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
    fun suggestionsFor(rawInput: String, limit: Int = 24): List<SlashCommandEntry> {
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
                instructions = "Use `youtube_inspect` or `social_inspect` for public text metadata. Use `download_url` only for direct files. Never extract or download media from YouTube or social pages. Respect filename sanitization, size caps, and capability gates.",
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
                description = "Browse Drive files/folders and read or upload user-selected files. Full app backup/restore is not active yet.",
                instructions = "Use `gdrive_list_files`, `gdrive_create_folder`, `gdrive_read_file`, or `gdrive_write_file` only when Google Drive MCP is enabled and authenticated. Do not claim these tools back up or restore the complete Lamsa app state.",
                badgeColorHex = 0xFFD97706L,
            ),
            SlashCommandEntry(
                command = "/deep",
                title = "Deep research",
                description = "Search several independent sources, compare them, and cite what was actually retrieved.",
                instructions = "The user asked for deep research. Use web fetch / search tools that are actually enabled. Open more than one source. For each source record the URL and one concrete finding. Do not invent pages you did not retrieve. End with what is agreed, what conflicts, and what is still unknown. If search tools are disabled, say so instead of pretending you searched.",
                badgeColorHex = 0xFF0369A1L,
            ),
            SlashCommandEntry(
                command = "/skill",
                title = "Skill Vault & GitHub Discovery",
                description = "Discover and install SKILL.md workflows from upstream sources or create local skills. The 100 entries comprise upstream sources and bundled local packs.",
                instructions = "Help the user discover matching skills from Lamsa's upstream sources (including anthropics/skills) or draft a clean SKILL.md to save in `.lamsa_internal/skills_vault`. Do not describe bundled local instruction packs as external GitHub repositories.",
                badgeColorHex = 0xFF7C3AEDL,
            ),
            SlashCommandEntry(
                command = "/mcp",
                title = "Curated MCP Catalog · 32 entries",
                description = "Inspect 32 curated entries: native local tools, hosted HTTP endpoint candidates, and self-hosting recipes.",
                instructions = "Distinguish native Kotlin tools from remote MCP servers and self-hosting recipes. A remote server is connected only after initialize and tools/list succeed. Never describe catalog presence as a live connection.",
                badgeColorHex = 0xFF0D9488L,
            ),
            SlashCommandEntry(
                command = "/open",
                title = "Direct Local File Reader",
                description = "Read files already accessible to Lamsa; Android scoped-storage paths may require an imported attachment or user-selected folder.",
                instructions = "Use `open_local_file` or `resolve_restricted_path` for directly readable paths. If Android scoped storage blocks access, explain the exact limitation and ask the user to attach the file or grant folder access; do not claim SAF, MediaStore, or Shizuku fallback is active unless its reader is wired and succeeds.",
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
                command = "/memory",
                title = "Atomic Memory",
                description = "Save, search, correct, or delete durable atomic facts (subject + predicate + raw value).",
                instructions = "Use the atomic memory store: record facts as (subject, predicate, value) with their source. A user-stated value outranks any inference; never blend conflicting values into one \"average\" — the newest user correction supersedes. Show stored facts on request and let the user edit or delete them.",
                badgeColorHex = 0xFFB45309L,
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
