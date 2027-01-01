package com.lamsa.agent.ui.settings

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.tools.DirectFileDownloadWorker
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SavedFile(val uri: Uri, val name: String, val size: Long, val mime: String?)

/** Downloads in progress (WorkManager) above the files already saved to Downloads/Lamsa. */
@Composable
internal fun DownloadsPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val workManager = remember { WorkManager.getInstance(context.applicationContext) }
    val flow = remember { workManager.getWorkInfosByTagFlow(DirectFileDownloadWorker.TAG) }
    val works by flow.collectAsState(initial = emptyList())
    val active = works.filter { !it.state.isFinished }
    val finishedCount = works.count { it.state == WorkInfo.State.SUCCEEDED }
    val files by produceState<List<SavedFile>?>(initialValue = null, finishedCount) {
        value = withContext(Dispatchers.IO) { savedFiles(context) }
    }

    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(active, key = { it.id.toString() }) { work -> ActiveRow(work) { workManager.cancelWorkById(work.id) } }
        val saved = files
        if (saved != null && saved.isEmpty() && active.isEmpty()) {
            item {
                Text(
                    tr("No downloads yet.", "لا توجد تنزيلات بعد."),
                    Modifier.padding(vertical = 24.dp),
                    fontSize = 13.sp,
                    color = pu.textSub,
                )
            }
        }
        items(saved.orEmpty(), key = { it.uri.toString() }) { file -> SavedRow(file) { open(context, file) } }
    }
}

@Composable
private fun ActiveRow(work: WorkInfo, onCancel: () -> Unit) {
    val context = LocalContext.current
    val name = work.tags.firstOrNull { it.startsWith(DirectFileDownloadWorker.TAG_NAME_PREFIX) }
        ?.removePrefix(DirectFileDownloadWorker.TAG_NAME_PREFIX)
        ?: tr("File", "ملف")
    val received = work.progress.getLong(DirectFileDownloadWorker.KEY_RECEIVED, 0L)
    val total = work.progress.getLong(DirectFileDownloadWorker.KEY_TOTAL, -1L)
    val status = when {
        work.state == WorkInfo.State.RUNNING && received > 0 -> Formatter.formatShortFileSize(context, received) +
            if (total > 0) " / " + Formatter.formatShortFileSize(context, total) else ""
        work.state == WorkInfo.State.RUNNING -> tr("Downloading", "جارٍ التنزيل")
        else -> tr("Waiting for the network", "بانتظار الشبكة")
    }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(pu.surface).border(1.dp, pu.line, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = pu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, fontSize = 11.5.sp, color = pu.textSub)
            }
            Text(
                tr("Cancel", "إلغاء"),
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onCancel).padding(8.dp),
                fontSize = 12.sp,
                color = pu.accentText,
            )
        }
        if (total > 0) {
            LinearProgressIndicator(progress = { (received.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SavedRow(file: SavedFile, onOpen: () -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(pu.surface).border(1.dp, pu.line, shape)
            .clickable(role = Role.Button, onClick = onOpen).padding(14.dp),
    ) {
        Text(file.name, fontSize = 13.5.sp, color = pu.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(Formatter.formatShortFileSize(context, file.size), fontSize = 11.5.sp, color = pu.textSub)
    }
}

private fun savedFiles(context: Context): List<SavedFile> = runCatching {
    val projection = arrayOf(
        MediaStore.Downloads._ID,
        MediaStore.Downloads.DISPLAY_NAME,
        MediaStore.Downloads.SIZE,
        MediaStore.Downloads.MIME_TYPE,
    )
    context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        projection,
        "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
        arrayOf("%Download/Lamsa%"),
        "${MediaStore.Downloads.DATE_ADDED} DESC",
    )?.use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    SavedFile(
                        uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(0)),
                        name = cursor.getString(1).orEmpty(),
                        size = cursor.getLong(2),
                        mime = cursor.getString(3),
                    ),
                )
            }
        }
    }.orEmpty()
}.getOrDefault(emptyList())

private fun open(context: Context, file: SavedFile) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, file.mime ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, tr("No app can open this file.", "لا يوجد تطبيق يفتح هذا الملف."), Toast.LENGTH_SHORT).show()
    }
}
