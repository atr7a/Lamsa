package com.lamsa.agent.ui.chat

/**
 * Strips accidental raw tool-call invocations (e.g. `terminal_run {"command": "ls -la"}`)
 * leaked into assistant prose before display. Content inside fenced code blocks (```) is preserved.
 */
object ToolCallLeakSanitizer {
    private val leakedToolNames = listOf(
        "terminal_run",
        "shell_exec",
        "shizuku_exec",
        "code_patch_edit",
        "code_grep_ast",
        "code_glob",
        "code_outline",
        "code_web_fetch_markdown",
        "list_projects",
        "run_terminal_command",
    )

    private val leakedLineRegex = Regex(
        pattern = """^\s*(?:${leakedToolNames.joinToString("|")})\s*\{.*\}\s*$""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val leakedInlineRegex = Regex(
        pattern = """`?(?:${leakedToolNames.joinToString("|")})\s*\{[^{}]*\}`?""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    fun stripLeakedCalls(raw: String): String {
        if (raw.isBlank()) return raw
        if (leakedToolNames.none { raw.contains(it, ignoreCase = true) }) return raw

        var inFence = false
        val cleaned = raw.lines().mapNotNull { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                return@mapNotNull line
            }
            if (inFence) return@mapNotNull line
            if (leakedLineRegex.matches(line)) return@mapNotNull null
            val withoutInline = leakedInlineRegex.replace(line, "").trimEnd()
            if (withoutInline.isBlank() && line.isNotBlank()) null else withoutInline
        }
        return cleaned.joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }
}
