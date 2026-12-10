package com.lamsa.agent.ui.connectors

import android.content.Context
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.connectors.DriveFileEntry
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.sync.DriveSyncCenter
import com.lamsa.agent.ui.theme.pu
import androidx.compose.foundation.text.BasicTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

/**
 * The Google Drive section of the Connectors screen, shown once Google is connected. Two honestly
 * separated uses of the same session: the small encrypted app backup (passphrase + real Drive
 * upload/restore) and a browser over the user's ordinary Drive files. Every failure is shown as it
 * happened; nothing reports success before the Drive call came back.
 */
@Composable
fun GoogleDriveSection(connected: Boolean) {
    if (!connected) return
    var browser by remember { mutableStateOf(false) }
    var backupDialog by remember { mutableStateOf(false) }
    var restoreDialog by remember { mutableStateOf(false) }

    Column {
        Text(
            tr("Google Drive"),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = pu.textSub,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { backupDialog = true }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr("Encrypted backup to Drive"), fontSize = 14.5.sp, color = pu.text)
                Text(
                    tr("Skills, conversation index and PIN-sealed keys into the Lamsa Backups folder."),
                    fontSize = 12.sp,
                    color = pu.textSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(tr("Backup"), fontSize = 13.sp, color = pu.accentText, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { restoreDialog = true }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr("Restore from Drive"), fontSize = 14.5.sp, color = pu.text)
                Text(
                    tr("Downloads the latest encrypted backup, decrypts it with the same passphrase, and applies it."),
                    fontSize = 12.sp,
                    color = pu.textSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(tr("Restore"), fontSize = 13.sp, color = pu.accentText, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { browser = true }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr("Browse Drive files"), fontSize = 14.5.sp, color = pu.text)
                Text(
                    tr("Your ordinary Drive: open folders, read text, download, upload, create folders."),
                    fontSize = 12.sp,
                    color = pu.textSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("\u203a", fontSize = 13.sp, color = pu.textSub)
        }
    }

    if (browser) DriveBrowserDialog(onDismiss = { browser = false })
    if (backupDialog) DriveBackupDialog(onDismiss = { backupDialog = false })
    if (restoreDialog) DriveRestoreDialog(onDismiss = { restoreDialog = false })
}

/** One center per action: the capability gate is snapshotted at the moment the user acts. */
private suspend fun center(context: Context): DriveSyncCenter =
    DriveSyncCenter(context.filesDir, AppGraph.settings.capabilityGateSnapshot())

/** Navigable Drive browser over the real REST client: enter folders, preview text, download, upload, mkdir. */
@Composable
private fun DriveBrowserDialog(onDismiss: () -> Unit) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var folderId by remember { mutableStateOf<String?>(null) }
    var breadcrumb by remember { mutableStateOf(listOf<DriveFileEntry>()) }
    var entries by remember { mutableStateOf<List<DriveFileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<String, String>?>(null) }
    var writeMode by remember { mutableStateOf<WriteMode?>(null) }

    suspend fun load(fId: String?) {
        loading = true
        error = null
        try {
            entries = center(context).drive.listFiles(folderId = fId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            entries = emptyList()
        }
        loading = false
    }
    LaunchedEffect(folderId) { load(folderId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(tr("Google Drive"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (breadcrumb.isNotEmpty()) {
                        Text(
                            "\u2b05 " + breadcrumb.last().name,
                            fontSize = 13.sp,
                            color = c.accentText,
                            modifier = Modifier
                                .clickable {
                                    breadcrumb = breadcrumb.dropLast(1)
                                    folderId = breadcrumb.lastOrNull()?.id
                                }
                                .padding(end = 8.dp),
                        )
                    }
                    Text(tr(if (folderId == null) "My Drive" else "Folder"), fontSize = 13.sp, color = c.textSub)
                }
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    if (loading) item { Text(tr("Loading\u2026"), fontSize = 13.sp, color = c.textSub) }
                    error?.let { item { Text(it, fontSize = 12.5.sp, color = c.danger) } }
                    items(entries) { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when {
                                        f.isFolder -> {
                                            breadcrumb = breadcrumb + f
                                            folderId = f.id
                                        }
                                        f.sizeBytes > 2_000_000L -> {
                                            preview = f.name to tr("Too large to preview (>2 MB). Use Download.")
                                        }
                                        else -> scope.launch {
                                            try {
                                                val text = center(context).drive.readFileText(f.id)
                                                preview = f.name to text.take(2_000)
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                preview = f.name to (e.message ?: "read failed")
                                            }
                                        }
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (f.isFolder) "\ud83d\udcc1" else "\ud83d\udcc4", fontSize = 15.sp)
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(f.name, fontSize = 14.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!f.isFolder) Text("${f.sizeBytes} B", fontSize = 11.5.sp, color = c.textSub)
                            }
                            if (!f.isFolder) {
                                Text(
                                    tr("Download"),
                                    fontSize = 12.5.sp,
                                    color = c.accentText,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            try {
                                                val bytes = center(context).drive.readFileBytes(f.id)
                                                val dir = File(
                                                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                                                    "Lamsa-Drive",
                                                )
                                                dir.mkdirs()
                                                val safeName = f.name.replace('/', '_')
                                                val target = File(dir, safeName)
                                                target.writeBytes(bytes)
                                                Toast.makeText(
                                                    context,
                                                    tr("Saved to Downloads/Lamsa-Drive") + ": " + safeName,
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                Toast.makeText(context, e.message ?: "download failed", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        tr("New folder"),
                        fontSize = 13.sp,
                        color = c.accentText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { writeMode = WriteMode.FOLDER },
                    )
                    Text(
                        tr("Upload text file"),
                        fontSize = 13.sp,
                        color = c.accentText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { writeMode = WriteMode.FILE },
                    )
                }
                preview?.let { (name, text) ->
                    Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(
                        text,
                        fontSize = 12.sp,
                        color = c.textSub,
                        modifier = Modifier.heightIn(max = 140.dp),
                    )
                }
                writeMode?.let { mode ->
                    TextWriteDialog(
                        title = tr(if (mode == WriteMode.FOLDER) "New folder name" else "Upload a text file"),
                        hasContent = mode == WriteMode.FILE,
                    ) { name, content ->
                        writeMode = null
                        scope.launch {
                            try {
                                val done = if (mode == WriteMode.FOLDER) {
                                    center(context).drive.createFolder(name, folderId)
                                    tr("Folder created in Drive")
                                } else {
                                    val up = center(context).drive.uploadFile(
                                        folderId ?: center(context).drive.ensureBackupsFolder().id,
                                        name.ifBlank { "note.txt" },
                                        content.toByteArray(Charsets.UTF_8),
                                        "text/plain",
                                    )
                                    tr("Uploaded") + " (${up.name})"
                                }
                                Toast.makeText(context, done, Toast.LENGTH_LONG).show()
                                load(folderId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text) } },
    )
}

private enum class WriteMode { FOLDER, FILE }

/** A tiny name(+content) prompt reused for folder creation and text uploads. */
@Composable
private fun TextWriteDialog(title: String, hasContent: Boolean, onDone: (String, String) -> Unit) {
    val c = pu
    var name by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    Column {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
        BasicTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = c.text),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        )
        if (hasContent) {
            BasicTextField(
                value = content,
                onValueChange = { content = it },
                textStyle = TextStyle(fontSize = 13.sp, color = c.text),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp)
                    .padding(vertical = 4.dp),
            )
        }
        Text(
            tr("Done"),
            fontSize = 13.sp,
            color = if (name.isBlank()) c.textSub else c.accentText,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clickable(enabled = name.isNotBlank()) { onDone(name.trim(), content) }
                .padding(vertical = 4.dp),
        )
    }
}

/** The encrypted-backup dialog: shows exactly what is included, asks for the passphrase, reports the truth. */
@Composable
private fun DriveBackupDialog(onDismiss: () -> Unit) {
    val c = pu
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val contents = remember { DriveSyncCenter.snapshotContents() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = c.surface,
        title = { Text(tr("Encrypted backup"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(contents, fontSize = 12.5.sp, color = c.textSub)
                Text(
                    tr("Passphrase (min 8 chars). The upload is encrypted AES-256-GCM; Google stores only the ciphertext."),
                    fontSize = 12.sp,
                    color = c.textSub,
                )
                BasicTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = TextStyle(fontSize = 14.sp, color = c.text),
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let { Text(it, fontSize = 12.5.sp, color = if (busy) c.textSub else c.accentText) }
                Text(
                    if (busy) tr("Uploading\u2026") else tr("Backup now"),
                    fontSize = 14.sp,
                    color = if (passphrase.length < 8 || busy) c.textSub else c.accentText,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(enabled = passphrase.length >= 8 && !busy) {
                        busy = true
                        message = null
                        scope.launch {
                            val result = try {
                                val sync = center(context)
                                val bundle = sync.buildSnapshot()
                                val vault = runCatching { sync.currentApiKeyVault() }.getOrNull()
                                sync.auto.syncToGoogleDrive(bundle, passphrase, vault)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                com.lamsa.agent.sync.AutoSyncResult(
                                    ok = false,
                                    target = com.lamsa.agent.sync.AutoSyncTarget.GOOGLE_DRIVE,
                                    message = e.message ?: e.javaClass.simpleName,
                                )
                            }
                            message = result.message
                            busy = false
                        }
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text) } },
    )
}

/** The restore dialog: fetches the latest encrypted backup, decrypts with the passphrase, applies it. */
@Composable
private fun DriveRestoreDialog(onDismiss: () -> Unit) {
    val c = pu
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = c.surface,
        title = { Text(tr("Restore from Drive"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Enter the backup passphrase. Restored skills are reinstalled into the vault; provider keys are reapplied."),
                    fontSize = 12.5.sp,
                    color = c.textSub,
                )
                BasicTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = TextStyle(fontSize = 14.sp, color = c.text),
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let { Text(it, fontSize = 12.5.sp, color = c.accentText) }
                Text(
                    if (busy) tr("Restoring\u2026") else tr("Restore latest"),
                    fontSize = 14.sp,
                    color = if (passphrase.length < 8 || busy) c.textSub else c.accentText,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(enabled = passphrase.length >= 8 && !busy) {
                        busy = true
                        message = null
                        scope.launch {
                            val outcome = try {
                                center(context).restoreLatest(passphrase)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                com.lamsa.agent.sync.RestoreOutcome(false, e.message ?: e.javaClass.simpleName, 0)
                            }
                            message = outcome.message
                            busy = false
                        }
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text) } },
    )
}
