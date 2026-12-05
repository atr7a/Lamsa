package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.SovereignToolDispatcher
import com.lamsa.agent.core.SovereignToolOutput
import com.lamsa.agent.perception.VisionGroundingEngine
import com.lamsa.agent.workspace.PosixWorkspaceManager
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class FileDiffArtifact(
    val id: String,
    val relativePath: String,
    val oldText: String,
    val newText: String,
    val checkpointId: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class LamsaSlashSkill(
    val command: String,
    val titleEn: String,
    val titleAr: String,
) {
    WEB_SEARCH("/web_search", "Deep Web Search", "بحث ويب حقيقي"),
    RESEARCH("/research", "Deep Research", "بحث عميق"),
    TRANSLATE("/translate", "Translate", "ترجمة"),
    REVERSE("/reverse", "Static APK/JAR", "تحليل APK"),
    FIX("/fix", "Auto-Fix", "إصلاح تلقائي"),
}

/**
 * Real executable tool dispatcher for [com.lamsa.agent.core.SovereignLoop]:
 * - `read_file`, `edit_file` (with ShadowCheckpoint), `search_workspace`, `run_command`
 * - `web_search` (real HTTP DuckDuckGo API), `zip_extract` (Zip-Slip safe),
 *   `analyze_game` (VisionGroundingEngine exact bounds), `phone_control` (official Android intents),
 *   `list_workspace_files`, `find_media_files`, `inspect_archive`, `summarize_device_context`
 */
class SovereignToolKitExecutor(
    private val workspaceRoot: File,
    val workspaceManager: PosixWorkspaceManager = PosixWorkspaceManager(workspaceRoot),
    private val http: OkHttpClient = OkHttpClient(),
    private val phoneActionHandler: ((action: String, target: String, payload: String) -> String)? = null,
    private val uiNodesProvider: (() -> List<VisionGroundingEngine.UiNodeBounds>)? = null,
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
                    SovereignToolOutput(call.toolName, success = true, output = codingTools.readFile(path))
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

                "run_command" -> runSandboxedCommand(call.arguments["cmd"].orEmpty())

                "web_search" -> {
                    val query = call.arguments["query"].orEmpty()
                    SovereignToolOutput(call.toolName, success = true, output = performWebSearch(query))
                }

                "zip_extract" -> {
                    val archivePath = call.arguments["path"].orEmpty()
                    val destDir = call.arguments["dest"].orEmpty().ifBlank { "extracted" }
                    SovereignToolOutput(call.toolName, success = true, output = extractZipSafely(archivePath, destDir))
                }

                "phone_control" -> {
                    val action = call.arguments["action"].orEmpty()
                    val target = call.arguments["target"].orEmpty()
                    val payload = call.arguments["payload"].orEmpty()
                    val msg = phoneActionHandler?.invoke(action, target, payload)
                        ?: "Phone control '$action' prepared for '$target' (requires Android Activity context)."
                    SovereignToolOutput(call.toolName, success = true, output = msg)
                }

                "analyze_game" -> {
                    val target = call.arguments["target"].orEmpty()
                    val nodes = uiNodesProvider?.invoke().orEmpty()
                    val report = if (target.isNotBlank()) {
                        val hit = VisionGroundingEngine.resolveExactTarget(nodes, target)
                        if (hit != null) {
                            "Exact grounded target '${hit.node.label}': bounds=(${hit.node.left},${hit.node.top},${hit.node.right},${hit.node.bottom}) -> tap=(${hit.tapX},${hit.tapY}) confidence=${hit.confidence}"
                        } else {
                            "Target '$target' not found in current UI bounds.\n" + VisionGroundingEngine.formatInteractiveElementsReport(nodes)
                        }
                    } else {
                        VisionGroundingEngine.formatInteractiveElementsReport(nodes)
                    }
                    SovereignToolOutput(call.toolName, success = true, output = report)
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

                else -> SovereignToolOutput(call.toolName, success = false, output = "Unknown tool '${call.toolName}'.")
            }
        } catch (t: Throwable) {
            SovereignToolOutput(call.toolName, success = false, output = "Tool error (${call.toolName}): ${t.message}")
        }
    }

    /** Real live web search via DuckDuckGo Instant Answer JSON API. */
    fun performWebSearch(query: String, apiBaseUrl: String = "https://api.duckduckgo.com/"): String {
        if (query.isBlank()) return "Empty search query."
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "${apiBaseUrl.trimEnd('/')}/?q=$encoded&format=json&no_html=1&skip_disambig=1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "LamsaPocketOS/2.0 (Android)")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return "Web search HTTP ${resp.code}"
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body)
            val lines = mutableListOf<String>()
            val heading = json.optString("Heading")
            val abstractText = json.optString("AbstractText")
            val abstractUrl = json.optString("AbstractURL")
            if (abstractText.isNotBlank()) {
                lines.add("$heading: $abstractText ($abstractUrl)")
            }
            val related = json.optJSONArray("RelatedTopics")
            if (related != null) {
                for (i in 0 until minOf(related.length(), 6)) {
                    val item = related.optJSONObject(i) ?: continue
                    val text = item.optString("Text")
                    val firstUrl = item.optString("FirstURL")
                    if (text.isNotBlank()) lines.add("• $text — $firstUrl")
                }
            }
            return if (lines.isEmpty()) "No instant results for '$query'." else lines.joinToString("\n")
        }
    }

    /** Safe ZIP extraction with Zip-Slip path traversal protection. */
    fun extractZipSafely(relativeArchivePath: String, relativeDestDir: String): String {
        val rootCanonical = workspaceRoot.canonicalFile
        val archiveFile = File(rootCanonical, relativeArchivePath).canonicalFile
        require(archiveFile.path.startsWith(rootCanonical.path) && archiveFile.exists()) {
            "Archive not found inside workspace: $relativeArchivePath"
        }
        val destCanonical = File(rootCanonical, relativeDestDir).canonicalFile
        require(destCanonical.path == rootCanonical.path || destCanonical.path.startsWith(rootCanonical.path + File.separator)) {
            "Destination escapes workspace root: $relativeDestDir"
        }
        destCanonical.mkdirs()

        val extracted = mutableListOf<String>()
        ZipInputStream(archiveFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destCanonical, entry.name).canonicalFile
                require(outFile.path.startsWith(destCanonical.path + File.separator) || outFile.path == destCanonical.path) {
                    "Blocked Zip-Slip entry: ${entry.name}"
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out -> zis.copyTo(out) }
                    extracted.add(outFile.relativeTo(rootCanonical).path.replace('\\', '/'))
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return "Extracted ${extracted.size} files into $relativeDestDir:\n" + extracted.take(25).joinToString("\n") { "• $it" }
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
        if (parts.isEmpty()) return SovereignToolOutput("run_command", success = false, output = "Empty command.")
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
        return SovereignToolOutput("run_command", success = proc.exitValue() == 0, output = output.ifEmpty { "(exit ${proc.exitValue()})" })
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

    fun expandSlashSkillPrompt(userInput: String): String {
        val trimmed = userInput.trim()
        val arg = trimmed.substringAfter(" ", "").trim()
        return when {
            trimmed.startsWith("/web_search") ->
                "Call the `web_search` tool for: '${arg.ifBlank { "latest Android Kotlin Jetpack Compose news" }}', then synthesize a verified answer with links."
            trimmed.startsWith("/research") ->
                "Perform deep technical research on: ${arg.ifBlank { "the current workspace files" }}. Use `web_search` and `list_workspace_files` to verify facts before answering."
            trimmed.startsWith("/translate") ->
                "Translate the following content accurately between Arabic and English while preserving code syntax: ${arg.ifBlank { "(ask which text or file to translate)" }}"
            trimmed.startsWith("/reverse") ->
                "Perform safe static archive inspection using `inspect_archive` on: ${arg.ifBlank { "(call list_workspace_files first to locate .apk/.jar files)" }}."
            trimmed.startsWith("/fix") ->
                "Diagnose and fix: ${arg.ifBlank { "inspect workspace files with list_workspace_files and search_workspace" }}. Read the file with `read_file` before patching with `edit_file`."
            else -> trimmed
        }
    }
}
