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
 * - Slash skill command dispatcher (`/research`, `/translate`, `/reverse`, `/fix`)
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

                else -> SovereignToolOutput(
                    call.toolName,
                    success = false,
                    output = "Unknown tool '${call.toolName}'. Available: read_file, edit_file, search_workspace, run_command.",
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

    /** Safe static archive inspection for `/reverse <file.apk|file.jar>` */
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

    fun handleSlashSkill(input: String): String? {
        val trimmed = input.trim()
        val arg = trimmed.substringAfter(" ", "").trim()
        return when {
            trimmed.startsWith("/research") -> {
                val repoMap = workspaceManager.buildRepoMap(maxFiles = 20)
                "[/research] Research-First Plan for '${arg.ifBlank { "current workspace" }}':\n" +
                    "1. Indexed ${repoMap.size} source files in workspace.\n" +
                    "2. Ready to verify official Android/Kotlin docs and cross-check symbols before editing."
            }
            trimmed.startsWith("/translate") -> {
                "[/translate] Ready to translate '${arg.ifBlank { "selected text/file" }}' between Arabic (RTL) and English while preserving code syntax and keys."
            }
            trimmed.startsWith("/reverse") -> {
                if (arg.isBlank()) {
                    "[/reverse] Usage: /reverse <relative-path-to.apk-or.jar>"
                } else {
                    inspectArchiveStatic(arg)
                }
            }
            trimmed.startsWith("/fix") -> {
                val repoMap = workspaceManager.buildRepoMap(maxFiles = 20)
                "[/fix] Auto-Fix active (${repoMap.size} tracked source files). ShadowCheckpoint armed for instant Rewind before any patch."
            }
            else -> null
        }
    }
}
