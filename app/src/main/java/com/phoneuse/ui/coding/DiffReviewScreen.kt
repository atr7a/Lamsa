package com.phoneuse.ui.coding

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.app.AppGraph
import com.phoneuse.coding.DiffStatus
import com.phoneuse.coding.PendingDiff
import com.phoneuse.i18n.tr
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.flow.update

@Composable
fun DiffReviewScreen(onBack: () -> Unit) {
    val c = pu
    val diffs by AppGraph.pendingDiffs.collectAsState()
    val workspace = AppGraph.coding.workspace

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Diff Review", "Diff Review"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "Back")) }
        }

        Spacer(Modifier.height(8.dp))

        if (diffs.isEmpty()) {
            Text(
                tr("No pending code diffs. Proposed agent edits appear here for inspection.", "No pending code diffs. Proposed agent edits appear here for inspection."),
                color = c.textSub,
                fontSize = 14.sp,
            )
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(diffs, key = { it.id }) { diff: PendingDiff ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.surface)
                            .padding(12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    "${diff.projectId}/${diff.relativePath}",
                                    style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text),
                                )
                            }
                            Text("+${diff.additions} / -${diff.deletions}", color = c.textSub, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(c.bg)
                                    .padding(8.dp),
                            ) {
                                diff.unifiedDiff.lines().take(40).forEach { line ->
                                    val color = when {
                                        line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF2E7D32)
                                        line.startsWith("-") && !line.startsWith("---") -> Color(0xFFC62828)
                                        else -> c.text
                                    }
                                    Text(line, style = MonoStyle.copy(fontSize = 11.sp, color = color))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (diff.status == DiffStatus.PENDING) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    // Never overwrite a file that changed after this diff was proposed.
                                    val current = runCatching { workspace.readFile(diff.projectId, diff.relativePath) }.getOrDefault("")
                                    val next = if (current == diff.originalContent) {
                                        workspace.writeFile(diff.projectId, diff.relativePath, diff.proposedContent)
                                        DiffStatus.APPLIED
                                    } else {
                                        DiffStatus.CONFLICT
                                    }
                                    AppGraph.pendingDiffs.update { list ->
                                        list.map { if (it.id == diff.id) it.copy(status = next) else it }
                                    }
                                }) { Text(tr("Approve & Apply", "Approve & Apply")) }
                                OutlinedButton(onClick = {
                                    AppGraph.pendingDiffs.update { list ->
                                        list.map { if (it.id == diff.id) it.copy(status = DiffStatus.REJECTED) else it }
                                    }
                                }) { Text(tr("Reject", "Reject")) }
                            }
                        } else {
                            Text(diff.status.name, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}
