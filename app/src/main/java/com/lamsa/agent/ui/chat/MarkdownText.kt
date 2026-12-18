package com.lamsa.agent.ui.chat

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PlexMono
import com.lamsa.agent.ui.theme.PuColors
import com.lamsa.agent.ui.theme.pu

/**
 * Renders the spans; [onOpenUrl] and [onOpenPath] receive every http(s) link and every local file
 * reference the text carries. Defaults do nothing, so pure tests stay pure; the UI passes the real
 * openers (interactive app chooser, share, and copy).
 */
fun List<MdSpan>.toAnnotated(
    c: PuColors,
    onOpenUrl: (String) -> Unit = {},
    onOpenPath: (String) -> Unit = {},
): AnnotatedString = buildAnnotatedString {
    for (s in this@toAnnotated) {
        val style = SpanStyle(
            fontWeight = if (s.bold) FontWeight.Bold else null,
            fontStyle = if (s.italic) FontStyle.Italic else null,
            fontFamily = if (s.code) PlexMono else null,
            fontSize = if (s.code) 0.9.em else androidx.compose.ui.unit.TextUnit.Unspecified,
            background = if (s.code) c.sunken else Color.Unspecified,
        )
        val url = s.url
        val path = s.path
        val linkStyle = TextLinkStyles(style.copy(color = c.accentText, textDecoration = TextDecoration.Underline))
        when {
            path != null -> {
                // The tag only marks the span; the click goes through our listener, which shows the
                // action/app chooser and safely resolves the path via FileProvider.
                withLink(
                    LinkAnnotation.Url(
                        ChatLinks.tagFor(path),
                        linkStyle,
                        LinkInteractionListener { _ -> onOpenPath(path) },
                    ),
                ) { append(s.text) }
            }
            url != null -> {
                withLink(
                    LinkAnnotation.Url(
                        url,
                        linkStyle,
                        LinkInteractionListener { _ -> onOpenUrl(url) },
                    ),
                ) { append(s.text) }
            }
            else -> withStyle(style) { append(s.text) }
        }
    }
}

private sealed interface ChooserTarget {
    val value: String
    data class Url(override val value: String) : ChooserTarget
    data class Path(override val value: String) : ChooserTarget
}

/** An assistant answer: no bubble, 15sp/1.65 body, with the Markdown subset of [Markdown]. */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier, color: Color = pu.text) {
    val c = pu
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingTarget by remember { mutableStateOf<ChooserTarget?>(null) }
    val onOpenUrl: (String) -> Unit = remember { { url -> pendingTarget = ChooserTarget.Url(url) } }
    val onOpenPath: (String) -> Unit = remember { { path -> pendingTarget = ChooserTarget.Path(path) } }
    val blocks = remember(text) { Markdown.parse(text) }

    pendingTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.testTag("link_file_chooser_dialog"),
            title = {
                Text(
                    when (target) {
                        is ChooserTarget.Url -> tr("Open link", "فتح الرابط")
                        is ChooserTarget.Path -> tr("Open file", "فتح الملف")
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.text,
                )
            },
            text = {
                Text(
                    target.value,
                    style = MonoStyle,
                    fontSize = 12.sp,
                    color = c.textSub,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        modifier = Modifier.testTag("chooser_open_with"),
                        onClick = {
                            pendingTarget = null
                            when (target) {
                                is ChooserTarget.Url -> ChatLinks.openUrlWithChooser(context, target.value)
                                is ChooserTarget.Path -> {
                                    val res = ChatLinks.openPathWithChooser(context, target.value)
                                    ChatLinks.messageFor(res)?.let {
                                        Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        },
                    ) {
                        Text(tr("Open with…", "فتح باستخدام…"), color = c.accentText, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        modifier = Modifier.testTag("chooser_share"),
                        onClick = {
                            pendingTarget = null
                            when (target) {
                                is ChooserTarget.Url -> ChatLinks.shareUrl(context, target.value)
                                is ChooserTarget.Path -> {
                                    val res = ChatLinks.sharePath(context, target.value)
                                    ChatLinks.messageFor(res)?.let {
                                        Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        },
                    ) {
                        Text(tr("Share", "مشاركة"), color = c.accentText)
                    }
                    TextButton(
                        modifier = Modifier.testTag("chooser_copy"),
                        onClick = {
                            pendingTarget = null
                            copyToClipboard(context, target.value)
                            Toast.makeText(context, tr("Copied", "تم النسخ"), Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Text(tr("Copy", "نسخ"), color = c.accentText)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier.testTag("chooser_close"),
                    onClick = { pendingTarget = null },
                ) {
                    Text(tr("Cancel", "إلغاء"), color = c.textSub)
                }
            },
        )
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Paragraph -> Text(block.spans.toAnnotated(c, onOpenUrl, onOpenPath), fontSize = 15.sp, lineHeight = 25.sp, color = color)
                is MdBlock.Heading -> Text(
                    block.spans.toAnnotated(c, onOpenUrl, onOpenPath),
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = when (block.level) {
                        1 -> 19.sp
                        2 -> 17.sp
                        else -> 15.5.sp
                    },
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = color,
                )
                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in block.items) {
                        Row(Modifier.padding(start = (item.level * 18).dp)) {
                            Text("•", Modifier.width(18.dp), fontSize = 15.sp, lineHeight = 24.sp, color = c.textSub)
                            Text(item.spans.toAnnotated(c, onOpenUrl, onOpenPath), fontSize = 15.sp, lineHeight = 24.sp, color = color)
                        }
                    }
                }
                is MdBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (item in block.items) {
                        Row {
                            Text(
                                item.number.toString(),
                                Modifier.width(22.dp),
                                fontFamily = PlexMono,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                lineHeight = 23.sp,
                                color = c.accentText,
                            )
                            Spacer10()
                            Text(item.spans.toAnnotated(c, onOpenUrl, onOpenPath), fontSize = 14.5.sp, lineHeight = 23.sp, color = color)
                        }
                    }
                }
                is MdBlock.Table -> TableBlock(block, color, onOpenUrl, onOpenPath)
                is MdBlock.Code -> CodeBlock(block)
                is MdBlock.Quote -> Row(
                    Modifier
                        .fillMaxWidth()
                        .background(c.accentSoft, RoundedCornerShape(12.dp))
                        .padding(vertical = 10.dp),
                ) {
                    Box(Modifier.padding(start = 10.dp).width(3.dp).height(22.dp).background(c.accent, RoundedCornerShape(2.dp)))
                    Text(
                        block.spans.toAnnotated(c, onOpenUrl, onOpenPath),
                        Modifier.padding(start = 10.dp, end = 12.dp),
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = pu.text,
                    )
                }
                MdBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    val c = pu
    val context = androidx.compose.ui.platform.LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().background(c.sunken, shape).border(1.dp, c.line, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                block.language.ifBlank { tr("Code", "شيفرة") }.uppercase(),
                fontFamily = PlexMono,
                fontSize = 11.sp,
                color = c.textSub,
            )
            androidx.compose.material3.TextButton(
                onClick = { copyToClipboard(context, block.text) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                androidx.compose.material3.Icon(
                    com.lamsa.agent.ui.theme.PuIcons.Copy,
                    contentDescription = tr("Copy code", "نسخ الشيفرة"),
                    tint = c.accentText,
                    modifier = Modifier.width(15.dp),
                )
                Text(
                    tr("Copy", "نسخ"),
                    Modifier.padding(start = 5.dp),
                    fontSize = 12.sp,
                    color = c.accentText,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(block.text, fontFamily = PlexMono, fontSize = 13.sp, lineHeight = 20.sp, color = c.text2, softWrap = false)
        }
    }
}

@Composable
private fun Spacer10() = Box(Modifier.width(10.dp))

/**
 * ChatAnswer's `.ing` box: a white rounded panel; header in the secondary colour. Column widths come from
 * [tableColumnWidths], fed with each cell's real one-line width. Measured here rather than ahead of time, so the
 * widths follow when the downloaded font arrives. Scrolls sideways only when the columns cannot all fit.
 */
@Composable
private fun TableBlock(table: MdBlock.Table, color: Color, onOpenUrl: (String) -> Unit, onOpenPath: (String) -> Unit) {
    val c = pu
    val shape = RoundedCornerShape(14.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .background(c.surface, shape)
            .border(1.dp, c.line, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        val panelWidth = constraints.maxWidth
        Layout(
            content = {
                for (cell in table.header) {
                    Text(cell.toAnnotated(c, onOpenUrl, onOpenPath), fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                }
                Box(Modifier.background(c.lineSoft))
                for (row in table.rows) {
                    for (cell in row) Text(cell.toAnnotated(c, onOpenUrl, onOpenPath), fontSize = 14.sp, lineHeight = 21.sp, color = color)
                }
            },
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) { measurables, _ ->
            val n = table.header.size
            if (n == 0) return@Layout layout(0, 0) {}
            val columnGap = 12.dp.roundToPx()
            val rowGap = 6.dp.roundToPx()
            val divider = measurables[n]
            val cells = measurables.subList(0, n) + measurables.subList(n + 1, measurables.size)
            val rows = listOf(table.header) + table.rows
            val columns = List(n) { col ->
                List(rows.size) { row ->
                    TableCell(rows[row][col].joinToString("") { it.text }, cells[row * n + col].maxIntrinsicWidth(Constraints.Infinity))
                }
            }
            val widths = tableColumnWidths(columns, panelWidth - columnGap * (n - 1), 64.dp.roundToPx())
            val placeables = List(rows.size) { row -> List(n) { col -> cells[row * n + col].measure(Constraints.fixedWidth(widths[col])) } }
            val tableWidth = widths.sum() + columnGap * (n - 1)
            val line = divider.measure(Constraints.fixed(tableWidth, 1.dp.roundToPx()))
            val rowHeights = placeables.map { row -> row.maxOf { it.height } }
            layout(tableWidth, rowHeights.sum() + line.height + rowGap * rows.size) {
                var y = 0
                placeables.forEachIndexed { r, row ->
                    var x = 0
                    row.forEachIndexed { col, cell ->
                        cell.place(x, y)
                        x += widths[col] + columnGap
                    }
                    y += rowHeights[r] + rowGap
                    if (r == 0) {
                        line.place(0, y)
                        y += line.height + rowGap
                    }
                }
            }
        }
    }
}
