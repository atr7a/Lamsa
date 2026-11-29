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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import java.io.FileInputStream
import java.security.MessageDigest

@Composable
fun DiffReviewScreen(onBack: () -> Unit) {
    val c = pu
    val diffs by AppGraph.pendingDiffs.collectAsState()
    val workspace = AppGraph.coding.workspace
    var conflictMessage by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Diff Review", "مراجعة التعديلات"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "رجوع")) }
        }

        Spacer(Modifier.height(8.dp))

        if (diffs.isEmpty()) {
            Text(
                tr("No pending code diffs. Proposed agent edits appear here for inspection.", "لا توجد تعديلات برمجية معلقة حالياً."),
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
                                    runCatching {
                                        val target = workspace.resolveInProject(diff.projectId, diff.relativePath)
                                        val currentHash = sha256File(target)
                                        if (currentHash != diff.baseSha256) {
                                            conflictMessage = tr(
                                                "The file changed after this proposal was created. Nothing was written. Rebuild the diff against the current file or cancel this proposal.",
                                                "تغير الملف بعد إنشاء هذا الاقتراح. لم تتم الكتابة. أعد إنشاء الفرق اعتمادًا على الملف الحالي أو ألغِ الاقتراح.",
                                            )
                                        } else {
                                            workspace.writeFile(diff.projectId, diff.relativePath, diff.proposedContent)
                                            AppGraph.pendingDiffs.update { list ->
                                                list.map { if (it.id == diff.id) it.copy(status = DiffStatus.APPLIED) else it }
                                            }
                                        }
                                    }.onFailure { error ->
                                        conflictMessage = tr(
                                            "Could not verify the original file. The proposal was not applied: ${error.message ?: "unknown error"}",
                                            "تعذر التحقق من الملف الأصلي. لم يُطبّق الاقتراح: ${error.message ?: "خطأ غير معروف"}",
                                        )
                                    }
                                }) { Text(tr("Approve & Apply", "موافقة وتطبيق")) }
                                OutlinedButton(onClick = {
                                    AppGraph.pendingDiffs.update { list ->
                                        list.map { if (it.id == diff.id) it.copy(status = DiffStatus.REJECTED) else it }
                                    }
                                }) { Text(tr("Reject", "رفض")) }
                            }
                        } else {
                            Text(diff.status.name, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }

    conflictMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { conflictMessage = null },
            title = { Text(tr("Conflict detected", "تم اكتشاف تعارض"), color = c.text) },
            text = { Text(message, color = c.text2) },
            confirmButton = {
                TextButton(onClick = { conflictMessage = null }) {
                    Text(tr("Close", "إغلاق"), color = c.accent)
                }
            },
        )
    }
}

private fun sha256File(file: java.io.File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    // A new-file proposal is based on empty content. Treat a not-yet-created target as that exact baseline.
    if (!file.exists()) return digest.digest(ByteArray(0)).joinToString("") { "%02x".format(it) }
    require(file.isFile) { "Diff target is not a regular file" }
    FileInputStream(file).use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
