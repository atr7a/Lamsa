package com.lamsa.agent.ui.chat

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
import com.lamsa.agent.core.groupRunEvents
import com.lamsa.agent.core.normalizeRunEvents
import com.lamsa.agent.core.runEventFailureCount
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
    val normalized = remember(events, isRunning) {
        if (isRunning) normalizeRunEvents(events) else closeRunEvents(events)
    }
    val visible = remember(normalized, isRunning) {
        if (isRunning) normalized.takeLast(1) else normalized.filter {
            it.status == RunEventStatus.RUNNING || !it.output.isNullOrBlank() || it.status == RunEventStatus.FAILED
        }
    }
    val failureCount = remember(normalized) { runEventFailureCount(normalized) }
    if (!isRunning && failureCount == 0 && (normalized.isEmpty() || visible.isEmpty())) return
    val colors = MaterialTheme.colorScheme
    val groups = remember(visible) { groupRunEvents(visible) }
    val links = remember(normalized) { normalized.flatMap { it.links }.distinct() }
    val domains = remember(normalized) { normalized.flatMap { it.domains }.distinct() }
    val toolCount = normalized.count {
        it.kind == RunEventKind.COMMAND || it.kind == RunEventKind.FILE ||
            it.kind == RunEventKind.MCP || it.kind == RunEventKind.MEDIA || it.kind == RunEventKind.DOWNLOAD
    }
    val pageCount = normalized.count { it.kind == RunEventKind.BROWSE }
    val otherCount = (normalized.size - toolCount - pageCount).coerceAtLeast(0)
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var sourcesMode by rememberSaveable { mutableStateOf(false) }
    val statusText = when {
        isRunning -> if (arabic) "جارٍ تنفيذ الأدوات" else "Running tools"
        stopReason == LoopStopReason.CANCELLED -> if (arabic) "تم إيقاف المهمة" else "Task stopped"
        stopReason == LoopStopReason.COMPLETED -> if (arabic) "اكتملت المهمة" else "Task completed"
        stopReason == LoopStopReason.USER_DENIED -> if (arabic) "بانتظار الموافقة" else "Approval required"
        stopReason != null -> if (arabic) "تعذر إكمال المهمة" else "Execution failed"
        else -> if (arabic) "${normalized.size} تحديثات" else "${normalized.size} updates"
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { sheetOpen = true }.padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (failureCount > 0) colors.error else pu.agentDot))
            Text(
                text = statusText,
                color = colors.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (failureCount > 0) {
                RunEventFailureBadge(failureCount, arabic)
            }
            if (links.isNotEmpty()) {
                TextButton(onClick = {
                    sourcesMode = true
                    sheetOpen = true
                }) {
                    Text(
                        text = if (arabic) "${domains.size} مصادر" else "${domains.size} sources",
                        color = colors.primary,
                        fontSize = 10.sp,
                    )
                }
            }
            Icon(
                imageVector = PuIcons.ChevronDown,
                contentDescription = if (arabic) "فتح الخط الزمني" else "Open timeline",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }

        if (groups.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEach { group ->
                    val groupFailures = runEventFailureCount(group.events)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (groupFailures > 0) colors.errorContainer else colors.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (groupFailures > 0) colors.error else colors.outline),
                        modifier = Modifier.clickable { sheetOpen = true },
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(runEventIcon(group.kind), contentDescription = null, tint = if (groupFailures > 0) colors.error else colors.primary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(runEventGroupLabel(group, arabic), color = if (groupFailures > 0) colors.onErrorContainer else colors.onSurfaceVariant, fontSize = 10.sp)
                            if (groupFailures > 0) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (arabic) "فشل $groupFailures" else "$groupFailures failed",
                                    color = colors.error,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (normalized.size > 1) {
            Text(
                text = runEventSummaryText(toolCount, pageCount, otherCount, arabic),
                color = colors.onSurfaceVariant,
                fontSize = 10.sp,
            )
        }
        if (isRunning) {
            TextButton(onClick = onStop, modifier = Modifier.align(Alignment.End)) {
                Text(if (arabic) "إيقاف التنفيذ" else "Stop execution", color = colors.error, fontSize = 11.sp)
            }
        }
    }

    if (sheetOpen) {
        RunEventBottomSheet(
            events = visible,
            links = links,
            domains = domains,
            arabic = arabic,
            sourcesMode = sourcesMode,
            onSourcesMode = { sourcesMode = it },
            onDismiss = {
                sheetOpen = false
                sourcesMode = false
            },
        )
    }
}

@Composable
private fun RunEventFailureBadge(count: Int, arabic: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(999.dp), color = colors.errorContainer) {
        Text(
            text = if (arabic) "فشل $count" else "$count failed",
            color = colors.onErrorContainer,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunEventBottomSheet(
    events: List<RunEvent>,
    links: List<String>,
    domains: List<String>,
    arabic: Boolean,
    sourcesMode: Boolean,
    onSourcesMode: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface.copy(alpha = 0.94f),
        scrimColor = colors.scrim.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (sourcesMode) {
                    TextButton(onClick = { onSourcesMode(false) }) {
                        Text(if (arabic) "الخط الزمني" else "Timeline", color = colors.primary)
                    }
                }
                Text(
                    text = if (sourcesMode) {
                        if (arabic) "المصادر" else "Sources"
                    } else if (arabic) "الأفكار" else "Ideas",
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButtonClose(onClick = onDismiss, arabic = arabic)
            }
            HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))
            if (sourcesMode) {
                RunEventSourcesContent(links, domains, arabic)
            } else {
                RunEventTimelineContent(events, arabic)
            }
        }
    }
}

@Composable
private fun IconButtonClose(onClick: () -> Unit, arabic: Boolean) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(PuIcons.Close, contentDescription = if (arabic) "إغلاق" else "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RunEventTimelineContent(events: List<RunEvent>, arabic: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (events.isEmpty()) {
        Text(if (arabic) "لا توجد مخرجات بعد" else "No output yet", color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
        return
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
        var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
        var rawOpen by rememberSaveable { mutableStateOf(false) }
        events.forEachIndexed { index, event ->
            val last = index == events.lastIndex
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.width(32.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(if (event.status == RunEventStatus.FAILED) colors.errorContainer else colors.surfaceVariant)
                            .border(1.dp, if (event.status == RunEventStatus.FAILED) colors.error else colors.outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            runEventIcon(event.kind),
                            contentDescription = null,
                            tint = if (event.status == RunEventStatus.FAILED) colors.error else colors.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (!last) Box(Modifier.width(1.dp).weight(1f).background(colors.outline.copy(alpha = 0.6f)))
                }
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { expandedId = if (expandedId == event.id) null else event.id }, verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(event.title, color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            if (!event.subtitle.isNullOrBlank()) {
                                Text(event.subtitle, color = colors.onSurfaceVariant, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (event.domains.isNotEmpty()) {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    event.domains.forEach { domain ->
                                        Surface(shape = RoundedCornerShape(999.dp), color = colors.surfaceVariant) {
                                            Text(domain, color = pu.link, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                runEventStatusLabel(event.status, arabic),
                                color = if (event.status == RunEventStatus.FAILED) colors.error else colors.onSurfaceVariant,
                                fontSize = 10.sp,
                            )
                            Icon(
                                imageVector = if (expandedId == event.id) PuIcons.ChevronUp else PuIcons.ChevronRight,
                                contentDescription = if (expandedId == event.id) {
                                    if (arabic) "طي المخرج" else "Collapse output"
                                } else if (arabic) "عرض المخرج" else "Expand output",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    if (runEventMcpUnavailable(event)) {
                        Text(
                            text = "MCP unavailable: ${runEventConnectorName(event)}",
                            color = colors.error,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (expandedId == event.id) {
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
                    if (event.links.isNotEmpty()) {
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            event.links.take(3).forEach { link ->
                                val context = LocalContext.current
                                Text(
                                    text = runCatching { java.net.URI(link).host }.getOrNull() ?: link,
                                    color = pu.link,
                                    fontSize = 10.sp,
                                    modifier = Modifier.clickable { ChatLinks.openUrl(context, link) },
                                )
                            }
                        }
                    }
                }
            }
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

@Composable
private fun RunEventSourcesContent(links: List<String>, domains: List<String>, arabic: Boolean) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
        if (domains.isNotEmpty()) {
            Text(domains.joinToString(" · "), color = colors.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.padding(bottom = 10.dp))
        }
        if (links.isEmpty()) {
            Text(if (arabic) "لا توجد روابط" else "No source links", color = colors.onSurfaceVariant)
        } else {
            links.forEach { link ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp).clickable { ChatLinks.openUrl(context, link) },
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(runCatching { java.net.URI(link).host }.getOrNull() ?: link, color = pu.link, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(link, color = colors.onSurfaceVariant, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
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
