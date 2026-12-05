package com.lamsa.agent.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.core.SovereignExecutionMode
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.ToolRiskLevel
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.tools.FileDiffArtifact
import com.lamsa.agent.tools.LamsaSlashSkill
import com.lamsa.agent.tools.SovereignToolKitExecutor
import com.lamsa.agent.ui.theme.LamsaGeometricMark
import com.lamsa.agent.workspace.PosixWorkspaceManager
import com.lamsa.agent.workspace.SafGitSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class StitchChatItem(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val diffArtifact: FileDiffArtifact? = null,
    val rewound: Boolean = false,
)

/**
 * Active Google Stitch-inspired minimalist Pocket OS & Coding Agent UI:
 * - Clean Charcoal/Violet Dark Mode (#121212 / #8C7BFF) & Light Mode (#F9F9FB / #5C3BFE)
 * - Side Drawer with "Select Project Folder" (SAF Directory Picker) + PosixWorkspaceManager/SafGitSync indexing
 * - Slash Skills (`/research`, `/translate`, `/reverse`, `/fix`)
 * - Floating Glassmorphism Bottom Input Bar (`+`, `Mic`, `Send`)
 * - Clickable Diff Artifact Cards with Red/Green Diff Viewer & instant ShadowCheckpoint Rewind
 */
@Composable
fun StitchPocketOsScreen(
    onOpenClassicSettings: () -> Unit,
) {
    val context = LocalContext.current
    val isArabic = Lang.arabic
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val workspaceRoot = remember {
        File(context.filesDir, "lamsa_workspace").apply { mkdirs() }
    }
    val workspaceManager = remember(workspaceRoot) { PosixWorkspaceManager(workspaceRoot) }
    val toolExecutor = remember(workspaceRoot) { SovereignToolKitExecutor(workspaceRoot, workspaceManager) }

    var activeProjectName by remember { mutableStateOf(if (isArabic) "مساحة عمل لمسة" else "Lamsa Workspace") }
    var indexedSummary by remember { mutableStateOf("") }
    var executionMode by remember { mutableStateOf(SovereignExecutionMode.FLOW) }
    var selectedDrawerDest by remember { mutableStateOf<StitchDrawerDestination?>(StitchDrawerDestination.PROJECTS) }
    var inputText by remember { mutableStateOf("") }
    var activeDiffDialog by remember { mutableStateOf<FileDiffArtifact?>(null) }

    val messages = remember {
        mutableStateListOf(
            StitchChatItem(
                id = "welcome",
                fromUser = false,
                text = if (isArabic) {
                    "أهلاً بك في لمسة (Pocket OS). اختر مجلد المشروع من القائمة الجانبية أو استخدم الأوامر السريعة: /research و /translate و /reverse و /fix."
                } else {
                    "Welcome to Lamsa Pocket OS. Select a project folder from the drawer or run slash skills: /research, /translate, /reverse, /fix."
                },
            ),
        )
    }

    // SAF Directory Picker for "Select Project Folder"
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
            scope.launch {
                val summary = withContext(Dispatchers.IO) {
                    importSafTreeIntoWorkspace(context, treeUri, workspaceRoot)
                    val manifest = SafGitSync.computeManifest(workspaceManager, workspaceRoot)
                    val repoMap = workspaceManager.buildRepoMap(maxFiles = 80)
                    val symbolCount = repoMap.sumOf { it.symbols.size }
                    "${manifest.size} files · $symbolCount symbols"
                }
                indexedSummary = summary
                messages.add(
                    StitchChatItem(
                        id = "ws-${System.currentTimeMillis()}",
                        fromUser = false,
                        text = if (isArabic) {
                            "تم ربط وفهرسة مجلد المشروع «$folderName» عبر SAF ($summary)."
                        } else {
                            "Workspace '$folderName' synced & indexed via SAF ($summary)."
                        },
                    ),
                )
            }
        }
    }

    fun submitPrompt(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        messages.add(StitchChatItem("u-${System.currentTimeMillis()}", fromUser = true, text = text))
        inputText = ""

        scope.launch {
            val slashReply = withContext(Dispatchers.IO) { toolExecutor.handleSlashSkill(text) }
            if (slashReply != null) {
                messages.add(StitchChatItem("a-${System.currentTimeMillis()}", fromUser = false, text = slashReply))
                return@launch
            }

            // Direct executable tool shortcuts (read / search / cmd / demo patch)
            val resultItem = withContext(Dispatchers.IO) {
                when {
                    text.startsWith("read ", ignoreCase = true) -> {
                        val path = text.substringAfter(" ").trim()
                        val out = toolExecutor.execute(SovereignToolCall("read_file", mapOf("path" to path)))
                        StitchChatItem("a-${System.currentTimeMillis()}", false, out.output)
                    }
                    text.startsWith("search ", ignoreCase = true) -> {
                        val q = text.substringAfter(" ").trim()
                        val out = toolExecutor.execute(SovereignToolCall("search_workspace", mapOf("regex" to q)))
                        StitchChatItem("a-${System.currentTimeMillis()}", false, out.output)
                    }
                    text.startsWith("cmd ", ignoreCase = true) -> {
                        val c = text.substringAfter(" ").trim()
                        val out = toolExecutor.execute(SovereignToolCall("run_command", mapOf("cmd" to c)))
                        StitchChatItem("a-${System.currentTimeMillis()}", false, out.output)
                    }
                    else -> {
                        // Index workspace & answer with real Repo Map context
                        val repoMap = workspaceManager.buildRepoMap(maxFiles = 40)
                        val latestArtifact = toolExecutor.diffArtifacts.lastOrNull()
                        val reply = if (isArabic) {
                            "وضع ${executionMode.name} جاهز في «$activeProjectName» (${repoMap.size} ملفات مفهرسة). استخدم `read <path>` أو `search <regex>` أو `cmd <command>` أو أوامر `/` السريعة، أو افتح الإعدادات لربط نموذج سحابي."
                        } else {
                            "${executionMode.name} mode ready in '$activeProjectName' (${repoMap.size} indexed files). Use `read <path>`, `search <regex>`, `cmd <command>`, or `/` skills — or open Settings to configure your cloud LLM key."
                        }
                        StitchChatItem("a-${System.currentTimeMillis()}", false, reply, diffArtifact = latestArtifact)
                    }
                }
            }
            messages.add(resultItem)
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
                    // Select Project Folder (SAF)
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
                        autonomyModeLabel = if (indexedSummary.isNotBlank()) "${executionMode.name} · $indexedSummary" else "${executionMode.name} Mode",
                        selectedDestination = selectedDrawerDest,
                        onSelectDestination = { dest ->
                            selectedDrawerDest = dest
                            scope.launch { drawerState.close() }
                            if (dest == StitchDrawerDestination.SETTINGS || dest == StitchDrawerDestination.MCP_HUB) {
                                onOpenClassicSettings()
                            } else if (dest == StitchDrawerDestination.PROJECTS) {
                                folderPicker.launch(null)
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
            // Minimal Stitch Top Header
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
                            Text(
                                text = indexedSummary,
                                color = colors.onSurfaceVariant,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                // Flow / Ask Mode Toggle Pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier.clickable {
                        executionMode = if (executionMode == SovereignExecutionMode.FLOW) {
                            SovereignExecutionMode.ASK
                        } else {
                            SovereignExecutionMode.FLOW
                        }
                    },
                ) {
                    Text(
                        text = if (executionMode == SovereignExecutionMode.FLOW) "● Flow" else "○ Ask",
                        color = colors.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Central Chat Stream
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
                            Text(
                                text = item.text,
                                color = colors.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }

                        // Clickable Diff Artifact Card + Instant Rewind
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
                                            val ok = toolExecutor.rewindArtifact(artifact.checkpointId)
                                            if (ok) {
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
                    }
                }
            }

            // Slash Skills Quick Bar (/research, /translate, /reverse, /fix)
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
                        Text(
                            text = skill.command,
                            color = colors.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Floating Glassmorphism Input Bar (+, Microphone, Send)
            StitchFloatingInputBar(
                value = inputText,
                onValueChange = { inputText = it },
                onAttachClick = { folderPicker.launch(null) },
                onVoiceClick = { onOpenClassicSettings() },
                onSendClick = { submitPrompt(inputText) },
                arabic = isArabic,
            )
        }
    }

    // Red/Green Diff Viewer Dialog with Instant Rewind
    val dialogArtifact = activeDiffDialog
    if (dialogArtifact != null) {
        AlertDialog(
            onDismissRequest = { activeDiffDialog = null },
            title = {
                Text(
                    text = dialogArtifact.relativePath,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )
            },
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
