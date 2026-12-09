package com.lamsa.agent.ui.coding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.coding.WorkspaceEntry
import com.lamsa.agent.coding.WorkspaceProject
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import com.lamsa.agent.R

@Composable
fun WorkspaceScreen(
    selectedProjectId: String?,
    onSelectProject: (String) -> Unit,
    onBack: () -> Unit,
    onBuildZip: (String) -> Unit,
) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workspace = AppGraph.coding.workspace

    var projects by remember { mutableStateOf(workspace.listProjects()) }
    val activeId = selectedProjectId?.takeIf { id -> projects.any { it.id == id } } ?: projects.firstOrNull()?.id
    var currentDir by remember(activeId) { mutableStateOf("") }
    var entries by remember(activeId, currentDir) {
        mutableStateOf(
            if (activeId != null) runCatching { workspace.listFiles(activeId, currentDir) }.getOrDefault(emptyList())
            else emptyList(),
        )
    }
    var viewingFile by remember { mutableStateOf<Pair<String, String>?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var showGoToDialog by remember { mutableStateOf(false) }
    var goToPath by remember { mutableStateOf("") }

    fun refresh() {
        projects = workspace.listProjects()
        val id = selectedProjectId?.takeIf { p -> projects.any { it.id == p } } ?: projects.firstOrNull()?.id
        entries = if (id != null) runCatching { workspace.listFiles(id, currentDir) }.getOrDefault(emptyList()) else emptyList()
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    runCatching {
                        val name = "imported-${System.currentTimeMillis() / 1000}"
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val proj = workspace.importZip(name, stream)
                            onSelectProject(proj.id)
                            tr("Imported project: ${proj.id}", "تم استيراد المشروع: ${proj.id}")
                        } ?: tr("Could not open selected file", "تعذر فتح الملف المحدد")
                    }.getOrElse { it.message ?: "Import error" }
                }
                statusMessage = msg
                refresh()
            }
        }
    }

    val docUploader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val id = activeId ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    runCatching {
                        val fileName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "uploaded_file.txt" } ?: "uploaded_file.txt"
                        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                        val targetRel = if (currentDir.isEmpty()) fileName else "$currentDir/$fileName"
                        workspace.writeFile(id, targetRel, text)
                        tr("Uploaded $targetRel", "تم رفع $targetRel")
                    }.getOrElse { it.message ?: "Upload error" }
                }
                statusMessage = msg
                refresh()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Project Explorer", "مستكشف المشاريع"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "رجوع")) }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showNewProjectDialog = true }) { Text(tr("New Project", "مشروع جديد")) }
            OutlinedButton(onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed")) }) {
                Text(tr("Import ZIP", "استيراد ZIP"))
            }
            if (activeId != null) {
                OutlinedButton(onClick = { docUploader.launch(arrayOf("*/*")) }) { Text(tr("Upload", "رفع ملف")) }
            }
        }

        statusMessage?.let { msg ->
            Text(msg, color = c.accent, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
        }

        if (projects.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                projects.forEach { proj: WorkspaceProject ->
                    val selected = proj.id == activeId
                    Text(
                        "${proj.name} (${proj.fileCount})",
                        color = if (selected) c.bg else c.text,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) c.accent else c.surface)
                            .clickable {
                                onSelectProject(proj.id)
                                currentDir = ""
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (activeId != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                // WP-7: the working directory is a clickable chip — tap to jump straight to a path.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = "/$activeId/${currentDir}",
                        style = MonoStyle.copy(fontSize = 12.sp, color = c.accent),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showGoToDialog = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (currentDir.isNotEmpty()) {
                        TextButton(onClick = {
                            currentDir = currentDir.substringBeforeLast('/', "")
                        }) { Text(tr("Up", "للأعلى")) }
                    }
                    TextButton(onClick = { onBuildZip(activeId) }) { Text(tr("Export ZIP", "تصدير ZIP")) }
                }
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(entries) { entry: WorkspaceEntry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface)
                        .clickable {
                            if (entry.isDirectory) {
                                currentDir = entry.relativePath
                            } else if (activeId != null) {
                                val text = runCatching { workspace.readFile(activeId, entry.relativePath) }.getOrElse { it.message ?: "" }
                                viewingFile = entry.relativePath to text
                            }
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            if (entry.isDirectory) "📁 ${entry.name}/" else "📄 ${entry.name}",
                            style = MonoStyle.copy(fontSize = 14.sp, color = c.text),
                        )
                    }
                    if (!entry.isDirectory) {
                        Text("${entry.sizeBytes} " + stringResource(R.string.unit_bytes), color = c.textSub, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    viewingFile?.let { (path, content) ->
        AlertDialog(
            onDismissRequest = { viewingFile = null },
            title = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(path, style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                }
            },
            text = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(Modifier.height(320.dp).verticalScroll(rememberScrollState())) {
                        Text(content, style = MonoStyle.copy(fontSize = 12.sp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingFile = null }) { Text(tr("Close", "إغلاق")) }
            },
        )
    }


    if (showGoToDialog) {
        AlertDialog(
            onDismissRequest = { showGoToDialog = false },
            title = { Text(tr("Go to folder", "الانتقال إلى مجلد")) },
            text = {
                OutlinedTextField(
                    value = goToPath,
                    onValueChange = { goToPath = it },
                    label = { Text(tr("Relative path", "مسار نسبي")) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    currentDir = goToPath.trim().trim('/').trimEnd('/')
                    goToPath = ""
                    showGoToDialog = false
                }) { Text(tr("Go", "انتقال")) }
            },
            dismissButton = {
                TextButton(onClick = { showGoToDialog = false }) { Text(tr("Cancel", "إلغاء")) }
            },
        )
    }

    if (showNewProjectDialog) {
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text(tr("Create Project", "إنشاء مشروع جديد")) },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    label = { Text(tr("Project name", "اسم المشروع")) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newProjectName.trim()
                    if (name.isNotEmpty()) {
                        runCatching {
                            val created = workspace.createProject(name, "kotlin")
                            onSelectProject(created.id)
                            statusMessage = tr("Created ${created.id}", "تم إنشاء ${created.id}")
                        }.onFailure { statusMessage = it.message }
                        newProjectName = ""
                        showNewProjectDialog = false
                        refresh()
                    }
                }) { Text(tr("Create", "إنشاء")) }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) { Text(tr("Cancel", "إلغاء")) }
            },
        )
    }
}
