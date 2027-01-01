package com.lamsa.agent.tools

import android.content.Context
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.SovereignToolDispatcher
import com.lamsa.agent.core.SovereignToolOutput
import com.lamsa.agent.perception.VisionGroundingEngine
import com.lamsa.agent.workspace.PosixWorkspaceManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.jsoup.Jsoup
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

data class FolderSummaryArtifact(
    val id: String,
    val relativePath: String,
    val contents: String,
)

data class WorkspaceFileArtifact(
    val id: String,
    val relativePath: String,
    val contents: String,
)

private data class DeepResearchBrowse(
    val query: String,
    val url: String,
    val searchOutput: String,
    val pageOutput: String,
)

private object DenyConnectorGate : com.lamsa.agent.core.UserGate {
    override suspend fun confirm(category: com.lamsa.agent.risk.RiskCategory, summary: String): Boolean = false
    override suspend fun ask(question: String, options: List<String>): String = ""
    override suspend fun handToUser(reason: String) = Unit
}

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
    private val capabilityEnforcer: com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer? = null,
    private val weatherTool: OpenMeteoWeatherTool? = null,
    private val mediaDownloadTool: MediaDownloadTool? = null,
    private val publicLinkInspectionTool: PublicLinkInspectionTool? = null,
    /** WP-8 media index: re-download skip + recording for the lazily built download tool. */
    private val appRuntime: com.lamsa.agent.coding.OnDeviceRuntime? = null,
    private val documentTool: DocumentFormatTool? = null,
    private val pathResolver: com.lamsa.agent.files.RestrictedPathAccessResolver? = null,
    private val interactionRouter: com.lamsa.agent.control.SixLevelInteractionRouter? = null,
    private val fileWorkbenchTool: FileWorkbenchToolModule? = null,
    private val notificationBrainTool: NotificationBrainTool? = null,
    private val clipboardMemoryTool: ClipboardMemoryTool? = null,
    private val directIntentTool: DirectIntentTool? = null,
    private val deviceAndContextTool: DeviceAndContextTool? = null,
    private val routineEngineTool: RoutineEngineTool? = null,
    private val shizukuPowerTool: ShizukuPowerTool? = null,
    private val appContext: Context? = null,
    private var connectorTools: com.lamsa.agent.core.ConnectorTools? = null,
    private var connectorGate: com.lamsa.agent.core.UserGate = DenyConnectorGate,
) : SovereignToolDispatcher {

    private val codingTools = CodingTools(workspaceRoot)
    private val codingPowerTools = CodingPowerTools(workspaceRoot = workspaceRoot, http = http)
    private val connectorModule: com.lamsa.agent.core.ConnectorModule?
        get() = connectorTools?.let { com.lamsa.agent.core.ConnectorModule(it, connectorGate) }
    private val _artifacts = mutableListOf<FileDiffArtifact>()
    private val _folderSummaryArtifacts = mutableListOf<FolderSummaryArtifact>()
    private val _fileArtifacts = mutableListOf<WorkspaceFileArtifact>()
    val diffArtifacts: List<FileDiffArtifact> get() = _artifacts.toList()
    val folderSummaryArtifacts: List<FolderSummaryArtifact> get() = _folderSummaryArtifacts.toList()
    val fileArtifacts: List<WorkspaceFileArtifact> get() = _fileArtifacts.toList()
    @Volatile private var activeCommandProcess: Process? = null

    private val allowedCommandPrefixes = setOf(
        "ls", "pwd", "echo", "cat", "head", "tail", "wc", "find", "grep", "git", "stat",
    )
    private val mediaExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "mkv", "heic")

    override suspend fun execute(call: SovereignToolCall): SovereignToolOutput {
        val gateVerdict = capabilityEnforcer?.checkTool(call.toolName)
        if (gateVerdict is com.lamsa.agent.policy.CapabilityGateResult.Denied) {
            return SovereignToolOutput(call.toolName, success = false, output = gateVerdict.reason)
        }
        return try {
            when (call.toolName.trim().lowercase()) {
                "read_file", "view" -> {
                    val path = call.arguments["path"].orEmpty()
                    val start = (call.arguments["start_line"] ?: call.arguments["start"])?.toIntOrNull() ?: 1
                    val end = (call.arguments["end_line"] ?: call.arguments["end"])?.toIntOrNull()
                    val output = if (start == 1 && end == null) codingTools.readFile(path) else codingTools.readFileRange(path, start, end)
                    SovereignToolOutput(call.toolName, success = true, output = output)
                }

                "list_dir", "ls" -> {
                    val path = call.arguments["path"].orEmpty().ifBlank { "." }
                    val output = codingTools.listFiles(path).joinToString("\n")
                    SovereignToolOutput(call.toolName, success = true, output = output.ifBlank { "OK: directory is empty" })
                }

                "glob", "grep", "code_glob", "code_grep_ast", "code_outline", "code_web_fetch_markdown" -> {
                    val mapped = when (call.toolName.trim().lowercase()) {
                        "glob" -> call.copy(
                            toolName = CodingPowerTools.TOOL_GLOB,
                            arguments = call.arguments + mapOf("pattern" to (call.arguments["pattern"] ?: call.arguments["glob"]).orEmpty()),
                        )
                        "grep" -> call.copy(
                            toolName = CodingPowerTools.TOOL_GREP,
                            arguments = call.arguments + mapOf("pattern" to (call.arguments["pattern"] ?: call.arguments["regex"] ?: call.arguments["query"]).orEmpty()),
                        )
                        else -> call
                    }
                    dispatchToolModule(codingPowerTools, mapped)
                }

                "apply_patch" -> {
                    val cpId = "cp-${System.currentTimeMillis()}"
                    workspaceManager.createShadowCheckpoint(cpId)
                    val patch = call.arguments["patch"] ?: call.arguments["diff"] ?: call.arguments["patch_text"].orEmpty()
                    val result = WorkspacePatchTool(workspaceRoot).apply(patch)
                    result.changes.forEach { change ->
                        _artifacts.add(
                            FileDiffArtifact(
                                id = "diff-${_artifacts.size + 1}",
                                relativePath = change.relativePath,
                                oldText = change.oldText,
                                newText = change.newText,
                                checkpointId = cpId,
                            ),
                        )
                    }
                    SovereignToolOutput(
                        call.toolName,
                        success = true,
                        output = "${result.summary}\ncheckpoint=$cpId\npatch_sha256=${result.sha256}\n${result.changes.joinToString("\n") { "FILE: ${it.relativePath}" }}",
                    )
                }

                "write_file" -> {
                    val path = call.arguments["path"].orEmpty()
                    val content = call.arguments["content"].orEmpty()
                    val cpId = "cp-${System.currentTimeMillis()}"
                    workspaceManager.createShadowCheckpoint(cpId)
                    val oldText = runCatching { codingTools.readFile(path) }.getOrDefault("")
                    val summary = codingTools.writeFile(path, content)
                    _artifacts.add(
                        FileDiffArtifact(
                            id = "diff-${_artifacts.size + 1}",
                            relativePath = path,
                            oldText = oldText,
                            newText = content,
                            checkpointId = cpId,
                        ),
                    )
                    SovereignToolOutput(call.toolName, success = true, output = "$summary\ncheckpoint=$cpId\nFILE: $path")
                }

                "edit_file" -> {
                    val path = call.arguments["path"].orEmpty()
                    val oldText = call.arguments["old_text"] ?: call.arguments["old_string"] ?: call.arguments["old"].orEmpty()
                    val newText = call.arguments["new_text"] ?: call.arguments["new_string"] ?: call.arguments["new"].orEmpty()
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
                    SovereignToolOutput(call.toolName, success = true, output = "$diffSummary\ncheckpoint=$cpId\nFILE: $path")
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
                    val output = performWebSearch(query)
                    SovereignToolOutput(
                        call.toolName,
                        success = !output.startsWith("Web search HTTP") && output.isNotBlank(),
                        output = output,
                        browseEvents = listOfNotNull(query.takeIf { it.isNotBlank() }),
                        browseOutputs = listOf(output),
                    )
                }

                "deep_research" -> {
                    val query = call.arguments["query"].orEmpty()
                    val searchResults = com.lamsa.agent.core.DeepResearchOrchestrator.research(
                        query = query,
                        search = { performWebSearch(it) },
                    )
                    val browsed = searchResults.map { (searchQuery, searchOutput) ->
                        val primary = fetchPrimaryPage(searchOutput)
                        DeepResearchBrowse(
                            query = searchQuery,
                            url = primary?.first ?: searchQuery,
                            searchOutput = searchOutput,
                            pageOutput = primary?.second ?: searchOutput,
                        )
                    }
                    val searchFailed = browsed.any {
                        it.searchOutput.startsWith("Web search HTTP") || it.pageOutput.startsWith("ERROR:")
                    }
                    val primarySources = browsed.count { it.url.startsWith("http://") || it.url.startsWith("https://") }
                    SovereignToolOutput(
                        call.toolName,
                        success = browsed.size >= 2 && primarySources >= 2 && !searchFailed,
                        output = browsed.mapIndexed { index, item ->
                            "BROWSE ${index + 1}: ${item.url}\nSEARCH: ${item.searchOutput}\nPAGE: ${item.pageOutput}"
                        }.joinToString("\n\n"),
                        browseEvents = browsed.map { it.url },
                        browseOutputs = browsed.map { it.pageOutput },
                    )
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

                "summarize_folder" -> {
                    val relativePath = call.arguments["path"].orEmpty().ifBlank { "." }
                    val limit = (call.arguments["limit"]?.toIntOrNull() ?: 20).coerceIn(1, 100)
                    val root = workspaceRoot.canonicalFile
                    val target = File(root, relativePath).canonicalFile
                    if (!isWithin(root, target)) {
                        SovereignToolOutput(call.toolName, success = false, output = "ERROR: folder is outside the active workspace.")
                    } else if (!target.isDirectory) {
                        SovereignToolOutput(call.toolName, success = false, output = "ERROR: folder not found: $relativePath")
                    } else {
                        val files = target.walkTopDown()
                            .onEnter { dir -> !dir.name.startsWith('.') }
                            .filter { it.isFile }
                            .filter { isWithin(root, it.canonicalFile) }
                            .sortedByDescending { it.length() }
                            .take(limit)
                            .toList()
                        SovereignToolOutput(call.toolName, success = true, output = "OK:\n${renderFolderSummary(root, target, files)}")
                    }
                }

                "write_folder_summary" -> {
                    val relativePath = call.arguments["path"].orEmpty().ifBlank { "." }
                    val limit = (call.arguments["limit"]?.toIntOrNull() ?: 20).coerceIn(1, 100)
                    val root = workspaceRoot.canonicalFile
                    val target = File(root, relativePath).canonicalFile
                    if (!isWithin(root, target)) {
                        SovereignToolOutput(call.toolName, success = false, output = "ERROR: folder is outside the active workspace.")
                    } else if (!target.isDirectory) {
                        SovereignToolOutput(call.toolName, success = false, output = "ERROR: folder not found: $relativePath")
                    } else {
                        val files = target.walkTopDown()
                            .onEnter { dir -> !dir.name.startsWith('.') }
                            .filter { it.isFile && isWithin(root, it.canonicalFile) }
                            .sortedByDescending { it.length() }
                            .take(limit)
                            .toList()
                        val summary = renderFolderSummary(root, target, files)
                        val name = "folder-summary-${java.util.UUID.randomUUID()}.md"
                        val summaryFile = File(target, name)
                        summaryFile.writeText(summary, Charsets.UTF_8)
                        val summaryPath = summaryFile.relativeTo(root).path.replace('\\', '/')
                        _folderSummaryArtifacts.add(
                            FolderSummaryArtifact(
                                id = "summary-${_folderSummaryArtifacts.size + 1}",
                                relativePath = summaryPath,
                                contents = summary,
                            ),
                        )
                        SovereignToolOutput(
                            call.toolName,
                            success = true,
                            output = "OK: wrote folder summary to $summaryPath\nSUMMARY_FILE: $summaryPath",
                        )
                    }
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

                "get_weather", "open_meteo_weather" -> {
                    val tool = weatherTool ?: OpenMeteoWeatherTool(
                        gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL,
                    )
                    val lat = call.arguments["lat"]?.toDoubleOrNull() ?: call.arguments["latitude"]?.toDoubleOrNull()
                    val lon = call.arguments["lon"]?.toDoubleOrNull() ?: call.arguments["longitude"]?.toDoubleOrNull()
                    val label = call.arguments["label"].orEmpty()
                    val out = tool.fetchFormatted(lat, lon, label)
                    SovereignToolOutput(call.toolName, success = out.startsWith("OK:"), output = out)
                }

                "youtube_inspect", "social_inspect" -> {
                    val tool = publicLinkInspectionTool ?: PublicLinkInspectionTool(http = http)
                    val output = tool.inspect(call.toolName.trim().lowercase(), call.arguments["url"].orEmpty())
                    SovereignToolOutput(
                        call.toolName,
                        success = !output.startsWith("ERROR:"),
                        output = output,
                    )
                }

                "download_media", "download_url" -> {
                    val tool = mediaDownloadTool ?: MediaDownloadTool(
                        outputDirProvider = { File(workspaceRoot, "downloads") },
                        appContext = appContext,
                        gateProvider = { capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL },
                        http = http,
                        runtime = appRuntime,
                    )
                    val url = call.arguments["url"].orEmpty()
                    val filename = call.arguments["filename"]
                    val audioOnly = call.arguments["audio_only"].equals("true", ignoreCase = true)
                    val quality = call.arguments["quality"]
                    val res = if (call.toolName.equals("download_media", ignoreCase = true)) {
                        tool.downloadMediaOrQueue(url, filename, audioOnly, quality)
                    } else {
                        tool.downloadDirectUrlOrQueue(url, filename)
                    }
                    SovereignToolOutput(call.toolName, success = res.ok, output = res.message)
                }

                "read_document" -> {
                    val tool = documentTool ?: DocumentFormatTool(
                        workspaceRoot = workspaceRoot,
                        gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL,
                    )
                    val path = call.arguments["path"].orEmpty()
                    val target = File(workspaceRoot.canonicalFile, path).canonicalFile
                    require(target.path.startsWith(workspaceRoot.canonicalFile.path + File.separator)) {
                        "Path escapes workspace root: $path"
                    }
                    SovereignToolOutput(call.toolName, success = true, output = tool.readDocument(target))
                }

                "create_document" -> {
                    val tool = documentTool ?: DocumentFormatTool(
                        workspaceRoot = workspaceRoot,
                        gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL,
                    )
                    val path = call.arguments["path"].orEmpty()
                    val content = call.arguments["content"].orEmpty()
                    val title = call.arguments["title"].orEmpty()
                    val target = File(workspaceRoot.canonicalFile, path).canonicalFile
                    require(target.path.startsWith(workspaceRoot.canonicalFile.path + File.separator)) {
                        "Path escapes workspace root: $path"
                    }
                    val created = tool.createDocument(target, content, title)
                    _fileArtifacts.add(
                        WorkspaceFileArtifact(
                            id = "file-${_fileArtifacts.size + 1}",
                            relativePath = path,
                            contents = runCatching { created.readText(Charsets.UTF_8) }
                                .getOrDefault("Created ${created.name} (${created.length()} bytes)"),
                        ),
                    )
                    SovereignToolOutput(call.toolName, success = true, output = "OK: Created ${created.name} (${created.length()} bytes)\nFILE: $path")
                }

                "resolve_restricted_path", "open_local_file" -> {
                    val resolver = pathResolver ?: com.lamsa.agent.files.RestrictedPathAccessResolver(
                        gateProvider = { capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL },
                    )
                    val path = call.arguments["path"].orEmpty()
                    val res = resolver.resolveAndRead(path)
                    val text = buildString {
                        append(res.message)
                        if (!res.contentPreview.isNullOrEmpty()) append("\n\n").append(res.contentPreview)
                    }
                    SovereignToolOutput(call.toolName, success = res.ok, output = text)
                }

                "six_level_interact" -> {
                    val router = interactionRouter ?: com.lamsa.agent.control.SixLevelInteractionRouter(
                        gateProvider = { capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL },
                    )
                    val res = router.execute(
                        com.lamsa.agent.control.InteractionRequest(
                            goal = call.arguments["goal"].orEmpty(),
                            targetLabel = call.arguments["target"],
                            deepLinkOrIntentUri = call.arguments["uri"],
                            webUrlOrJs = call.arguments["web"],
                        ),
                    )
                    SovereignToolOutput(call.toolName, success = res.ok, output = res.summary)
                }

                FileWorkbenchToolModule.TOOL_EXTRACT,
                FileWorkbenchToolModule.TOOL_REGEX_SEARCH,
                FileWorkbenchToolModule.TOOL_DUPLICATES,
                -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = fileWorkbenchTool ?: FileWorkbenchToolModule(workspaceRoot, gate)
                    dispatchToolModule(tool, call)
                }

                "notification_brain_summary", "notification_direct_reply" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = notificationBrainTool ?: NotificationBrainTool(
                        source = null,
                        enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.NOTIFICATION_BRAIN) },
                    )
                    dispatchToolModule(tool, call)
                }

                "clipboard_read", "clipboard_write", "clipboard_history" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = clipboardMemoryTool ?: ClipboardMemoryTool(
                        port = null,
                        enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.CLIPBOARD_MEMORY) },
                    )
                    dispatchToolModule(tool, call)
                }

                "direct_intent_action" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = directIntentTool ?: DirectIntentTool(
                        launcher = null,
                        enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.DIRECT_INTENT) },
                    )
                    dispatchToolModule(tool, call)
                }

                "device_context_control" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = deviceAndContextTool ?: DeviceAndContextTool(
                        bridge = null,
                        enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.DEVICE_CONTEXT) },
                    )
                    dispatchToolModule(tool, call)
                }

                "activate_profile", "parse_automation_rule" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = routineEngineTool ?: RoutineEngineTool(
                        enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.ROUTINE_ENGINE) },
                    )
                    dispatchToolModule(tool, call)
                }

                "shizuku_exec" -> {
                    val gate = capabilityEnforcer?.gate ?: com.lamsa.agent.policy.CapabilityAccessGate.DENY_ALL
                    val tool = shizukuPowerTool ?: ShizukuPowerTool(
                        backend = com.lamsa.agent.control.ShizukuBackend(
                            executor = com.lamsa.agent.control.RikkaShizukuExecutor(),
                            enabledProvider = { gate.isEnabled(com.lamsa.agent.policy.ToolCapability.SHIZUKU_POWER) },
                        ),
                    )
                    dispatchToolModule(tool, call)
                }

                else -> {
                    val connectors = connectorModule
                    if (connectors?.handles(call.toolName) == true) {
                        dispatchToolModule(connectors, call)
                    } else {
                        SovereignToolOutput(call.toolName, success = false, output = "Unknown tool '${call.toolName}'.")
                    }
                }
            }
        } catch (t: Throwable) {
            SovereignToolOutput(call.toolName, success = false, output = "Tool error (${call.toolName}): ${t.message}")
        }
    }

    private fun isWithin(root: File, candidate: File): Boolean =
        candidate.path == root.path || candidate.path.startsWith(root.path + File.separator)

    private fun renderFolderSummary(root: File, target: File, files: List<File>): String = buildString {
        appendLine("# Folder summary")
        appendLine("Folder: ${target.relativeTo(root).path.takeIf { it != "." } ?: "."}")
        appendLine("Files: ${files.size}")
        appendLine()
        appendLine("Largest files:")
        for ((index, file) in files.withIndex()) {
            val relative = file.relativeTo(root).path.replace('\\', '/')
            appendLine("${index + 1}. $relative (${file.length()} bytes)")
        }
    }

    private suspend fun dispatchToolModule(
        module: com.lamsa.agent.core.ToolModule,
        call: SovereignToolCall,
    ): SovereignToolOutput {
        val argsJson = kotlinx.serialization.json.buildJsonObject {
            call.arguments.forEach { (k, v) ->
                put(k, kotlinx.serialization.json.JsonPrimitive(v))
            }
        }
        val dummyContext = object : com.lamsa.agent.core.ToolContext {
            override val screen: com.lamsa.agent.screen.CompressedScreen? = null
            override suspend fun settled(head: String, afterTool: String?, launched: String?): com.lamsa.agent.core.ToolResult =
                com.lamsa.agent.core.ToolResult(head, null, null, null)
        }
        val result = module.run(call.toolName.trim().lowercase(), argsJson, dummyContext)
        val ok = !result.output.startsWith("BLOCKED") && !result.output.startsWith("ERROR")
        return SovereignToolOutput(call.toolName, success = ok, output = result.output)
    }

    private fun fetchPrimaryPage(searchOutput: String): Pair<String, String>? {
        val candidate = Regex("https?://[^\\s)\\]]+", RegexOption.IGNORE_CASE)
            .findAll(searchOutput)
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }
            .firstOrNull { link ->
                val url = link.toHttpUrlOrNull() ?: return@firstOrNull false
                val host = url.host.lowercase()
                !MediaDownloadTool.isStreamingPlatformHost(host) && !link.lowercase().endsWith(".mp4") &&
                    !link.lowercase().endsWith(".mp3") && !link.lowercase().endsWith(".m3u8")
            } ?: return null
        val url = candidate.toHttpUrlOrNull() ?: return null
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "LamsaPocketOS/2.0 (public text research)")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val finalUrl = response.request.url
                if (MediaDownloadTool.isStreamingPlatformHost(finalUrl.host) ||
                    finalUrl.encodedPath.lowercase().endsWith(".mp4") ||
                    finalUrl.encodedPath.lowercase().endsWith(".mp3") ||
                    finalUrl.encodedPath.lowercase().endsWith(".m3u8")
                ) return@runCatching null
                val body = response.body?.string().orEmpty()
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("video/") || contentType.startsWith("audio/")) return@runCatching null
                val text = if (contentType.contains("html") || body.trimStart().startsWith("<")) {
                    Jsoup.parse(body, finalUrl.toString()).let { document ->
                        document.select("script, style, nav, footer, noscript, iframe").remove()
                        document.title().ifBlank { null }?.let { "# $it\n\n" }.orEmpty() + document.body().text()
                    }
                } else {
                    body
                }
                finalUrl.toString() to text.trim().take(12_000)
            }
        }.getOrNull()?.let { it }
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
        val start = System.currentTimeMillis()
        val proc = ProcessBuilder(parts).directory(workspaceRoot).redirectErrorStream(false).start()
        activeCommandProcess = proc
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val stdoutFuture = pool.submit<String> { proc.inputStream.readNBytes(64 * 1024).toString(Charsets.UTF_8) }
        val stderrFuture = pool.submit<String> { proc.errorStream.readNBytes(64 * 1024).toString(Charsets.UTF_8) }
        val completed = proc.waitFor(timeoutSeconds.coerceIn(1L, 120L), TimeUnit.SECONDS)
        if (!completed) {
            proc.destroyForcibly()
            activeCommandProcess = null
            pool.shutdownNow()
            val duration = System.currentTimeMillis() - start
            return SovereignToolOutput(
                "run_command",
                success = false,
                output = "Command timed out after ${timeoutSeconds}s.",
                stdout = "",
                stderr = "",
                exitCode = null,
                durationMs = duration,
                timedOut = true,
            )
        }
        val stdout = runCatching { stdoutFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
        val stderr = runCatching { stderrFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
        pool.shutdown()
        val code = proc.exitValue()
        val duration = System.currentTimeMillis() - start
        activeCommandProcess = null
        val output = buildString {
            if (stdout.isNotBlank()) append(stdout.trimEnd())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(stderr.trimEnd())
            }
        }.trim().ifEmpty { "(exit $code)" }
        return SovereignToolOutput(
            "run_command",
            success = code == 0,
            output = output,
            stdout = stdout,
            stderr = stderr,
            exitCode = code,
            durationMs = duration,
        )
    }

    fun cancelActiveCommand() {
        activeCommandProcess?.destroyForcibly()
        activeCommandProcess = null
    }

    fun rewindArtifact(checkpointId: String): Boolean = workspaceManager.rewindToCheckpoint(checkpointId)

    fun setConnectorTools(tools: com.lamsa.agent.core.ConnectorTools?, gate: com.lamsa.agent.core.UserGate = DenyConnectorGate) {
        connectorTools = tools
        connectorGate = gate
    }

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
