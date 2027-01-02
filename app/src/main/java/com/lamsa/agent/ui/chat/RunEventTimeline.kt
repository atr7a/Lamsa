package com.lamsa.agent.ui.chat

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.core.LoopStopReason
import com.lamsa.agent.core.RunEvent
import com.lamsa.agent.core.RunEventKind
import com.lamsa.agent.core.RunEventStatus
import com.lamsa.agent.core.closeRunEvents
import com.lamsa.agent.core.normalizeRunEvents
import com.lamsa.agent.files.AttachmentStore
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RunEventTimelineCard(
    events: List<RunEvent>,
    isRunning: Boolean = false,
    stopReason: LoopStopReason? = null,
    arabic: Boolean = false,
    onStop: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val steps = remember(events, isRunning) {
        collapseRunSteps(if (isRunning) normalizeRunEvents(events) else closeRunEvents(events))
    }
    if (!isRunning && steps.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (isRunning) {
            // Live: the agent's own sentences with the work it is doing under them.
            val hidden = (steps.size - LIVE_STEPS).coerceAtLeast(0)
            if (hidden > 0) {
                Text(
                    text = if (arabic) "$hidden خطوات سابقة" else "$hidden earlier steps",
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { sheetOpen = true }.padding(vertical = 4.dp),
                )
            }
            steps.takeLast(LIVE_STEPS).forEach { RunStepRow(it, arabic, expandable = false) }
            TextButton(onClick = onStop, modifier = Modifier.align(Alignment.End)) {
                Text(if (arabic) "إيقاف" else "Stop", color = colors.error, fontSize = 12.sp)
            }
        } else {
            // Done: one quiet line; the whole run opens on tap.
            Row(
                Modifier.clip(RoundedCornerShape(999.dp)).clickable { sheetOpen = true }.padding(vertical = 6.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(PuIcons.Sparkle, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(15.dp))
                Text(runSummaryLine(steps, stopReason, arabic), color = colors.onSurfaceVariant, fontSize = 13.sp)
                Icon(PuIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }

    if (sheetOpen) {
        RunEventBottomSheet(steps = steps, arabic = arabic, onDismiss = { sheetOpen = false })
    }
}

private const val LIVE_STEPS = 1

/**
 * One row per step: a "running" entry is dropped once the same request shows up finished, so the
 * list never reads "running" and "done" as two different things.
 */
internal fun collapseRunSteps(events: List<RunEvent>): List<RunEvent> {
    val finished = events.filter { it.status != RunEventStatus.RUNNING }.map { runStepDetail(it) }.toSet()
    return events.filterNot { it.status == RunEventStatus.RUNNING && runStepDetail(it) in finished }
}

/** The part of a step worth reading: the query, address or path, never raw JSON. */
internal fun runStepDetail(event: RunEvent): String {
    if (event.kind == RunEventKind.REASON) return event.output.orEmpty().trim()
    val raw = (event.subtitle ?: event.request).orEmpty().trim()
    val json = Regex("\"(?:query|url|path|command|cmd|file|regex|name)\"\\s*:\\s*\"([^\"]*)\"").find(raw)
    return (json?.groupValues?.get(1) ?: raw.substringAfter(" · ", raw)).replace('\n', ' ').trim()
}

private fun runStepVerb(event: RunEvent, arabic: Boolean): String = when (event.kind) {
    RunEventKind.SEARCH -> if (arabic) "بحث" else "Searching"
    RunEventKind.BROWSE -> if (arabic) "تصفّح" else "Browsing"
    RunEventKind.COMMAND -> if (arabic) "تشغيل" else "Running"
    RunEventKind.FILE -> if (arabic) "ملف" else "File"
    RunEventKind.MCP -> if (arabic) "موصل" else "Connector"
    RunEventKind.MEMORY -> if (arabic) "الذاكرة" else "Memory"
    RunEventKind.DOWNLOAD -> if (arabic) "تنزيل" else "Download"
    RunEventKind.MEDIA -> if (arabic) "رابط" else "Link"
    RunEventKind.TASK, RunEventKind.REASON -> if (arabic) "خطوة" else "Step"
}

internal fun runSummaryLine(steps: List<RunEvent>, stopReason: LoopStopReason?, arabic: Boolean): String {
    val times = steps.map { it.timestampMs }.filter { it > 0L }
    val seconds = if (times.size > 1) (times.max() - times.min()) / 1000 else 0L
    val base = when {
        seconds > 0 -> if (arabic) "عمل لمدة $seconds ث" else "Worked for ${seconds}s"
        else -> if (arabic) "${steps.size} خطوات" else "${steps.size} steps"
    }
    return if (stopReason == LoopStopReason.CANCELLED) base + if (arabic) " · أُوقف" else " · stopped" else base
}

@Composable
private fun RunStepRow(event: RunEvent, arabic: Boolean, expandable: Boolean) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable(event.id) { mutableStateOf(false) }
    var rawOpen by rememberSaveable(event.id) { mutableStateOf(false) }
    val detail = runStepDetail(event)
    val failed = event.status == RunEventStatus.FAILED
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = expandable && event.kind != RunEventKind.REASON) { open = !open }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (event.kind == RunEventKind.REASON) {
                Box(Modifier.padding(top = 8.dp, start = 5.dp, end = 5.dp).size(5.dp).clip(CircleShape).background(colors.onSurfaceVariant))
                Text(
                    detail,
                    color = colors.onSurface,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    maxLines = if (expandable) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Icon(
                    runEventIcon(event.kind),
                    contentDescription = null,
                    tint = if (failed) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp).size(16.dp),
                )
                Text(runStepVerb(event, arabic), color = colors.onSurfaceVariant, fontSize = 13.sp)
                Text(
                    detail,
                    color = colors.onSurface,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (failed) Text(if (arabic) "تعذّر" else "failed", color = colors.error, fontSize = 11.sp)
                if (event.status == RunEventStatus.RUNNING) {
                    CircularProgressIndicator(Modifier.padding(top = 3.dp).size(12.dp), strokeWidth = 1.5.dp)
                }
            }
        }
        if (event.domains.isNotEmpty()) {
            val context = LocalContext.current
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 26.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                event.domains.take(6).forEach { domain ->
                    Text(
                        domain,
                        color = pu.link,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surfaceVariant.copy(alpha = 0.7f))
                            .clickable {
                                ChatLinks.openUrl(context, event.links.firstOrNull { domain in it } ?: "https://$domain")
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (open) {
            if (runEventMcpUnavailable(event)) {
                Text("MCP unavailable: ${runEventConnectorName(event)}", color = colors.error, fontSize = 11.sp)
            }
            RunEventOutput(event, arabic)
            TextButton(onClick = { rawOpen = !rawOpen }) {
                Text(
                    if (rawOpen) if (arabic) "إخفاء السجل الخام" else "Hide raw log" else if (arabic) "عرض السجل الخام" else "Show raw log",
                    color = colors.onSurfaceVariant,
                    fontSize = 10.sp,
                )
            }
            if (rawOpen) RunEventRequestResponse(event, arabic)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunEventBottomSheet(steps: List<RunEvent>, arabic: Boolean, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface.copy(alpha = 0.97f),
        scrimColor = colors.scrim.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(
                if (arabic) "الأفكار" else "Thoughts",
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
            )
            steps.forEach { RunStepRow(it, arabic, expandable = true) }
        }
    }
}

@Composable
private fun RunEventOutput(event: RunEvent, arabic: Boolean) {
    val colors = MaterialTheme.colorScheme
    val imagePath = runEventLocalImagePath(event)
    if (imagePath != null) RunEventImageThumbnail(imagePath)
    SelectionContainer {
        Text(
            event.output ?: runEventStatusLabel(event.status, arabic),
            color = colors.onSurface,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

@Composable
private fun RunEventRequestResponse(event: RunEvent, arabic: Boolean) {
    val imagePath = runEventLocalImagePath(event)
    if (imagePath != null) {
        RunEventImageThumbnail(imagePath)
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RunEventMonospaceBlock(
            label = "Request",
            value = event.request ?: event.subtitle ?: if (arabic) "لا توجد معطيات مسجلة" else "No request recorded",
        )
        RunEventMonospaceBlock(
            label = "Response",
            value = event.output ?: runEventStatusLabel(event.status, arabic),
        )
    }
}

@Composable
private fun RunEventMonospaceBlock(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(10.dp), color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text(label, color = colors.primary, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            SelectionContainer {
                Text(value, color = colors.onSurface, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun RunEventImageThumbnail(path: String) {
    val context = LocalContext.current
    val file = ChatLinks.resolve(path, ChatLinks.allowedRoots(context)) ?: return
    val px = with(LocalDensity.current) { 96.dp.roundToPx() }
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file.absolutePath, px) {
        value = withContext(Dispatchers.IO) { AttachmentStore.thumbnail(file.absolutePath, px)?.asImageBitmap() }
    }
    val image = bitmap ?: return
    Image(
        bitmap = image,
        contentDescription = file.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)),
    )
}

internal fun runEventLocalImagePath(event: RunEvent): String? {
    val text = listOfNotNull(event.request, event.subtitle, event.output).joinToString("\n")
    val pattern = Regex("(?:FILE:\\s*|path=)(/[^\\s]+\\.(?:png|jpe?g|webp))", RegexOption.IGNORE_CASE)
    return pattern.find(text)?.groupValues?.get(1)
}

internal fun runEventMcpUnavailable(event: RunEvent): Boolean {
    if (event.kind != RunEventKind.MCP || event.status != RunEventStatus.FAILED) return false
    val text = listOfNotNull(event.output, event.subtitle).joinToString("\n")
    return Regex("unavailable|not connected|not available|unknown tool|removed|timed out|connection failed", RegexOption.IGNORE_CASE)
        .containsMatchIn(text)
}

internal fun runEventConnectorName(event: RunEvent): String {
    val text = listOfNotNull(event.id, event.request, event.subtitle, event.title).joinToString(" ")
    val connector = Regex("mcp__([A-Za-z0-9_]+?)__").find(text)?.groupValues?.get(1)
    return connector?.ifBlank { null } ?: event.subtitle?.take(80) ?: "unknown"
}

private fun runEventIcon(kind: RunEventKind): ImageVector = when (kind) {
    RunEventKind.REASON -> PuIcons.Sparkle
    RunEventKind.SEARCH -> PuIcons.Search
    RunEventKind.BROWSE -> PuIcons.Network
    RunEventKind.COMMAND -> PuIcons.Terminal
    RunEventKind.FILE -> PuIcons.File
    RunEventKind.MCP -> PuIcons.Route
    RunEventKind.MEMORY -> PuIcons.BookmarkPin
    RunEventKind.TASK -> PuIcons.Step
    RunEventKind.MEDIA -> PuIcons.Video
    RunEventKind.DOWNLOAD -> PuIcons.File
}

internal fun runEventGroupLabel(group: com.lamsa.agent.core.RunEventGroup, arabic: Boolean): String {
    val count = group.events.size
    return when (group.kind) {
        RunEventKind.SEARCH -> if (arabic) arabicCount(count, "عملية بحث واحدة", "عمليات بحث") else "Searched $count times"
        RunEventKind.BROWSE -> if (arabic) "قرأت ${arabicCount(count, "صفحة واحدة", "صفحات")}" else "Read $count pages"
        RunEventKind.COMMAND -> if (arabic) "تم تشغيل ${arabicCount(count, "أمر واحد", "أوامر")}" else "Ran $count commands"
        RunEventKind.FILE -> if (arabic) "${arabicCount(count, "خطوة ملف واحدة", "خطوات ملف")}" else "$count file steps"
        RunEventKind.MCP -> if (arabic) "موصل MCP · ${arabicCount(count, "أداة واحدة", "أدوات")}" else "MCP connector · $count tools"
        RunEventKind.MEMORY -> if (arabic) "$count تحديثات ذاكرة" else "$count memory updates"
        RunEventKind.TASK -> if (arabic) arabicCount(count, "مهمة واحدة", "مهام") else "$count tasks"
        RunEventKind.REASON -> if (arabic) "$count تحديثات تفكير" else "$count reasoning updates"
        RunEventKind.MEDIA -> if (arabic) "$count روابط عامة" else "$count public links"
        RunEventKind.DOWNLOAD -> if (arabic) "$count تنزيلات" else "$count downloads"
    }
}

private fun arabicCount(count: Int, singular: String, plural: String): String =
    if (count == 1) singular else "$count $plural"

internal fun runEventSummaryText(tools: Int, pages: Int, other: Int, arabic: Boolean): String {
    if (!arabic) return "Used $tools tools, read $pages pages, and $other additional steps"
    val toolText = arabicCount(tools, "أداة واحدة", "أدوات")
    val pageText = arabicCount(pages, "صفحة واحدة", "صفحات")
    val stepText = arabicCount(other, "خطوة إضافية واحدة", "خطوات إضافية")
    return "استُخدمت $toolText، وقرأت $pageText، و$stepText"
}

private fun runEventStatusLabel(status: RunEventStatus, arabic: Boolean): String = when (status) {
    RunEventStatus.RUNNING -> if (arabic) "جارٍ التشغيل" else "Running"
    RunEventStatus.OK -> if (arabic) "تم" else "OK"
    RunEventStatus.FAILED -> if (arabic) "فشل" else "Failed"
}
