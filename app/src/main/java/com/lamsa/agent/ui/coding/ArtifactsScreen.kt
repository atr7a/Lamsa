package com.lamsa.agent.ui.coding

import android.content.Intent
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.content.FileProvider
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.coding.ArtifactRecord
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.pu
import java.io.File
import androidx.compose.ui.res.stringResource
import com.lamsa.agent.R

@Composable
fun ArtifactsScreen(
    selectedProjectId: String?,
    onBack: () -> Unit,
) {
    val c = pu
    val context = LocalContext.current
    val artifactMgr = AppGraph.coding.artifacts
    val workspace = AppGraph.coding.workspace
    val projects = remember { workspace.listProjects() }
    val activeProject = selectedProjectId?.takeIf { id -> projects.any { it.id == id } } ?: projects.firstOrNull()?.id

    var artifacts by remember { mutableStateOf(artifactMgr.listArtifacts()) }
    val apkCap = remember { artifactMgr.checkLocalApkCapability() }
    var status by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Build Artifacts", "مخرجات البناء"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "رجوع")) }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(c.surface)
                .padding(12.dp),
        ) {
            Text(tr("Android APK Build Status", "حالة بناء ملف APK"), color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(apkCap.reason, color = c.textSub, fontSize = 12.sp)
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = activeProject != null,
                onClick = {
                    activeProject?.let { proj ->
                        val rec = artifactMgr.buildProjectZip(proj)
                        artifacts = artifactMgr.listArtifacts()
                        status = tr("Built ${rec.name}", "تم إنشاء ${rec.name}")
                    }
                },
            ) { Text(tr("Build Project ZIP", "بناء حزمة ZIP للمشروع")) }
        }

        status?.let { Text(it, color = c.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }

        Spacer(Modifier.height(10.dp))

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(artifacts, key = { it.id }) { item: ArtifactRecord ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface)
                        .padding(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(item.name, style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text))
                        }
                        Text("${item.sizeBytes} " + stringResource(R.string.unit_bytes), color = c.textSub, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(stringResource(R.string.sha256_prefix, item.sha256.take(24)), style = MonoStyle.copy(fontSize = 11.sp, color = c.textSub))
                    }
                    TextButton(onClick = {
                        val file = File(item.filePath)
                        if (file.isFile) {
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/octet-stream"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, item.name))
                            }
                        }
                    }) {
                        Text(tr("Share / Download", "مشاركة / تنزيل"))
                    }
                }
            }
        }
    }
}
