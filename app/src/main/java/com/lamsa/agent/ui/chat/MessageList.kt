package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.ReadAloud
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import com.lamsa.agent.cards.CardAction
import com.lamsa.agent.cards.ResultsCard
import com.lamsa.agent.cards.SourceLink
import com.lamsa.agent.chat.ChatMessage
import com.lamsa.agent.chat.ForgottenMemory
import com.lamsa.agent.chat.MemoryRef
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.chat.StepState
import com.lamsa.agent.notify.NotifyText
import com.lamsa.agent.ui.cards.ResultCard
import com.lamsa.agent.ui.fold.PaneCard
import com.lamsa.agent.ui.cards.rememberCardActionRunner
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuButton
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu

/**
 * The conversation, newest at the bottom. Uses a reversed layout so the newest content stays anchored
 * above the composer while the keyboard opens or an answer streams in.
 */
@Composable
fun MessageList(
    messages: List<ChatMessage>,
    live: Boolean,
    streaming: String,
    liveSteps: List<StepLog>,
    state: LazyListState,
    modifier: Modifier = Modifier,
    onCardPrompt: (String) -> Unit = {},
    liveSearches: Int = 0,

    memoryIds: Set<Long>? = null,
    onForgetMemory: (Long) -> Unit = {},
    memoryTexts: Set<String>? = null,
    onRestoreMemory: (ForgottenMemory) -> Unit = {},
    onOpenMemory: () -> Unit = {},
    /** The card the unfolded result pane shows (PaneCard.key); it is not repeated in the conversation. */
    paneCardKey: String? = null,
    sessionState: com.lamsa.agent.app.SovereignSessionState = com.lamsa.agent.app.SovereignSessionState(),
    onStop: () -> Unit = {},
) {
    val onCardAction = rememberCardActionRunner(onCardPrompt)
    // Prompt buttons work only on the newest card of their kind (CardStaleness).
    val superseded = remember(messages) { com.lamsa.agent.cards.CardStaleness.superseded(messages) }
    LazyColumn(
        modifier = modifier,
        state = state,
        reverseLayout = true,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom),
    ) {
        if (live) {
            item(key = "live") { LiveAnswer(streaming, liveSteps, liveSearches, sessionState, onStop) }
        }
        items(messages.asReversed(), key = { it.id }) { m ->
            when (m.role) {
                MessageRole.USER -> UserMessage(m)
                MessageRole.ASSISTANT -> AssistantMessage(m, onCardAction, memoryIds, onForgetMemory, onOpenMemory, memoryTexts, onRestoreMemory, paneCardKey, superseded)
            }
        }
    }
}

fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Lamsa", text))
    // Android 13+ shows its own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, tr("Copied", "تم النسخ"), Toast.LENGTH_SHORT).show()
}

/** Long-press copies [text]; no ripple, so it does not flash the whole answer. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.copyOnLongPress(text: String): Modifier {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    return this
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = {},
            onLongClickLabel = tr("Copy", "نسخ"),
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                copyToClipboard(context, text)
            },
        )
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnswerText(text: String) {
    val c = pu
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val speaking by ReadAloud.speaking.collectAsState()
    Box(Modifier.fillMaxWidth()) {
        SelectionContainer {
            MarkdownText(
                text,
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClickLabel = tr("Copy or read aloud", "نسخ أو قراءة بصوت عالٍ"),
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menu = true
                        },
                    ),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.surface) {
            DropdownMenuItem(text = { Text(tr("Copy", "نسخ"), color = c.text) }, onClick = {
                menu = false
                copyToClipboard(context, NotifyText.plain(text).ifBlank { text })
            })
            DropdownMenuItem(text = { Text(if (speaking) tr("Stop reading", "إيقاف القراءة") else tr("Read aloud", "القراءة بصوت عالٍ"), color = c.text) }, onClick = {
                menu = false
                if (speaking) ReadAloud.stop() else ReadAloud.speak(context, text, AppGraph.voiceLanguage.value?.tag)
            })
        }
    }
}

private val BubbleShape =RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 4.dp, bottomStart = 18.dp)

/** A user message: its photos and files (if any) above the text bubble. */
@Composable
private fun UserMessage(m: ChatMessage) {
    if (m.attachments.isEmpty()) return UserBubble(m.text)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        UserAttachments(m.attachments)
        if (m.text.isNotBlank()) UserBubble(m.text)
    }
}

@Composable
fun UserBubble(text: String) {
    val trimmed = text.trimStart()
    val slashToken = if (trimmed.startsWith("/")) {
        val idx = trimmed.indexOfFirst { it.isWhitespace() }
        if (idx == -1) trimmed else trimmed.substring(0, idx)
    } else null
    val remainder = if (slashToken != null) trimmed.removePrefix(slashToken).trimStart() else text

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth * 0.78f)
                .clip(BubbleShape)
                .background(pu.bubble)
                .copyOnLongPress(text)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (slashToken != null) {
                val matchedColor = com.lamsa.agent.skills.DynamicSlashCommandRegistry.BUILT_IN_COMMANDS
                    .firstOrNull { it.command.equals(slashToken, ignoreCase = true) }
                    ?.badgeColorHex ?: 0xFF6D28D9L
                SlashCommandBadgePill(
                    command = slashToken,
                    badgeColorHex = matchedColor,
                )
            }
            if (remainder.isNotBlank()) {
                // The same linkified renderer as the assistant's answers: bare http(s) URLs and local
                // file references are tappable in the user's own messages too (long-press still copies).
                MarkdownText(ToolCallLeakSanitizer.stripLeakedCalls(remainder), color = pu.text)
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    m: ChatMessage,
    onCardAction: (com.lamsa.agent.cards.CardAction) -> Unit,
    memoryIds: Set<Long>?,
    onForgetMemory: (Long) -> Unit,
    onOpenMemory: () -> Unit,
    memoryTexts: Set<String>?,
    onRestoreMemory: (ForgottenMemory) -> Unit,
    paneCardKey: String?,
    superseded: Set<com.lamsa.agent.cards.CardStaleness.CardAt> = emptySet(),
) {
    val context = LocalContext.current
    // An older card of a kind shown again later: its prompt would be read against the newer card.
    val olderCardAction: (com.lamsa.agent.cards.CardAction) -> Unit = { action ->
        if (action is com.lamsa.agent.cards.CardAction.Prompt) {
            Toast.makeText(
                context,
                tr("A newer card of this kind is below. Use that one, or say which one you mean", "توجد بطاقة أحدث من هذا النوع أدناه. استخدمها أو حدّد البطاقة التي تقصدها."),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            onCardAction(action)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (m.steps.isNotEmpty()) {
            if (m.steps.any { it.output != null || it.toolName.isNotBlank() }) {
                RunEventTimelineCard(
                    events = stepLogsToRunEvents(m.steps),
                    stopReason = if (m.steps.any { it.state == StepState.FAILED || it.state == StepState.WARNING || it.state == StepState.DECLINED }) {
                        com.lamsa.agent.core.LoopStopReason.FAILED
                    } else {
                        com.lamsa.agent.core.LoopStopReason.COMPLETED
                    },
                    arabic = com.lamsa.agent.i18n.Lang.arabic,
                )
            } else {
                StepsPanel(m.steps)
            }
        }
        m.extras.checkpointId?.takeIf { it.isNotBlank() }?.let { cpId ->
            CheckpointUndoBar(
                checkpointId = cpId,
                summary = m.extras.checkpointSummary.orEmpty(),
            )
        }
        if (m.extras.webSearches > 0) SearchLine(m.extras.webSearches)
        // Board ChatMemory: the memories this answer drew on, then what it saved, both above the answer.
        if (m.extras.usedMemories.isNotEmpty()) UsedMemoryChips(m.extras.usedMemories, onOpenMemory)
        for (r in m.extras.remembered) RememberedLine(r, kept = memoryIds?.contains(r.id) ?: true, onUndo = { onForgetMemory(r.id) })
        for (f in m.extras.forgotten) {
            ForgottenLine(f, restored = memoryTexts?.contains(f.text) ?: false, onRestore = { onRestoreMemory(f) })
        }
        val assistantText = ToolCallLeakSanitizer.stripLeakedCalls(
            com.lamsa.agent.policy.UntrustedDataEnvelope.sanitizeAssistantOutput(m.text),
        )
        if (assistantText.isNotBlank()) {
            AnswerText(assistantText)
            AnswerActions(messageId = m.id, markdown = assistantText)
        }
        // Stage-3 remainder: files the agent generated are interactive references — one chip per
        // path the answer mentions; tapping opens the real metadata card (name/type/size/preview/
        // open/share/copy-path). A chip whose file cannot be read answers honestly, no placebo card.
        val generatedPaths = remember(m.id, assistantText) { Markdown.extractPaths(assistantText) }
        var infoMeta by remember(m.id) { mutableStateOf<ChatLinks.FileMeta?>(null) }
        if (generatedPaths.isNotEmpty()) {
            FileChipRow(generatedPaths) { path ->
                val meta = ChatLinks.fileMeta(context, path)
                if (meta != null) {
                    infoMeta = meta
                } else {
                    val inRoots = ChatLinks.resolve(path, ChatLinks.allowedRoots(context)) != null
                    Toast.makeText(
                        context,
                        tr(if (inRoots) "File not found — it isn't on this phone anymore" else "Access denied — Android does not let Lamsa read this location; open it from your file manager"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
        infoMeta?.let { FileMetaSheet(it) { infoMeta = null } }
        // The ChatGPT plan's usage limit: the one thing to do next is in its usage settings.
        if (m.extras.planUsageLimit) {
            PuButton(
                tr("Manage usage", "إدارة الاستخدام"),
                { onCardAction(CardAction.OpenUrl(com.lamsa.agent.auth.PlanConfig.MANAGE_USAGE_URL)) },
                height = 40.dp,
                radius = 12.dp,
                fontSize = 14,
            )
        }
        // Result cards from show_card, in the order the agent produced them.
        // Keyed by message and position, so a card keeps its selection when it moves to or from the result pane.
        m.cards.forEachIndexed { i, card ->
            val key = PaneCard.keyOf(m.id, i)
            val action = if (com.lamsa.agent.cards.CardStaleness.promptsAllowed(superseded, m.id, i)) onCardAction else olderCardAction
            if (key != paneCardKey) ResultCard(card, action, Modifier.padding(top = 4.dp), stateKey = key)
        }
        // A results card lists the sources itself (board Search); otherwise they go under the answer.
        if (m.sources.isNotEmpty() && m.cards.none { it is ResultsCard }) SourcesLine(m.sources, onCardAction)
        m.extras.notice?.takeIf { it.isNotBlank() }?.let { NoticeLine(it) }
    }
}

internal fun answerPlainText(markdown: String): String =
    NotifyText.plain(markdown).ifBlank { markdown }

@Composable
private fun AnswerActions(messageId: Long, markdown: String) {
    val context = LocalContext.current
    var copied by rememberSaveable(messageId) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600)
            copied = false
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnswerAction(
            label = if (copied) tr("Copied", "تم النسخ") else tr("Copy answer", "نسخ الإجابة"),
            icon = if (copied) PuIcons.Check else PuIcons.Copy,
            emphasized = true,
            testTag = "copy_answer_button",
        ) {
            copyToClipboard(context, answerPlainText(markdown))
            copied = true
        }
        AnswerAction(
            label = tr("Share", "مشاركة"),
            icon = PuIcons.Share,
            testTag = "share_answer_button",
        ) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, answerPlainText(markdown))
            }
            context.startActivity(
                Intent.createChooser(send, tr("Share answer", "مشاركة الإجابة"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

@Composable
private fun AnswerAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    emphasized: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
) {
    val c = pu
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(36.dp)
            .clip(shape)
            .background(if (emphasized) c.accentSoft else c.surface)
            .border(1.dp, if (emphasized) c.accentBorder else c.line, shape)
            .testTag(testTag)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (emphasized) c.accentText else c.textSub, modifier = Modifier.size(16.dp))
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsedMemoryChips(used: List<MemoryRef>, onOpen: () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr("Memories used", "ذكريات مستخدمة"), fontSize = 12.5.sp, color = pu.textSub)
        for (m in used.take(MAX_MEMORY_CHIPS)) {
            Box(
                Modifier
                    .height(26.dp)
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(pu.memorySoft)
                    .clickable(role = Role.Button, onClickLabel = tr("Open memory", "فتح الذاكرة"), onClick = onOpen)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(m.text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = pu.memory, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (used.size > MAX_MEMORY_CHIPS) Text("+${used.size - MAX_MEMORY_CHIPS}", style = MonoStyle, fontSize = 12.5.sp, color = pu.textSub)
    }
}

private const val MAX_MEMORY_CHIPS = 3


@Composable
private fun RememberedLine(memory: MemoryRef, kept: Boolean, onUndo: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(pu.memorySoft)
            .semantics(mergeDescendants = true) {}
            .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            buildAnnotatedString {
                append(if (kept) tr("Remembered · ", "تم التذكّر · ") else tr("Memory undone · ", "تم التراجع عن التذكّر · "))
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, textDecoration = if (kept) null else TextDecoration.LineThrough)) {
                    append(memory.text)
                }
            },
            Modifier.weight(1f).padding(vertical = 6.dp),
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = pu.memoryText,
        )
        if (kept) {
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = tr("Undo this memory", "التراجع عن حفظ هذه الذاكرة"), onClick = onUndo)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(tr("Undo", "تراجع"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = pu.memory)
            }
        }
    }
}


@Composable
private fun ForgottenLine(memory: ForgottenMemory, restored: Boolean, onRestore: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(pu.memorySoft)
            .semantics(mergeDescendants = true) {}
            .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            buildAnnotatedString {
                append(if (restored) tr("Restored · ", "تمت الاستعادة · ") else tr("Forgot · ", "تم النسيان · "))
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, textDecoration = if (restored) null else TextDecoration.LineThrough)) {
                    append(memory.text)
                }
            },
            Modifier.weight(1f).padding(vertical = 6.dp),
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = pu.memoryText,
        )
        if (!restored) {
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = tr("Restore this memory", "استعادة هذه الذاكرة"), onClick = onRestore)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(tr("Restore", "استعادة"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = pu.memory)
            }
        }
    }
}


@Composable
private fun SearchLine(count: Int) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PuIcons.Search, null, tint = pu.textSub, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr("Checked $count site${if (count == 1) "" else "s"}", "تم التحقق من ${count} موقع"), fontSize = 12.5.sp, color = pu.textSub)
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesLine(sources: List<SourceLink>, onCardAction: (CardAction) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(tr("Sources", "المصادر"), fontSize = 12.5.sp, color = pu.textSub, modifier = Modifier.padding(vertical = 4.dp))
        for (s in sources) {
            Text(
                "· ${s.title}",
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClickLabel = tr("Open source", "فتح المصدر")) { onCardAction(CardAction.OpenUrl(s.url)) }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                fontSize = 12.5.sp,
                color = pu.textSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A one-line note stored with a reply by an earlier version (fast mode was turned off near the usage limit). */
@Composable
private fun NoticeLine(text: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(pu.sunken)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PuIcons.Bolt, null, tint = pu.textSub, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.5.sp, color = pu.text2)
    }
}

/** 1-tap checkpoint rollback bar shown whenever the agent modified or created files in this reply. */
@Composable
private fun CheckpointUndoBar(
    checkpointId: String,
    summary: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restored by rememberSaveable(checkpointId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (restored) pu.sunken else pu.accentSoft)
            .border(1.dp, if (restored) pu.line else pu.accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            PuIcons.Check,
            contentDescription = null,
            tint = if (restored) pu.success else pu.accentText,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = if (restored) {
                tr("Previous version restored", "تمت استعادة النسخة السابقة")
            } else if (summary.isNotBlank()) {
                tr("Checkpoint · $summary", "نقطة حفظ · $summary")
            } else {
                tr("Checkpoint saved", "تم حفظ نقطة استعادة")
            },
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = pu.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!restored) {
            Box(
                Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(pu.surface)
                    .border(1.dp, pu.line, RoundedCornerShape(9.dp))
                    .testTag("restore_checkpoint_button")
                    .clickable(enabled = !busy, role = Role.Button) {
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                com.lamsa.agent.coding.WorkspaceCheckpointManager(context.filesDir).restore(checkpointId)
                            }
                            busy = false
                            if (res != null && res.totalAffected > 0) {
                                restored = true
                                Toast.makeText(
                                    context,
                                    tr("Restored ${res.totalAffected} file(s)", "تمت استعادة ${res.totalAffected} ملفات"),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    tr("Nothing to restore for this checkpoint", "لا توجد تغييرات لاستعادتها"),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tr("Undo edits", "تراجع عن التعديلات"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pu.accentText,
                )
            }
        }
    }
}


@Composable
private fun StepsPanel(steps: List<StepLog>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    val headerColor = when {
        steps.any { it.state == StepState.FAILED } -> pu.danger
        steps.any { it.state == StepState.RUNNING } -> pu.accent
        steps.any { it.state == StepState.CANCELLED || it.state == StepState.DECLINED } -> pu.textSub
        else -> pu.success
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(pu.surface)
            .border(1.dp, pu.line, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .testTag("steps_panel_header")
                .clickable(onClickLabel = if (open) tr("Collapse steps", "طيّ الخطوات") else tr("Expand steps", "عرض الخطوات")) { open = !open }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val headerIcon = when {
                steps.any { it.state == StepState.FAILED } -> PuIcons.Close
                steps.any { it.state == StepState.WARNING || it.state == StepState.DECLINED } -> PuIcons.Alert
                steps.any { it.state == StepState.RUNNING || it.state == StepState.PENDING } -> PuIcons.Step
                steps.any { it.state == StepState.CANCELLED } -> PuIcons.Close
                else -> PuIcons.Check
            }
            Icon(headerIcon, null, tint = headerColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (open) tr("${steps.size} step${if (steps.size == 1) "" else "s"}", "${steps.size} خطوات") else tr("${steps.size} step${if (steps.size == 1) "" else "s"} · ${steps.last().text}", "${steps.size} خطوات · ${steps.last().text}"),
                modifier = Modifier.weight(1f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = pu.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(if (open) PuIcons.ChevronUp else PuIcons.ChevronDown, null, tint = pu.textSub, modifier = Modifier.size(16.dp))
        }
        AnimatedVisibility(open, enter = expandVertically(), exit = shrinkVertically()) {
            StepLines(
                steps = steps,
                onCopySteps = {
                    copyToClipboard(context, steps.joinToString("\n") { "• ${it.text} · ${stepStateLabel(it.state)}" })
                },
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun StepLines(
    steps: List<StepLog>,
    onCopySteps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(pu.lineSoft))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(pu.sunken)
                    .border(1.dp, pu.line, RoundedCornerShape(8.dp))
                    .testTag("copy_steps_button")
                    .clickable(role = Role.Button, onClick = onCopySteps)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(tr("Copy steps", "نسخ الخطوات"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
            }
        }
        SelectionContainer {
            Column(Modifier.fillMaxWidth()) {
                for (s in steps) {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        val stateColor = when (s.state) {
                            StepState.RUNNING -> pu.accent
                            StepState.SUCCESS -> pu.success
                            StepState.WARNING -> pu.money
                            StepState.FAILED -> pu.danger
                            StepState.CANCELLED -> pu.textSub
                            StepState.DECLINED -> pu.textSub
                            StepState.PENDING -> pu.textSub
                        }
                        Icon(PuIcons.Step, null, tint = stateColor, modifier = Modifier.padding(top = 3.dp).size(14.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(s.text, fontSize = 13.5.sp, lineHeight = 19.sp, color = pu.text2)
                            Text(stepStateLabel(s.state), fontSize = 11.sp, color = stateColor)
                        }
                    }
                }
            }
        }
    }
}

private fun stepStateLabel(state: StepState): String = when (state) {
    StepState.PENDING -> tr("Pending", "بالانتظار")
    StepState.RUNNING -> tr("Running", "قيد التنفيذ")
    StepState.SUCCESS -> tr("Succeeded", "نجح")
    StepState.WARNING -> tr("Warning", "تنبيه")
    StepState.FAILED -> tr("Failed", "فشل")
    StepState.CANCELLED -> tr("Cancelled", "أُلغي")
    StepState.DECLINED -> tr("Declined", "رُفض")
}

/** The in-progress answer: live thinking trace + MCP badges + steps + streamed text. */
@Composable
private fun LiveAnswer(
    streaming: String,
    steps: List<StepLog>,
    searches: Int,
    sessionState: com.lamsa.agent.app.SovereignSessionState = com.lamsa.agent.app.SovereignSessionState(),
    onStop: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (sessionState.isActive || sessionState.traceBeats.isNotEmpty() || steps.isNotEmpty()) {
            val events = if (sessionState.traceBeats.isNotEmpty()) {
                sessionStateToRunEvents(sessionState)
            } else {
                stepLogsToRunEvents(steps)
            }
            RunEventTimelineCard(
                events = events,
                isRunning = sessionState.isActive,
                stopReason = sessionStopReason(sessionState),
                arabic = com.lamsa.agent.i18n.Lang.arabic,
                onStop = onStop,
            )
        }
        if (streaming.isNotBlank()) MarkdownText(ToolCallLeakSanitizer.stripLeakedCalls(Markdown.withoutOpenLink(streaming)), Modifier.fillMaxWidth(), color = pu.text2)
        if (streaming.isBlank() && sessionState.isActive) WorkingDots(tr("Working", "جارٍ العمل…"))
    }
}

/** The blue agent dot with its soft halo. */
@Composable
fun AgentDot(color: Color = pu.agentDot) {
    val t = rememberInfiniteTransition(label = "agentDot")
    val halo by t.animateFloat(0.10f, 0.28f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "halo")
    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(color.copy(alpha = halo)))
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    }
}

@Composable
fun WorkingDots(label: String = tr("Working", "جارٍ العمل…")) {
    val t = rememberInfiniteTransition(label = "thinking")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.5.sp, color = pu.textSub)
        Spacer(Modifier.width(6.dp))
        repeat(3) { i ->
            val a by t.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse, StartOffset(i * 160)),
                label = "dot$i",
            )
            Box(Modifier.padding(horizontal = 2.dp).size(5.dp).alpha(a).clip(CircleShape).background(pu.textSub))
        }
    }
}
