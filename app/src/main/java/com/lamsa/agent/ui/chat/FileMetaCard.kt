package com.lamsa.agent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.pu

/**
 * Stage-3 remainder: agent-generated files become interactive references with a real metadata card —
 * name, type, size, an honest preview (text files only), plus open / share / copy-path. Everything
 * shown is read from the file itself; a path that cannot be resolved simply gets no card.
 */

/** Small chips under an assistant answer, one per file path the answer mentions. */
@Composable
fun FileChipRow(paths: List<String>, onInfo: (String) -> Unit) {
    if (paths.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (path in paths.take(4)) {
            Row(
                Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(pu.surface)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = { onInfo(path) })
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("📄", fontSize = 14.sp)
                Text(
                    path.substringAfterLast('/'),
                    Modifier.padding(start = 7.dp),
                    fontSize = 13.sp,
                    color = pu.accentText,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun HtmlFileViewer(html: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.blockNetworkImage = true
            webViewClient = WebViewClient()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(
        modifier = modifier,
        factory = { webView },
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        },
    )
}

/** The metadata card itself: everything from [ChatLinks.fileMeta], actions share the same resolution rules. */
@Composable
fun FileMetaSheet(meta: ChatLinks.FileMeta, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    val accent = pu.accentText
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pu.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text(meta.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = pu.text)
                Text(
                    meta.mimeType.substringAfter('/') + " · " + ChatLinks.humanSize(meta.sizeBytes),
                    fontSize = 12.5.sp,
                    color = pu.textSub,
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (meta.htmlContent != null) {
                    HtmlFileViewer(
                        html = meta.htmlContent,
                        modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(10.dp)),
                    )
                } else if (meta.preview != null) {
                    Text(
                        remember(meta.preview) { meta.preview },
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(pu.bubble)
                            .padding(10.dp),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = pu.text,
                    )
                }
                Text(meta.path, fontSize = 11.5.sp, color = pu.textSub, maxLines = 3)
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    modifier = androidx.compose.ui.Modifier.testTag("file_meta_open_button"),
                    onClick = {
                        val result = ChatLinks.openPathWithChooser(context, meta.path)
                        ChatLinks.messageFor(result)?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                        if (result == ChatLinks.OpenResult.OPENED) onDismiss()
                    },
                ) { Text(tr("Open with…", "فتح باستخدام…"), color = accent) }
                TextButton(
                    modifier = androidx.compose.ui.Modifier.testTag("file_meta_share_button"),
                    onClick = {
                        val result = ChatLinks.sharePath(context, meta.path)
                        ChatLinks.messageFor(result)?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                    },
                ) { Text(tr("Share", "مشاركة"), color = accent) }
                TextButton(
                    modifier = androidx.compose.ui.Modifier.testTag("file_meta_copy_button"),
                    onClick = {
                        clipboard.setText(AnnotatedString(meta.path))
                        android.widget.Toast.makeText(context, tr("Path copied", "تم نسخ المسار"), android.widget.Toast.LENGTH_SHORT).show()
                    },
                ) { Text(tr("Copy path", "نسخ المسار"), color = accent) }
                TextButton(onClick = onDismiss) { Text(tr("Close", "إغلاق"), color = pu.textSub) }
            }
        },
    )
}
