package com.lamsa.agent.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.StitchPreferencesStore
import com.lamsa.agent.core.SovereignApprovalGate
import com.lamsa.agent.core.SovereignExecutionMode
import com.lamsa.agent.core.SovereignLoop
import com.lamsa.agent.core.SovereignSubagentResult
import com.lamsa.agent.core.SovereignSubagentRunner
import com.lamsa.agent.core.LoopStopReason
import com.lamsa.agent.core.LoopTraceEvent
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.memory.PersistentChatMemoryStore
import com.lamsa.agent.models.LamsaLiveLlmPlanner
import com.lamsa.agent.models.LlmEndpointConfig
import com.lamsa.agent.tools.FileDiffArtifact
import com.lamsa.agent.tools.FolderSummaryArtifact
import com.lamsa.agent.tools.WorkspaceFileArtifact
import com.lamsa.agent.tools.LamsaSlashSkill
import com.lamsa.agent.tools.SovereignToolKitExecutor
import com.lamsa.agent.ui.theme.LamsaGeometricMark
import com.lamsa.agent.workspace.PosixWorkspaceManager
import com.lamsa.agent.workspace.SafGitSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import java.io.File
import androidx.compose.ui.res.stringResource
import com.lamsa.agent.R

private data class StitchChatItem(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val traceSummary: String = "",
    val diffArtifact: FileDiffArtifact? = null,
    val additionalDiffArtifacts: List<FileDiffArtifact> = emptyList(),
    val folderSummaryArtifact: FolderSummaryArtifact? = null,
    val fileArtifacts: List<WorkspaceFileArtifact> = emptyList(),
    val rewound: Boolean = false,
    val traceEvents: List<LoopTraceEvent> = emptyList(),
    val executionStopReason: LoopStopReason? = null,
)

@Composable
fun StitchPocketOsScreen(
    prefsStore: StitchPreferencesStore,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val isArabic = Lang.arabic
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val initialPrefs = remember { prefsStore.load() }
    val workspaceRoot = remember { File(context.filesDir, "lamsa_workspace").apply { mkdirs() } }
    val memoryStore = remember { PersistentChatMemoryStore(File(context.filesDir, "lamsa_chat_memory.jsonl")) }
    val workspaceManager = remember(workspaceRoot) { PosixWorkspaceManager(workspaceRoot) }
    var activeProjectName by remember { mutableStateOf(initialPrefs.activeProjectName) }
    var observationContextProject by remember { mutableStateOf<String?>(null) }
    val observationRepository = remember {
        com.lamsa.agent.memory.AndroidObservationRepository(
            com.lamsa.agent.chat.ChatDb.get(context).writable,
        )
    }
    val observationService = remember {
        com.lamsa.agent.memory.ObservationService(
            repository = observationRepository,
            projectProvider = { activeProjectName.ifBlank { "default" } },
            sessionProvider = { "stitch-session" },
        )
    }

    val toolExecutor = remember(workspaceRoot, observationRepository, observationService) {
        SovereignToolKitExecutor(
            workspaceRoot = workspaceRoot,
            workspaceManager = workspaceManager,
            http = AppGraph.http,
            memoryStore = memoryStore,
            sqliteMemory = AppGraph.memories,
            conversationSearch = com.lamsa.agent.chat.SqliteConversationSearch(context),
            appContext = context.applicationContext,
            phoneActionHandler = { action, target, payload ->
                executeOfficialPhoneIntent(context, action, target, payload)
            },
            observationToolModule = com.lamsa.agent.memory.ObservationToolModule(
                observationRepository,
                observationService,
            ),
        )
    }

    var indexedSummary by remember { mutableStateOf("") }
    var executionMode by remember { mutableStateOf(initialPrefs.executionMode) }
    var selectedDrawerDest by remember { mutableStateOf<StitchDrawerDestination?>(StitchDrawerDestination.PROJECTS) }
    var inputText by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var cancelRequested by remember { mutableStateOf(false) }
    var stopReason by remember { mutableStateOf<LoopStopReason?>(null) }
    val liveTraceEvents = remember { mutableStateListOf<LoopTraceEvent>() }
    var activeDiffDialog by remember { mutableStateOf<FileDiffArtifact?>(null) }
    var activeSummaryDialog by remember { mutableStateOf<FolderSummaryArtifact?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Persistent Settings Dialog Fields
    var baseUrlInput by remember { mutableStateOf(initialPrefs.customBaseUrl.ifBlank { "https://openrouter.ai/api/v1/" }) }
    var apiKeyInput by remember { mutableStateOf(initialPrefs.customApiKey) }
    var modelIdInput by remember { mutableStateOf(initialPrefs.customModelId.ifBlank { "nvidia/nemotron-3.5-super-vl:free" }) }

    val messages = remember { mutableStateListOf<StitchChatItem>() }

    // Restore persistent long-term chat memory on launch
    LaunchedEffect(Unit) {
        val restored = withContext(Dispatchers.IO) { memoryStore.loadAll(limit = 40) }
        restored.forEachIndexed { idx, turn ->
            messages.add(
                StitchChatItem(
                    id = "mem-$idx-${turn.timestampMs}",
                    fromUser = turn.role == "user",
                    text = turn.content,
                    traceSummary = turn.trace,
                ),
            )
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val folderName = extractFolderDisplayName(treeUri)
            activeProjectName = folderName
            prefsStore.saveWorkspace(folderName, treeUri.toString())
            scope.launch {
                val summary = withContext(Dispatchers.IO) {
                    importSafTreeIntoWorkspace(context, treeUri, workspaceRoot)
                    val manifest = SafGitSync.computeManifest(workspaceManager, workspaceRoot)
                    val repoMap = workspaceManager.buildRepoMap(maxFiles = 80)
                    "${manifest.size} files · ${repoMap.sumOf { it.symbols.size }} symbols"
                }
                indexedSummary = summary
            }
        }
    }

    fun submitPrompt(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        if (isRunning) {
            Toast.makeText(
                context,
                if (isArabic) "المهمة ما زالت تعمل. أوقفها أو انتظر قبل إرسال طلب جديد." else "A task is still running. Stop it or wait before sending another request.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        messages.add(StitchChatItem("u-${System.currentTimeMillis()}", fromUser = true, text = text))
        inputText = ""
        isRunning = true
        cancelRequested = false
        stopReason = null
        liveTraceEvents.clear()

        scope.launch {
            try {
                val replyItem = withContext(Dispatchers.IO) {
                    memoryStore.append(PersistentChatMemoryStore.MemoryTurn("user", text))
                    val persisted = prefsStore.load()
                    val config = LlmEndpointConfig.resolve(persisted, AppGraph.settings)
                    if (config.requiresApiKey()) {
                        return@withContext StitchChatItem(
                            id = "err-${System.currentTimeMillis()}",
                            fromUser = false,
                            text = "الرجاء إدخال مفتاح API في الإعدادات أولاً.",
                        )
                    }

                    val connectorTools = try {
                        withTimeoutOrNull(3_000L) { AppGraph.connectors.forRun() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    toolExecutor.setConnectorTools(connectorTools)
                    val priorArtifactsCount = toolExecutor.diffArtifacts.size
                    val priorSummaryCount = toolExecutor.folderSummaryArtifacts.size
                    val priorFileCount = toolExecutor.fileArtifacts.size
                    val recentObservations = if (observationContextProject != activeProjectName) {
                        try {
                            observationService.recentIndex(activeProjectName).also {
                                observationContextProject = activeProjectName
                            }
                        } catch (_: Exception) {
                            ""
                        }
                    } else {
                        ""
                    }
                    val memorySummary = memoryStore.buildCompactedMemorySummary(recentKeepCount = 6) +
                        if (recentObservations.isBlank()) "" else "\n\nRecent project decisions:\n$recentObservations"
                    val planner = LamsaLiveLlmPlanner(
                        config = config,
                        http = AppGraph.http,
                        longTermMemorySummary = memorySummary,
                        additionalTools = connectorTools?.specs.orEmpty(),
                    )
                    messages.dropLast(1).takeLast(6).forEach { m ->
                        planner.appendPriorTurn(if (m.fromUser) "user" else "assistant", m.text)
                    }

                    val subagentRunner = SovereignSubagentRunner { task, mode ->
                        val childPlanner = LamsaLiveLlmPlanner(
                            config = config,
                            http = AppGraph.http,
                            longTermMemorySummary = memorySummary,
                            allowSubagents = false,
                            additionalTools = connectorTools?.specs.orEmpty(),
                        )
                        val childLoop = SovereignLoop(
                            planner = childPlanner,
                            dispatcher = toolExecutor,
                            approvalGate = SovereignApprovalGate { _, childMode -> childMode == SovereignExecutionMode.FLOW },
                            maxSteps = 12,
                        )
                        val childResult = childLoop.run(goal = task, mode = mode)
                        SovereignSubagentResult(
                            output = childResult.finalMessage,
                            success = childResult.stopReason == LoopStopReason.COMPLETED && childResult.finalMessage.isNotBlank(),
                            events = childResult.events,
                        )
                    }
                    val loop = SovereignLoop(
                        planner = planner,
                        dispatcher = toolExecutor,
                        approvalGate = SovereignApprovalGate { _, mode -> mode == SovereignExecutionMode.FLOW },
                        maxSteps = 12,
                        subagentRunner = subagentRunner,
                    )

                    val expandedGoal = toolExecutor.expandSlashSkillPrompt(text)
                    val result = loop.run(
                        goal = expandedGoal,
                        mode = executionMode,
                        onTraceEvent = { event ->
                            scope.launch(Dispatchers.Main) {
                                val eventId = event.runEvent?.id
                                val existing = liveTraceEvents.indexOfFirst { it.runEvent?.id == eventId }
                                if (existing >= 0) liveTraceEvents[existing] = event else liveTraceEvents.add(event)
                            }
                        },
                        isCancelled = { cancelRequested },
                    )
                    stopReason = result.stopReason

                    val newDiffArtifacts = toolExecutor.diffArtifacts.drop(priorArtifactsCount)
                    val newSummaryArtifact = toolExecutor.folderSummaryArtifacts
                        .drop(priorSummaryCount)
                        .lastOrNull()
                    val newFileArtifacts = toolExecutor.fileArtifacts.drop(priorFileCount)
                    val toolSteps = result.events
                        .filter { it.status != com.lamsa.agent.core.RunEventStatus.RUNNING && !it.output.isNullOrBlank() }
                        .joinToString("\n") { event ->
                            "• ${event.title}: ${event.output?.take(160).orEmpty()}"
                        }

                    memoryStore.append(
                        PersistentChatMemoryStore.MemoryTurn("assistant", result.finalMessage, toolSteps),
                    )
                    StitchChatItem(
                        id = "a-${System.currentTimeMillis()}",
                        fromUser = false,
                        text = result.finalMessage,
                        traceSummary = toolSteps,
                        diffArtifact = newDiffArtifacts.lastOrNull(),
                        additionalDiffArtifacts = newDiffArtifacts.dropLast(1),
                        folderSummaryArtifact = newSummaryArtifact,
                        fileArtifacts = newFileArtifacts,
                        traceEvents = result.trace,
                        executionStopReason = result.stopReason,
                    )
                }
                messages.add(replyItem)
            } catch (t: Throwable) {
                stopReason = if (cancelRequested) LoopStopReason.CANCELLED else LoopStopReason.MAX_STEPS_REACHED
                messages.add(
                    StitchChatItem(
                        id = "ex-${System.currentTimeMillis()}",
                        fromUser = false,
                        text = "حدث خطأ أثناء تنفيذ الطلب: ${t.message}",
                    ),
                )
            } finally {
                try {
                    toolExecutor.flushObservations()
                } catch (_: Exception) {
                }
                isRunning = false
            }
        }
    }

    val colors = MaterialTheme.colorScheme

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = colors.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(vertical = 8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .clickable {
                                scope.launch { drawerState.close() }
                                folderPicker.launch(null)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StitchLineIcon(glyph = StitchIconGlyph.FOLDER, tint = colors.primary)
                            Text(
                                text = if (isArabic) "اختيار مجلد المشروع (SAF)" else "Select Project Folder",
                                color = colors.primary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                        }
                    }

                    StitchNavigationDrawerContent(
                        activeWorkspaceName = activeProjectName,
                        autonomyModeLabel = if (indexedSummary.isNotBlank()) {
                            "${executionModeLabel(executionMode, isArabic)} · $indexedSummary"
                        } else {
                            "${executionModeLabel(executionMode, isArabic)} mode"
                        },
                        selectedDestination = selectedDrawerDest,
                        onSelectDestination = { dest ->
                            selectedDrawerDest = dest
                            scope.launch { drawerState.close() }
                            when (dest) {
                                StitchDrawerDestination.SETTINGS -> showSettingsDialog = true
                                StitchDrawerDestination.PROJECTS -> folderPicker.launch(null)
                            }
                        },
                        arabic = isArabic,
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { scope.launch { drawerState.open() } },
                        contentAlignment = Alignment.Center,
                    ) {
                        StitchLineIcon(glyph = StitchIconGlyph.MENU, tint = colors.onBackground)
                    }
                    LamsaGeometricMark(size = 24.dp, tint = colors.primary)
                    Column {
                        Text(
                            text = activeProjectName,
                            color = colors.onBackground,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        if (indexedSummary.isNotBlank()) {
                            Text(text = indexedSummary, color = colors.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier.clickable {
                        val next = if (executionMode == SovereignExecutionMode.FLOW) {
                            SovereignExecutionMode.PLAN
                        } else {
                            SovereignExecutionMode.FLOW
                        }
                        executionMode = next
                        prefsStore.saveExecutionMode(next)
                    },
                ) {
                    Text(
                        text = when (executionMode) {
                            SovereignExecutionMode.FLOW -> if (isArabic) "● تنفيذ" else "● Build"
                            SovereignExecutionMode.PLAN -> if (isArabic) "○ تخطيط" else "○ Plan"
                            SovereignExecutionMode.ASK -> if (isArabic) "○ اسأل" else "○ Ask"
                            SovereignExecutionMode.SANDBOX -> if (isArabic) "● عزل" else "● Sandbox"
                        },
                        color = colors.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { item ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (item.fromUser) Alignment.End else Alignment.Start,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (item.fromUser) colors.primary.copy(alpha = 0.18f) else colors.surface,
                            border = BorderStroke(
                                1.dp,
                                if (item.fromUser) colors.primary.copy(alpha = 0.4f) else colors.outline,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                if (item.traceSummary.isNotBlank() && item.traceEvents.isEmpty()) {
                                    Text(
                                        text = item.traceSummary,
                                        color = colors.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                    )
                                }
                                Text(text = item.text, color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
                            }
                        }

                        if (!item.fromUser && item.traceEvents.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            RunEventTimelineCard(
                                events = item.traceEvents.mapNotNull { it.runEvent },
                                isRunning = false,
                                stopReason = item.executionStopReason,
                                arabic = isArabic,
                                onStop = {},
                            )
                        }

                        val artifact = item.diffArtifact
                        if (artifact != null) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeDiffDialog = artifact },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isArabic) "تم تعديل الملف ${artifact.relativePath}" else "Edited ${artifact.relativePath}",
                                            color = colors.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        )
                                        Text(
                                            text = if (item.rewound) "Rewound ✓" else "Tap to inspect Diff",
                                            color = colors.onSurfaceVariant,
                                            fontSize = 11.sp,
                                        )
                                    }

                                    TextButton(
                                        onClick = {
                                            if (toolExecutor.rewindArtifact(artifact.checkpointId)) {
                                                val idx = messages.indexOfFirst { it.id == item.id }
                                                if (idx >= 0) messages[idx] = item.copy(rewound = true)
                                            }
                                        },
                                    ) {
                                        Text(if (isArabic) "تراجع (Rewind)" else "Rewind", color = colors.primary)
                                    }
                                }
                            }
                        }
                        item.additionalDiffArtifacts.forEach { artifact ->
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth().clickable { activeDiffDialog = artifact },
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = if (isArabic) "تعديل ${artifact.relativePath}" else "Edited ${artifact.relativePath}",
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(if (isArabic) "اضغط لعرض Diff" else "Tap to inspect Diff", color = colors.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                        }
                        item.fileArtifacts.forEach { file ->
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    activeSummaryDialog = FolderSummaryArtifact(file.id, file.relativePath, file.contents)
                                },
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = if (isArabic) "ملف ${file.relativePath}" else "File ${file.relativePath}",
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(if (isArabic) "اضغط لفتح الملف داخل التطبيق" else "Tap to open inside Lamsa", color = colors.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                        }
                        item.folderSummaryArtifact?.let { summary ->
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSummaryDialog = summary },
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = if (isArabic) "ملخص المجلد · ${summary.relativePath}" else "Folder summary · ${summary.relativePath}",
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(
                                        text = if (isArabic) "اضغط لفتح الملف داخل لمسة" else "Tap to open in Lamsa",
                                        color = colors.onSurfaceVariant,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }

                if (isRunning) {
                    item(key = "thinking_indicator") {
                        RunEventTimelineCard(
                            events = liveTraceEvents.mapNotNull { it.runEvent },
                            isRunning = isRunning,
                            stopReason = stopReason,
                            arabic = isArabic,
                            onStop = {
                                cancelRequested = true
                                toolExecutor.cancelActiveCommand()
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LamsaSlashSkill.entries.forEach { skill ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.outline, RoundedCornerShape(999.dp))
                            .clickable { inputText = "${skill.command} " }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(text = skill.command, color = colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            StitchFloatingInputBar(
                value = inputText,
                onValueChange = { inputText = it },
                onAttachClick = { folderPicker.launch(null) },
                onVoiceClick = { showSettingsDialog = true },
                onSendClick = { submitPrompt(inputText) },
                arabic = isArabic,
            )
        }
    }

    // Built-in Persistent Settings Dialog (replaces bouncing into legacy UI)
    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text(if (isArabic) "إعدادات لمسة الدائمة" else "Lamsa Settings", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (isArabic) "الوضع الداكن" else "Dark Mode")
                        Switch(checked = darkTheme, onCheckedChange = onToggleDarkTheme)
                    }
                    OutlinedTextField(
                        value = baseUrlInput,
                        onValueChange = { baseUrlInput = it },
                        label = { Text(stringResource(R.string.pocket_api_base_url)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(stringResource(R.string.pocket_api_key)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = modelIdInput,
                        onValueChange = { modelIdInput = it },
                        label = { Text(stringResource(R.string.pocket_model_id)) },
                        singleLine = true,
                    )
                    TextButton(
                        onClick = {
                            memoryStore.clear()
                            messages.clear()
                        },
                    ) {
                        Text(if (isArabic) "مسح ذاكرة المحادثة" else "Clear Chat Memory", color = Color(0xFFFF6B6B))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        prefsStore.saveApiConfig(baseUrlInput, apiKeyInput, modelIdInput)
                        showSettingsDialog = false
                    },
                ) {
                    Text(if (isArabic) "حفظ دائم" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            },
        )
    }

    // Red/Green Diff Viewer Dialog with Instant Rewind
    val dialogArtifact = activeDiffDialog
    if (dialogArtifact != null) {
        AlertDialog(
            onDismissRequest = { activeDiffDialog = null },
            title = { Text(dialogArtifact.relativePath, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    dialogArtifact.oldText.lines().forEach { line ->
                        Text(
                            text = "- $line",
                            color = Color(0xFFFF6B6B),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x26FF4D4D))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    dialogArtifact.newText.lines().forEach { line ->
                        Text(
                            text = "+ $line",
                            color = Color(0xFF4ADE80),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x2622C55E))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        toolExecutor.rewindArtifact(dialogArtifact.checkpointId)
                        activeDiffDialog = null
                    },
                ) {
                    Text(if (isArabic) "تراجع فوري (Rewind)" else "Rewind File")
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDiffDialog = null }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            },
        )
    }
    val summaryDialog = activeSummaryDialog
    if (summaryDialog != null) {
        AlertDialog(
            onDismissRequest = { activeSummaryDialog = null },
            title = { Text(summaryDialog.relativePath, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
            text = {
                if (summaryDialog.relativePath.endsWith(".html", ignoreCase = true)) {
                    HtmlFileViewer(
                        html = summaryDialog.contents,
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                    )
                } else {
                    Text(
                        text = summaryDialog.contents,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { activeSummaryDialog = null }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            },
        )
    }
}

@Composable
private fun StitchLiveExecutionCard(
    events: List<LoopTraceEvent>,
    isRunning: Boolean,
    stopReason: LoopStopReason?,
    arabic: Boolean,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(isRunning) }
    var showAllEvents by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val startedAt = events.firstOrNull()?.timestampMs ?: now
    val accent = Color(0xFF9B6BFF)
    val success = Color(0xFF25C995)
    val danger = Color(0xFFFF5577)
    val warning = Color(0xFFFFB84D)

    LaunchedEffect(isRunning) {
        if (isRunning) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        } else now = System.currentTimeMillis()
    }
    LaunchedEffect(stopReason) {
        when (stopReason) {
            LoopStopReason.DOOM_LOOP_HALTED,
            LoopStopReason.MAX_STEPS_REACHED,
            LoopStopReason.FAILED,
            LoopStopReason.USER_DENIED -> expanded = true
            LoopStopReason.CANCELLED,
            LoopStopReason.COMPLETED -> expanded = false
            null -> Unit
        }
    }

    val statusColor = when {
        isRunning -> accent
        stopReason == LoopStopReason.COMPLETED -> success
        stopReason == LoopStopReason.USER_DENIED -> warning
        stopReason == LoopStopReason.CANCELLED -> colors.onSurfaceVariant
        else -> danger
    }
    val statusText = when {
        isRunning -> if (arabic) "جارٍ التنفيذ" else "Executing"
        stopReason == LoopStopReason.CANCELLED -> if (arabic) "تم الإيقاف" else "Stopped"
        stopReason == LoopStopReason.COMPLETED -> if (arabic) "اكتملت المهمة" else "Task completed"
        stopReason == LoopStopReason.USER_DENIED -> if (arabic) "بانتظار الموافقة" else "Awaiting approval"
        stopReason == LoopStopReason.FAILED || stopReason == LoopStopReason.DOOM_LOOP_HALTED || stopReason == LoopStopReason.MAX_STEPS_REACHED ->
            if (arabic) "تعذر إكمال المهمة" else "Execution failed"
        else -> if (arabic) "حالة التنفيذ" else "Execution status"
    }
    val elapsed = ((now - startedAt).coerceAtLeast(0L) / 1000.0)

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    statusText,
                    color = colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (arabic) {
                        "${events.size} أحداث · ${String.format(java.util.Locale.US, "%.1f", elapsed)}ث"
                    } else {
                        "${events.size} events · ${String.format(java.util.Locale.US, "%.1f", elapsed)}s"
                    },
                    color = colors.onSurfaceVariant,
                    fontSize = 11.sp,
                )
            }
            Text(if (expanded) "⌃" else "⌄", color = colors.onSurfaceVariant, fontSize = 16.sp)
        }

        if (isRunning) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(0.34f).height(3.dp).clip(CircleShape).background(accent))
                }
                Text(if (arabic) "يعمل" else "LIVE", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (isRunning) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onStop) {
                    Text(if (arabic) "إيقاف التنفيذ" else "Stop execution", color = danger, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (expanded) {
            androidx.compose.material3.HorizontalDivider(color = colors.outline.copy(alpha = 0.45f))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(if (arabic) "سجل التنفيذ" else "Execution timeline", color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        val log = events.joinToString("\n") { event ->
                            val offset = ((event.timestampMs - startedAt).coerceAtLeast(0L) / 1000.0)
                            String.format(java.util.Locale.US, "+%.1fs", offset) + " | " +
                                humanLoopPhase(event.phase, arabic) +
                                if (event.detail.isBlank()) "" else " | " + event.detail
                        }
                        clipboard.setText(AnnotatedString(log))
                    }) { Text(if (arabic) "نسخ السجل" else "Copy log", fontSize = 10.sp) }
                    if (events.size > 5) {
                        TextButton(onClick = { showAllEvents = !showAllEvents }) {
                            Text(
                                if (showAllEvents) { if (arabic) "آخر 5" else "Latest 5" }
                                else { if (arabic) "عرض الكل" else "Show all" },
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
            if (events.isEmpty()) {
                Text(if (arabic) "بانتظار أول حدث تنفيذ..." else "Waiting for the first execution event...", color = colors.onSurfaceVariant, fontSize = 11.sp)
            } else {
                val visibleEvents = if (showAllEvents) events else events.takeLast(5)
                visibleEvents.forEachIndexed { index, event ->
                    val eventColor = when (event.phase) {
                        "blocked", "doom_loop" -> danger
                        "approval" -> warning
                        "complete", "tool" -> if (event.detail.contains("success=true") || event.detail.contains("exit=0")) success else colors.onSurfaceVariant
                        "cancelled" -> colors.onSurfaceVariant
                        else -> accent
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(10.dp).clip(CircleShape)
                                    .background(eventColor)
                                    .border(2.dp, eventColor.copy(alpha = 0.22f), CircleShape)
                            )
                            if (index != visibleEvents.lastIndex) {
                                Box(Modifier.width(1.dp).height(30.dp).background(colors.outline.copy(alpha = 0.55f)))
                            }
                        }
                        Column(Modifier.weight(1f).padding(bottom = 7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(humanLoopPhase(event.phase, arabic), color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                            if (event.detail.isNotBlank() && event.phase != "thought") {
                                Text(
                                    humanLoopDetail(event.phase, event.detail, arabic),
                                    color = colors.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                        Text(
                            String.format(java.util.Locale.US, "+%.1fs", (event.timestampMs - startedAt).coerceAtLeast(0L) / 1000.0),
                            color = colors.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun humanLoopDetail(phase: String, detail: String, arabic: Boolean): String {
    if (phase == "browse") {
        return if (arabic) "تصفح الويب · $detail" else "Browse web · $detail"
    }
    if (phase == "tool_running" || phase == "tool") {
        val name = detail.substringBefore(':').trim().substringAfterLast("__")
        val readable = when (name) {
            "summarize_folder" -> if (arabic) "فحص المجلد" else "Inspect folder"
            "run_command" -> if (arabic) "تشغيل أمر طرفية" else "Run terminal command"
            "read_file" -> if (arabic) "قراءة ملف" else "Read file"
            "edit_file" -> if (arabic) "تعديل ملف" else "Edit file"
            "write_folder_summary" -> if (arabic) "حفظ ملخص المجلد" else "Write folder summary"
            "search_workspace" -> if (arabic) "البحث في المشروع" else "Search project"
            "web_search" -> if (arabic) "البحث على الويب" else "Search the web"
            "list_workspace_files" -> if (arabic) "عرض ملفات المشروع" else "List project files"
            else -> if (arabic) "تنفيذ مهمة على الجهاز" else "Execute device task"
        }
        val suffix = detail.substringAfter(':', "").trim()
        return if (suffix.isBlank()) readable else "$readable · $suffix"
    }
    return detail
}

private fun executionModeLabel(mode: SovereignExecutionMode, arabic: Boolean): String = when (mode) {
    SovereignExecutionMode.FLOW -> if (arabic) "تنفيذ" else "Build"
    SovereignExecutionMode.PLAN -> if (arabic) "تخطيط" else "Plan"
    SovereignExecutionMode.ASK -> if (arabic) "اسأل" else "Ask"
    SovereignExecutionMode.SANDBOX -> if (arabic) "عزل" else "Sandbox"
}

private fun humanLoopPhase(phase: String, arabic: Boolean): String = when (phase) {
    "thought" -> if (arabic) "ملخص التقدم" else "Progress summary"
    "approval" -> if (arabic) "بانتظار الموافقة" else "Approval"
    "checkpoint" -> if (arabic) "نقطة استعادة" else "Checkpoint"
    "tool_running" -> if (arabic) "تنفيذ الأداة" else "Running tool"
    "tool" -> if (arabic) "نتيجة الأداة" else "Tool result"
    "browse" -> if (arabic) "تصفح الويب" else "Browse web"
    "blocked" -> if (arabic) "موقوف" else "Blocked"
    "doom_loop" -> if (arabic) "تعذر التكرار" else "Repeated action halted"
    "cancelled" -> if (arabic) "أُلغيت العملية" else "Operation cancelled"
    "complete" -> if (arabic) "اكتملت الخطوة" else "Completed"
    else -> if (arabic) "نشاط" else "Activity"
}

private fun executeOfficialPhoneIntent(context: Context, action: String, target: String, payload: String): String {
    return runCatching {
        when (action.lowercase()) {
            "open_app" -> {
                val launch = context.packageManager.getLaunchIntentForPackage(target)
                    ?: return "App package not found: $target"
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                "Opened app: $target"
            }
            "open_settings" -> {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                "Opened Android Settings."
            }
            "compose_sms" -> {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$target"))
                    .putExtra("sms_body", payload)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                "Opened SMS composer for $target (user confirms sending)."
            }
            else -> "Unsupported phone_control action '$action'. Use: open_app, open_settings, compose_sms."
        }
    }.getOrElse { "Phone control failed: ${it.message}" }
}

private fun extractFolderDisplayName(treeUri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
    return docId.substringAfterLast('/').substringAfterLast(':').ifBlank { "Project" }
}

private fun importSafTreeIntoWorkspace(context: Context, treeUri: Uri, targetDir: File, maxFiles: Int = 80) {
    val resolver = context.contentResolver
    val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
    )
    var copied = 0
    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        while (cursor.moveToNext() && copied < maxFiles) {
            val docId = cursor.getString(0) ?: continue
            val name = cursor.getString(1) ?: continue
            val mime = cursor.getString(2) ?: ""
            val size = cursor.getLong(3)
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR || size > 512_000L) continue
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            runCatching {
                resolver.openInputStream(docUri)?.use { input ->
                    File(targetDir, name).outputStream().use { out -> input.copyTo(out) }
                    copied++
                }
            }
        }
    }
}
