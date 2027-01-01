package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.tr
import android.widget.Toast
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.Manifest
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import com.lamsa.agent.chat.MessageRole
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import com.lamsa.agent.app.ChatCard
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.files.AttachmentStore
import com.lamsa.agent.phone.NotificationStore
import com.lamsa.agent.proactive.ProactiveSystem
import com.lamsa.agent.today.TodayLoader
import com.lamsa.agent.today.TodaySummary
import com.lamsa.agent.today.TodayTile
import com.lamsa.agent.ui.home.runNudgeAction
import com.lamsa.agent.ui.theme.FastTag
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.ui.fold.FoldLayoutPolicy

/** Where the chat pane sits in the fold layouts (FoldLayoutPolicy). */
enum class ChatPaneLayout {
    NORMAL,

    /** Beside the unfolded result pane: the pane's card is not repeated in the conversation. */
    BESIDE_RESULT,

    /** A small window beside the app being operated (board UnfoldedSplit): progress header and the current request only. */
    PROGRESS,
}

/**
 * a question card when the agent asks, and the composer. Lays itself out above the keyboard.
 * The composer draft ([input]) is owned by the caller so it survives moving between layouts (fold/unfold).
 */
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    current: Long?,
    attach: AttachActions,
    model: String,
    fast: Boolean,
    showMenuButton: Boolean,
    onMenu: () -> Unit,
    onModelChip: () -> Unit,
    input: TextFieldValue,
    onInput: (TextFieldValue) -> Unit,
    onAppendSpeech: (String) -> Unit,
    modifier: Modifier = Modifier,
    memoryIds: Set<Long>? = null,
    onForgetMemory: (Long) -> Unit = {},
    memoryTexts: Set<String>? = null,
    onRestoreMemory: (com.lamsa.agent.chat.ForgottenMemory) -> Unit = {},
    onOpenMemory: () -> Unit = {},
    layout: ChatPaneLayout = ChatPaneLayout.NORMAL,
    /** Board Digest, from the home notification tile. */
    onOpenDigest: () -> Unit = {},
    /** Scroll position and attach sheet; held by the caller so they survive flex mode, where no chat is drawn. */
    paneState: ChatPaneState = remember { ChatPaneState() },
    onOpenConnectors: () -> Unit = {},
    onOpenProjectSheet: (() -> Unit)? = null,
    onOpenTerminal: (() -> Unit)? = null,
) {
    val c = pu
    val messages by vm.messages.collectAsState()
    val conversations by vm.conversations.collectAsState()
    val live by vm.live.collectAsState()
    val running by vm.running.collectAsState()
    val runningHere by vm.runningHere.collectAsState()
    val active by vm.activeConversation.collectAsState()
    val streaming by vm.streamingText.collectAsState()
    val liveSteps by vm.liveSteps.collectAsState()
    val liveSearches by vm.liveSearches.collectAsState()
    val sessionState by vm.sessionState.collectAsState()
    // Only the card of the run shown here; another chat's question shows as the banner below.
    val card by vm.cardHere.collectAsState()
    val anyCard by vm.card.collectAsState()
    val pending by vm.pending.collectAsState()

    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val store = remember { AttachmentStore(context) }
    val slashRegistry = remember(context) { com.lamsa.agent.skills.DynamicSlashCommandRegistry { context.filesDir } }
    var activeSlashCommand by remember { mutableStateOf<com.lamsa.agent.skills.SlashCommandEntry?>(null) }
    val slashSuggestions = remember(input.text, activeSlashCommand) {
        if (activeSlashCommand == null) slashRegistry.suggestionsFor(input.text) else emptyList()
    }
    val mcpServers by com.lamsa.agent.app.AppGraph.connectors.store.servers.collectAsState()
    val cachedMcpTools = remember(mcpServers, input.text) {
        com.lamsa.agent.app.AppGraph.connectors.registry.cachedToolsSnapshot()
    }
    val activeAtToken = remember(input.text, input.selection) {
        com.lamsa.agent.mcp.McpMentionHelper.activeAtToken(input.text, input.selection.start)
    }
    val mentionSuggestions = remember(input.text, input.selection, mcpServers, cachedMcpTools) {
        if (activeAtToken == null) {
            emptyList()
        } else {
            com.lamsa.agent.mcp.McpMentionHelper.suggestionsFor(
                rawText = input.text,
                cursor = input.selection.start,
                servers = mcpServers,
                cachedTools = cachedMcpTools,
            )
        }
    }
    var attachOpen by paneState::attachOpen
    var dictateTrigger by remember { mutableIntStateOf(0) }
    var pendingSteerText by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    var focusRequest by remember { mutableStateOf(0) }
    LaunchedEffect(focusRequest) {
        if (focusRequest > 0) runCatching { focus.requestFocus() }
    }
    LaunchedEffect(current) {
        pendingSteerText = null
    }

    val showLive = live || runningHere
    val home = current == null && messages.isEmpty() && !runningHere
    val listState = paneState.listState(current)
    // Newest content is item 0 of the reversed list. The list keeps its position by item key, so a new
    // message would land below the screen: follow new messages and the start/end of a live answer.
    // Only for a change: coming back from flex mode keeps the position the user scrolled to.
    val followKey = Triple(current, messages.lastOrNull()?.id, showLive)
    val reveal = paneState.reveal
    LaunchedEffect(followKey, reveal) {
        if (paneState.follow.shouldFollow(followKey) && !home) listState.animateScrollToItem(0)
        // Opened from a result notification: once that conversation's answer is here, show it from its start.
        val newest = messages.lastOrNull()
        if (reveal != null && reveal == current && !live && newest?.conversationId == reveal && newest.role == MessageRole.ASSISTANT) {
            paneState.reveal = null
            withFrameNanos { }
            revealNewestStart(listState)
        }
    }

    fun submit() {
        val raw = input.text.trim()
        val activeCmd = activeSlashCommand
        val t = if (activeCmd != null) {
            if (raw.isEmpty()) activeCmd.command else "${activeCmd.command} $raw"
        } else {
            input.text
        }
        if (t.isBlank() && pending.isEmpty()) return
        if (runningHere && card !is ChatCard.Ask) {
            if (pending.isNotEmpty()) {
                Toast.makeText(
                    context,
                    tr("You can send photos and files when the current task finishes", "يمكنك إرسال الصور والملفات بعد انتهاء المهمة الحالية"),
                    Toast.LENGTH_SHORT,
                ).show()
            } else if (t.isNotBlank()) {
                pendingSteerText = t
            }
            return
        }
        when {
            vm.send(t) -> {
                onInput(TextFieldValue(""))
                activeSlashCommand = null
                attachOpen = false
            }
            pending.isNotEmpty() && (running || card != null) ->
                Toast.makeText(context, tr("You can send photos and files when the current task finishes", "يمكنك إرسال الصور والملفات بعد انتهاء المهمة الحالية"), Toast.LENGTH_SHORT).show()
            runningHere -> Toast.makeText(context, tr("Your instruction is still here. Try Send again when the task finishes.", "ما زال توجيهك في مربع الكتابة. أعد الإرسال بعد انتهاء المهمة."), Toast.LENGTH_SHORT).show()
            running -> Toast.makeText(context, tr("You can send when the task in the other chat finishes", "يمكنك الإرسال بعد انتهاء المهمة في المحادثة الأخرى"), Toast.LENGTH_SHORT).show()
        }
    }

    val progress = layout == ChatPaneLayout.PROGRESS
    Column(modifier.fillMaxSize().background(c.bg)) {
        if (progress) {
            ProgressHeader(onStop = { vm.stop() })
        } else {
            TopBar(model, fast, showMenuButton, onMenu, onModelChip, onNewChat = { vm.newChat() },
                onLiveVoice = { com.lamsa.agent.voice.live.LiveVoiceService.start(context, current) },
                onLiveCamera = { com.lamsa.agent.vision.live.LiveVisionService.start(context) },
                onOpenTerminal = onOpenTerminal)
        }

        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
            // Tap outside the composer dismisses the keyboard (U3).
            detectTapGestures {
                focusManager.clearFocus()
                val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.hideSoftInputFromWindow(view.windowToken, 0)
            }
        }) {
            if (home) {
                val notifications = remember { NotificationStore.get(context) }
                val notificationVersion by notifications.changes.collectAsState()
                // A burst of notifications reads once: each arrival restarts this, and only the first read is
                // immediate (the loader queries SMS, the calendar and the notification store).
                val tilesLoaded = remember { booleanArrayOf(false) }
                val tiles by produceState(emptyList<TodayTile>(), notificationVersion) {
                    if (tilesLoaded[0]) kotlinx.coroutines.delay(TILES_DEBOUNCE_MS)
                    tilesLoaded[0] = true
                    value = try {
                        val now = ZonedDateTime.now()
                        TodaySummary.build(now, TodayLoader.load(context, now))
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                val proactive = remember { ProactiveSystem.get(context) }
                val nudgeLog by proactive.log.entries.collectAsState()
                HomeContent(
                    latest = conversations.firstOrNull(),
                    onQuickAction = { qa ->
                        onInput(TextFieldValue(qa.prompt, TextRange(qa.prompt.length)))
                        focusRequest++
                    },
                    onContinue = { vm.select(it) },
                    modifier = Modifier.fillMaxSize(),
                    tiles = tiles,
                    tileActions = TodayTileActions(
                        onParcel = {
                            onInput(TextFieldValue(TodaySummary.PARCEL_PROMPT, TextRange(TodaySummary.PARCEL_PROMPT.length)))
                            focusRequest++
                        },
                        onDigest = onOpenDigest,
                        // The event by its time only (its title may come from someone else's invitation).
                        onEvent = { item ->
                            if (!vm.startCardPrompt(tr("Show my ${item.time} event today as a card", "اعرض حدثي عند ${item.time} اليوم في بطاقة"))) {
                                Toast.makeText(context, tr("You can do that when the current task finishes", "يمكنك فعل ذلك بعد انتهاء المهمة الحالية"), Toast.LENGTH_SHORT).show()
                            }
                        },
                    ),
                    nudgeLog = nudgeLog,
                    onNudgeAction = { sent, action -> runNudgeAction(context, sent.dedupeKey, action) { vm.startCardPrompt(it) } },
                    onNudgeClose = { proactive.ignored(it.dedupeKey) },
                )
            } else {
                MessageList(
                    if (progress) FoldLayoutPolicy.latestExchange(messages) else messages,
                    showLive, streaming, liveSteps, listState, Modifier.fillMaxSize(),
                    liveSearches = liveSearches,
                    memoryIds = memoryIds,
                    onForgetMemory = onForgetMemory,
                    memoryTexts = memoryTexts,
                    onRestoreMemory = onRestoreMemory,
                    onOpenMemory = onOpenMemory,
                    paneCardKey = if (layout == ChatPaneLayout.BESIDE_RESULT) FoldLayoutPolicy.resultCard(messages)?.key else null,
                    sessionState = sessionState,
                    onStop = { vm.stop() },
                    // A card button that needs the agent sends its text as the next message here.
                    onCardPrompt = { text ->
                        if (!vm.sendCardPrompt(text)) Toast.makeText(context, tr("You can do that when the current task finishes", "يمكنك فعل ذلك بعد انتهاء المهمة الحالية"), Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = card != null,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                // Keep showing the last card while it animates out.
                var shown by remember { mutableStateOf<ChatCard?>(null) }
                card?.let { shown = it }
                shown?.let { ChatCardView(it, onAnswer = { id, text -> vm.answer(id, text) }) }
            }
            if (running && !runningHere) {
                OtherRunBanner(asking = anyCard != null && card == null, onShow = { active?.let { vm.select(it) } })
            }
            if (pending.isNotEmpty() || attach.busy()) {
                PendingAttachments(
                    pending,
                    busy = attach.busy(),
                    onRemove = { a ->
                        vm.detach(a)
                        scope.launch { store.discard(listOf(a)) }
                    },
                )
            }
            AnimatedVisibility(
                visible = attachOpen,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                AttachSheet(
                    actions = attach,
                    onDictate = if (card !is ChatCard.Confirm) ({ attachOpen = false; dictateTrigger++ }) else null,
                    onProject = onOpenProjectSheet?.let { openProj ->
                        {
                            attachOpen = false
                            openProj()
                        }
                    },
                )
            }
            AnimatedVisibility(
                visible = mentionSuggestions.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                McpMentionAutocompletePopup(
                    suggestions = mentionSuggestions,
                    onSelect = { entry ->
                        val token = activeAtToken ?: return@McpMentionAutocompletePopup
                        val (updated, nextCursor) = com.lamsa.agent.mcp.McpMentionHelper.applySelection(
                            input.text,
                            token.first,
                            entry,
                        )
                        onInput(TextFieldValue(updated, TextRange(nextCursor)))
                        focusRequest++
                    },
                    onConnectClick = {
                        onOpenConnectors()
                    },
                )
            }
            AnimatedVisibility(
                visible = slashSuggestions.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                SlashCommandAutocompletePopup(
                    suggestions = slashSuggestions,
                    onSelect = { entry ->
                        activeSlashCommand = entry
                        onInput(TextFieldValue(""))
                        focusRequest++
                    },
                )
            }
            activeSlashCommand?.let { selected ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SlashCommandBadgePill(
                        command = selected.command,
                        skillName = selected.title,
                        badgeColorHex = selected.badgeColorHex,
                        onRemove = { activeSlashCommand = null },
                    )
                }
            }
            Composer(
                conversationId = current,
                value = input,
                onValueChange = onInput,
                onAppendSpeech = onAppendSpeech,
                placeholder = when {
                    card is ChatCard.Confirm -> tr("Say here if you want it different", "اكتب هنا إذا أردت تغيير شيء")
                    card is ChatCard.Ask -> tr("You can type another answer", "يمكنك كتابة إجابة أخرى")
                    progress && runningHere -> tr("Send to guide the active task", "أرسل لتوجيه المهمة الحالية")
                    runningHere -> tr("Guide the active task", "وجّه المهمة الحالية")
                    activeSlashCommand != null -> tr("Add details for ${activeSlashCommand?.command}", "أضف تفاصيل لـ ${activeSlashCommand?.command}")
                    attachOpen || pending.isNotEmpty() -> tr("Ask with the photo", "اكتب سؤالك مع المرفق")
                    home -> tr("Ask me anything", "اسألني عمّا تريد")
                    else -> tr("Message or task", "رسالة أو مهمة")
                },
                // Stop and steering belong to the run shown here; another conversation's run has the banner.
                running = runningHere,
                showMic = card !is ChatCard.Confirm,
                onSend = { submit() },
                onStop = { vm.stop() },
                focusRequester = focus,
                attachOpen = attachOpen,
                onAttach = { attachOpen = !attachOpen },
                hasAttachments = pending.isNotEmpty() || activeSlashCommand != null,
                dictateTrigger = dictateTrigger,
            )
        }
    }
    pendingSteerText?.let { instruction ->
        AlertDialog(
            onDismissRequest = { pendingSteerText = null },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("Guide the active task?", "هل تريد توجيه المهمة الحالية؟"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Text(
                    tr(
                        "This will be added as an instruction to the task already running, not sent as a new chat message.",
                        "ستُضاف هذه الرسالة كتوجيه للمهمة الجارية، ولن تُرسل كرسالة محادثة جديدة.",
                    ),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.textSub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingSteerText = null
                    if (vm.steer(instruction)) {
                        onInput(TextFieldValue(""))
                        activeSlashCommand = null
                        attachOpen = false
                    } else {
                        Toast.makeText(
                            context,
                            tr("The task has ended. Your message is still in the composer.", "انتهت المهمة؛ ما زالت رسالتك في مربع الكتابة."),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) {
                    Text(tr("Add instruction", "أضف التوجيه"), color = c.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSteerText = null }) {
                    Text(tr("Keep editing", "متابعة التعديل"), color = c.text)
                }
            },
        )
    }
}

@Composable
private fun TopBar(
    model: String,
    fast: Boolean,
    showMenuButton: Boolean,
    onMenu: () -> Unit,
    onModelChip: () -> Unit,
    onNewChat: () -> Unit,
    /** U3: live voice moved here from the composer row (menu: voice chat, share camera). */
    onLiveVoice: () -> Unit = {},
    onLiveCamera: () -> Unit = {},
    onOpenTerminal: (() -> Unit)? = null,
) {
    val c = pu
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showMenuButton) IconBtn(PuIcons.Menu, tr("Conversations", "المحادثات"), onMenu) else Spacer(Modifier.width(44.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .clickable(role = Role.Button, onClick = onModelChip)
                    .semantics { contentDescription = tr("Model: ${modelDisplayName(model)}${if (fast) ", fast mode" else ""}. Change", "النموذج: ${modelDisplayName(model)}${if (fast) "، الوضع السريع" else ""}. تغيير") }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    modelChipName(model),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (fast) FastTag()
                Icon(PuIcons.ChevronDown, null, tint = c.textSub, modifier = Modifier.size(14.dp))
            }
        }
        if (onOpenTerminal != null) {
            IconBtn(PuIcons.Terminal, tr("Live terminal", "الطرفية الحية"), onOpenTerminal)
        }
        IconBtn(PuIcons.Plus, tr("New chat", "محادثة جديدة"), onNewChat)
    }
}


@Composable
private fun ProgressHeader(onStop: () -> Unit) {
    val c = pu
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = 18.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentDot()
        Spacer(Modifier.width(10.dp))
        Text(tr("Operating another app", "يعمل في تطبيق آخر"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(c.dangerSoft)
                .clickable(role = Role.Button, onClickLabel = tr("Stop task", "إيقاف المهمة"), onClick = onStop)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(c.danger))
            Text(tr("Stop", "إيقاف"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.danger)
        }
    }
}

/** Shown when the agent is working in a different conversation than the one on screen. */
@Composable
private fun OtherRunBanner(asking: Boolean, onShow: () -> Unit) {
    val c = pu
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.liveBg)
            .clickable(role = Role.Button, onClick = onShow)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentDot()
        Spacer(Modifier.width(10.dp))
        Text(
            if (asking) tr("A question is waiting in another chat", "هناك سؤال بانتظارك في محادثة أخرى") else tr("Working in another chat", "هناك مهمة تعمل في محادثة أخرى"),
            Modifier.weight(1f),
            fontSize = 13.5.sp,
            color = c.liveText,
        )
        Text(tr("View", "عرض"), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.liveText)
    }
}

/**
 * Scrolls the reversed message list so the newest item (index 0) shows from its top: an answer taller than the
 * list would otherwise show only its end. A short answer is left where it is.
 */
private suspend fun revealNewestStart(state: LazyListState) {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return
    val viewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
    if (viewport <= 0 || item.size <= viewport) return
    state.scrollToItem(0, item.size - viewport)
}

/** Notifications arriving within this of each other re-read the home tiles once. */
private const val TILES_DEBOUNCE_MS = 2_000L
