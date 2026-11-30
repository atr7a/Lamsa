package com.phoneuse.ui.coding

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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.app.AppGraph
import com.phoneuse.coding.SandboxMode
import com.phoneuse.coding.SandboxTerminal
import com.phoneuse.i18n.tr
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TerminalScreen(
    selectedProjectId: String?,
    onBack: () -> Unit,
) {
    val c = pu
    val scope = rememberCoroutineScope()
    val workspace = AppGraph.coding.workspace
    val terminal = AppGraph.coding.terminal
    val sandboxMode by AppGraph.sandboxMode.collectAsState()

    val projects = remember { workspace.listProjects() }
    val activeProject = selectedProjectId?.takeIf { id -> projects.any { it.id == id } } ?: projects.firstOrNull()?.id

    var command by remember { mutableStateOf("") }
    var outputLog by remember { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun runNow(cmd: String) {
        val projId = activeProject ?: return
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val dir = workspace.resolveInProject(projId)
                terminal.execute(dir, cmd)
            }
            outputLog = "$ $cmd\n[exit=${res.exitCode}, ${res.durationMs}ms]\n${res.output}\n\n" + outputLog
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
            Text(tr("Controlled Terminal", "Controlled Terminal"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "Back")) }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("Sandbox: ", "Sandbox: ") + if (sandboxMode == SandboxMode.STRICT_ALLOWLIST) tr("Allowlist", "Allowlist") else tr("Ask Always", "Ask Always"),
                color = c.textSub,
                fontSize = 13.sp,
            )
            TextButton(onClick = {
                AppGraph.sandboxMode.value =
                    if (sandboxMode == SandboxMode.STRICT_ALLOWLIST) SandboxMode.ASK_ALWAYS else SandboxMode.STRICT_ALLOWLIST
            }) {
                Text(tr("Switch Mode", "Switch Mode"))
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ls -la", "pwd", "git status", "git log --oneline -n 5").forEach { preset ->
                Text(
                    preset,
                    style = MonoStyle.copy(fontSize = 12.sp, color = c.text),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.surface)
                        .clickable { command = preset }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.weight(1f),
                    label = { Text(tr("Command", "Command")) },
                    textStyle = MonoStyle.copy(fontSize = 13.sp),
                    singleLine = true,
                )
            }
            Button(
                enabled = activeProject != null && command.isNotBlank(),
                onClick = {
                    val cmd = command.trim()
                    when (val check = terminal.evaluateCommand(cmd, activeProject?.let { workspace.resolveInProject(it) })) {
                        is SandboxTerminal.PolicyCheck.Blocked -> {
                            outputLog = "$ $cmd\n[BLOCKED] ${check.reason}\n\n" + outputLog
                        }
                        is SandboxTerminal.PolicyCheck.NeedsConfirmation -> {
                            pendingConfirm = cmd to check.reason
                        }
                        SandboxTerminal.PolicyCheck.Allowed -> runNow(cmd)
                    }
                },
            ) {
                Text(tr("Run", "Run"))
            }
        }

        Spacer(Modifier.height(10.dp))

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    outputLog.ifBlank { tr("Terminal output appears here (secrets automatically redacted).", "Terminal output appears here (secrets automatically redacted).") },
                    style = MonoStyle.copy(fontSize = 12.sp, color = c.text),
                )
            }
        }
    }

    pendingConfirm?.let { (cmd, reason) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(tr("Confirm Command", "Confirm Command")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(reason, fontSize = 13.sp)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(cmd, style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    runNow(cmd)
                }) { Text(tr("Approve & Run", "Approve & Run")) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text(tr("Cancel", "Cancel")) }
            },
        )
    }
}
