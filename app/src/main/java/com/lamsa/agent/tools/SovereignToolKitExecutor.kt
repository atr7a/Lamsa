package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.SovereignToolDispatcher
import com.lamsa.agent.core.SovereignToolOutput
import com.lamsa.agent.workspace.PosixWorkspaceManager
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * Structured diff artifact produced whenever `edit_file` modifies a workspace file,
 * linked to a [checkpointId] so the UI can render red/green diff lines and Rewind immediately.
 */
data class FileDiffArtifact(
    val id: String,
    val relativePath: String,
    val oldText: String,
    val newText: String,
    val checkpointId: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Built-in Slash Skills (`/research`, `/translate`, `/reverse`, `/fix`) for Lamsa Pocket OS.
 * Expanded into structured instructions sent to the real LLM (never hardcoded mock replies).
 */
enum class LamsaSlashSkill(
    val command: String,
    val titleEn: String,
    val titleAr: String,
) {
    RESEARCH("/research", "Deep Web Research", "بحث عميق"),
    TRANSLATE("/translate", "Translate Code & Docs", "ترجمة الكود والنصوص"),
    REVERSE("/reverse", "Static APK/JAR Analysis", "تحليل APK/JAR"),
    FIX("/fix", "Auto-Fix & Patch", "إصلاح تلقائي"),
}

/**
 * Real executable tool dispatcher for [com.lamsa.agent.core.SovereignLoop]:
 * - `read_file(path)`
 * - `edit_file(path, old_text, new_text)` with automatic ShadowCheckpoint before mutation
 * - `search_workspace(regex)` honoring `.lamsaignore`
 * - `run_command(cmd)` inside sandboxed workspace (safe read/dev allowlist, bounded timeout)
 * - Migrated legacy capabilities: `list_workspace_files` (Tidy files), `find_media_files` (Find photos),
 *   `inspect_archive` (/reverse), and `summarize_device_context` (Today/Workspace summary)
 */
class SovereignToolKitExecutor(
    private val workspaceRoot: File,
    val workspaceManager: PosixWorkspaceManager = PosixWorkspaceManager(workspaceRoot),
) : SovereignToolDispatcher {

    private val codingTools = CodingTools(workspaceRoot)
    private val _artifacts = mutableListOf<FileDiffArtifact>()
    val diffArtifacts: List<FileDiffArtifact> get() = _artifacts.toList()

    private val allowedCommandPrefixes = setOf(
        "ls", "pwd", "echo", "cat", "head", "tail", "wc", "find", "grep", "git", "stat",
    )

    private val mediaExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "mkv", "heic")

    override suspend fun execute(call: SovereignToolCall): SovereignToolOutput {
        return try {
            when (call.toolName.trim().lowercase()) {
                "read_file" -> {
                    val path = call.arguments["path"].orEmpty()
                    val text = codingTools.readFile(path)
                    SovereignToolOutput(call.toolName, success = true, output = text)
                }

                "edit_file" -> {
                    val path = call.arguments["path"].orEmpty()
                    val oldText = call.arguments["old_text"] ?: call.arguments["old"].orEmpty()
                    val newText = call.arguments["new_text"] ?: call.arguments["new"].orEmpty()
                    val cpId = "cp-${System.currentTimeMillis()}"
                    workspaceManager.createShadowCheckpoint(cpId)
                    val diffSummary = codingTools.editFile(path, oldText, newText)
                    _artifacts.add(
                        FileDiffArtifact(
                            id = "diff-${_artifacts.size + 1}",
                            relativePath = path,
                            oldText = oldText,
                            newText = newText,
                            checkpointId = cpId,
                        ),
                    )
                    SovereignToolOutput(call.toolName, success = true, output = "$diffSummary\ncheckpoint=$cpId")
                }

                "search_workspace" -> {
                    val pattern = call.arguments["regex"] ?: call.arguments["query"].orEmpty()
                    val hits = searchWorkspaceRegex(pattern)
                    val out = if (hits.isEmpty()) "No matches for /$pattern/" else hits.joinToString("\n")
                    SovereignToolOutput(call.toolName, success = true, output = out)
                }

                "run_command" -> {
                    val cmd = call.arguments["cmd"].orEmpty()
                    runSandboxedCommand(cmd)
                }

                "list_workspace_files" -> {
                    val root = workspaceRoot.canonicalFile
                    val files = workspaceManager.listTrackedFiles()
                    val listing = if (files.isEmpty()) {
                        "Workspace is currently empty. Ask the user to select a project folder via SAF."
                    } else {
                        files.joinToString("\n") { f ->
                            "${f.relativeTo(root).path.replace('\\', '/')} (${f.length()} B)"
                        }
                    }
                    SovereignToolOutput(call.toolName, success = true, output = listing)
                }

                "find_media_files" -> {
                    val query = call.arguments["query"].orEmpty().trim()
                    val root = workspaceRoot.canonicalFile
                    val found = workspaceManager.listTrackedFiles()
                        .filter { it.extension.lowercase() in mediaExtensions }
                        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                    val out = if (found.isEmpty()) {
                        "No media files found in workspace matching '$query'."
                    } else {
                        found.joinToString("\n") { "${it.relativeTo(root).path} (${it.length()} B)" }
                    }
                    SovereignToolOutput(call.toolName, success = true, output = out)
                }

                "inspect_archive" -> {
                    val path = call.arguments["path"].orEmpty()
                    SovereignToolOutput(call.toolName, success = true, output = inspectArchiveStatic(path))
                }

                "summarize_device_context" -> {
                    val tracked = workspaceManager.listTrackedFiles()
                    val repoMap = workspaceManager.buildRepoMap(maxFiles = 40)
                    val symbols = repoMap.sumOf { it.symbols.size }
                    val out = "Workspace root: ${workspaceRoot.name}\nTracked files: ${tracked.size}\nIndexed source files: ${repoMap.size}\nSymbols: $symbols"
                    SovereignToolOutput(call.toolName, success = true, output = out)
                }

                else -> SovereignToolOutput(
                    call.toolName,
                    success = false,
                    output = "Unknown tool '${call.toolName}'.",
                )
            }
        } catch (t: Throwable) {
            SovereignToolOutput(call.toolName, success = false, output = "Tool error (${call.toolName}): ${t.message}")
        }
    }

    fun searchWorkspaceRegex(regexPattern: String, maxMatches: Int = 60): List<String> {
        if (regexPattern.isBlank()) return emptyList()
        val regex = Regex(regexPattern, RegexOption.IGNORE_CASE)
        val root = workspaceRoot.canonicalFile
        val hits = mutableListOf<String>()
        for (file in workspaceManager.listTrackedFiles()) {
            if (hits.size >= maxMatches) break
            if (file.length() > 512_000L) continue
            val rel = file.relativeTo(root).path.replace('\\', '/')
            file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                if (hits.size < maxMatches && regex.containsMatchIn(line)) {
                    hits.add("$rel:${idx + 1}: ${line.trim().take(160)}")
                }
            }
        }
        return hits
    }

    fun runSandboxedCommand(rawCommand: String, timeoutSeconds: Long = 10L): SovereignToolOutput {
        val parts = rawCommand.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            return SovereignToolOutput("run_command", success = false, output = "Empty command.")
        }
        val bin = parts.first()
        if (bin !in allowedCommandPrefixes) {
            return SovereignToolOutput(
                "run_command",
                success = false,
                output = "Command '$bin' is not in the safe sandbox allowlist: ${allowedCommandPrefixes.sorted().joinToString(", ")}",
            )
        }
        val proc = ProcessBuilder(parts)
            .directory(workspaceRoot)
            .redirectErrorStream(true)
            .start()
        val completed = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!completed) {
            proc.destroyForcibly()
            return SovereignToolOutput("run_command", success = false, output = "Command timed out after ${timeoutSeconds}s.")
        }
        val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        return SovereignToolOutput(
            "run_command",
            success = proc.exitValue() == 0,
            output = output.ifEmpty { "(exit ${proc.exitValue()})" },
        )
    }

    fun rewindArtifact(checkpointId: String): Boolean = workspaceManager.rewindToCheckpoint(checkpointId)

    fun inspectArchiveStatic(relativePath: String, maxEntries: Int = 30): String {
        val target = File(workspaceRoot.canonicalFile, relativePath).canonicalFile
        if (!target.path.startsWith(workspaceRoot.canonicalFile.path) || !target.exists()) {
            return "Archive not found inside workspace: $relativePath"
        }
        return ZipFile(target).use { zip ->
            val entries = zip.entries().toList()
            val dexCount = entries.count { it.name.endsWith(".dex") }
            val hasManifest = entries.any { it.name == "AndroidManifest.xml" }
            val preview = entries.take(maxEntries).joinToString("\n") { "  • ${it.name} (${it.size} B)" }
            "Archive: $relativePath\nTotal entries: ${entries.size} | DEX files: $dexCount | AndroidManifest: $hasManifest\n$preview"
        }
    }

    /**
     * Expands a slash skill into a real directive sent to the live LLM (never returns a mock answer).
     */
    fun expandSlashSkillPrompt(userInput: String): String {
        val trimmed = userInput.trim()
        val arg = trimmed.substringAfter(" ", "").trim()
        return when {
            trimmed.startsWith("/research") ->
                "Perform deep technical research on: ${arg.ifBlank { "the current workspace files" }}. " +
                    "First inspect workspace files with `list_workspace_files` or `search_workspace`, then provide a structured, verified technical answer."
            trimmed.startsWith("/translate") ->
                "Translate the following content or workspace file accurately between Arabic and English while preserving code syntax and identifiers: " +
                    arg.ifBlank { "(ask the user which text or file to translate, or list workspace files first)" }
            trimmed.startsWith("/reverse") ->
                "Perform safe static archive inspection using `inspect_archive` on: ${arg.ifBlank { "(first call list_workspace_files to locate any .apk or .jar file)" }}, then summarize its structure and components."
            trimmed.startsWith("/fix") ->
                "Diagnose and fix the issue: ${arg.ifBlank { "inspect workspace files with list_workspace_files and search_workspace to find errors" }}. " +
                    "Read the relevant file with `read_file` before applying a minimal patch with `edit_file`."
            else -> trimmed
        }
    }
}
