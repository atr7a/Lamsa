package com.lamsa.agent.app

import com.lamsa.agent.i18n.tr
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.lamsa.agent.core.AgentEvent
import com.lamsa.agent.core.AgentLoop
import com.lamsa.agent.core.PlanPersistence
import com.lamsa.agent.core.CodingAccess
import com.lamsa.agent.core.SteeringQueue
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.BuildConfig
import com.lamsa.agent.core.AgentPrompt
import com.lamsa.agent.core.RoutineAccess
import com.lamsa.agent.routine.RoutineRun
import com.lamsa.agent.routine.RoutineSystem
import com.lamsa.agent.chat.ConversationSearch
import com.lamsa.agent.connectors.Connectors
import com.lamsa.agent.chat.ForgottenMemory
import com.lamsa.agent.chat.MemoryRef
import com.lamsa.agent.memory.AppTipStore
import com.lamsa.agent.memory.AppTips
import com.lamsa.agent.memory.MemoryRanker
import com.lamsa.agent.memory.MemoryStore
import com.lamsa.agent.cards.CardSpec
import com.lamsa.agent.cards.ResultsCard
import com.lamsa.agent.cards.SourceLink
import com.lamsa.agent.chat.ReplyExtras
import com.lamsa.agent.usage.RequestKind
import com.lamsa.agent.usage.UsageStore
import java.util.concurrent.atomic.AtomicInteger
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.ChatRepository
import com.lamsa.agent.chat.HistoryBuilder
import com.lamsa.agent.chat.ImageBudget
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.chat.NOTE_STEP
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.chat.StepState
import com.lamsa.agent.files.AndroidExifReader
import com.lamsa.agent.files.AttachmentStore
import com.lamsa.agent.files.FileTools
import com.lamsa.agent.model.WebSearch
import com.lamsa.agent.model.ModelAuth
import com.lamsa.agent.model.ModelException
import com.lamsa.agent.phone.AndroidMessaging
import com.lamsa.agent.phone.AndroidPhone
import com.lamsa.agent.phone.RunTrigger
import com.lamsa.agent.model.ModelOptions
import com.lamsa.agent.model.OpenAiResponsesClient
import com.lamsa.agent.service.PhoneUseAccessibilityService
import com.lamsa.agent.ui.MainActivity
import com.lamsa.agent.ui.chat.toolActivityLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.cancelAndJoin
import com.lamsa.agent.notify.NeedsOk
import com.lamsa.agent.notify.Notifier
import com.lamsa.agent.notify.UpdateThrottle
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Where a message came from. ASSIST (side-button sheet) looks at the screen first and shows the overlay from the start.
 * CARD is a result-card button: its text was not written by the user, so it never counts as user authorization to send.
 * ROUTINE is a routine that fired by itself: like CARD, it sends only after the confirm card unless the user turned
 */
enum class Source {
    APP, ASSIST, CARD, ROUTINE,

    /** A message the paired owner sent through their Telegram bot: never skips a send confirmation. */
    REMOTE;

    /** Who started a run with [text], for writes confirmed on a card (ConfirmGate). */
    fun trigger(text: String, suggested: Boolean = false): RunTrigger = if (suggested) RunTrigger.Other else when (this) {
        APP -> RunTrigger.Typed
        CARD -> RunTrigger.CardButton(text)
        ASSIST, ROUTINE, REMOTE -> RunTrigger.Other
    }

    /** The attachments a message from this source may carry: none for a card button or a routine. */
    fun allowed(attachments: List<Attachment>): List<Attachment> = if (this == CARD || this == ROUTINE || this == REMOTE) emptyList() else attachments

    /**
     * Whether the user message itself carries text the user did not write: a routine quoting a notification or
     * an event, a side-button suggestion written from the screen, or attachments. The conversation is
     * flagged together with that message, so a run that ends early still leaves it tainted.
     */
    fun messageIsThirdParty(routine: RoutineRun?, suggested: Boolean, attachments: List<Attachment>): Boolean =
        routine?.thirdParty == true || suggested || allowed(attachments).isNotEmpty()

    /** Whether runs from this source get the conversation's history; a routine run starts from its prompt alone. */
    fun usesHistory(): Boolean = this != ROUTINE

    /** The history taint a run from this source carries, given the conversation's third-party flag. */
    fun historyTainted(conversationFlag: Boolean): Boolean = usesHistory() && conversationFlag

    /** Whether the model's user_authorized may skip the SEND confirmation in a run from this source. */
    fun trustsUserAuthorized(routine: RoutineRun?): Boolean = when (this) {
        CARD, REMOTE -> false
        ROUTINE -> routine?.trustSend == true
        APP, ASSIST -> true
    }
}

/**
 * Runs one message of a conversation at a time and stores the user message plus one assistant reply.
 * The overlay (and touch blocking) only comes up once the agent is about to touch the device, or from the
 * start for [Source.ASSIST]; once up, it is always cleaned up.
 */
class AgentRunner(
    private val context: Context,
    private val settings: SettingsStore,
    private val http: OkHttpClient,
    private val chats: ChatRepository,
    private val uiVisible: StateFlow<Boolean>,
    private val usage: UsageStore,
    private val memories: MemoryStore,
    private val tips: AppTipStore,
    private val conversationSearch: ConversationSearch,
    /** Connected MCP servers and Google; their tools are added to each run. */
    private val connectors: Connectors? = null,
    /** Optional local coding workspace, terminal and Git tools. */
    private val coding: CodingAccess? = null,
    /** WP-3 three-tier run permissions; AppGraph feeds its live state flow value. */
    private val permissionMode: () -> com.lamsa.agent.policy.PermissionMode = { com.lamsa.agent.policy.PermissionMode.ASK_ALWAYS },
    /** Stage 5: project workspaces; null (tests) = no workspace scoping, memory behaves as before. */
    private val workspaces: com.lamsa.agent.workspace.WorkspaceRegistry? = null,
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, e -> Log.e(TAG, "uncaught runner error", e) },
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val runSlot = RunSlot()
    private val runGeneration = RunGeneration()
    private val observationContextSessions = mutableSetOf<String>()
    @Volatile private var activeRunId = 0L
    val running: StateFlow<Boolean> = runSlot.running

    private val _activeConversation = MutableStateFlow<Long?>(null)

    /** The conversation of the current run, or of the last run once it ended. */
    val activeConversation: StateFlow<Long?> = _activeConversation.asStateFlow()

    private val _streamingText = MutableStateFlow("")

    // The current turn's text as received; [streamingText] shows it without citation marks.
    private var rawStream = ""

    /** The current model turn's reply text while it streams; empty between turns and once the reply is saved. */
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _liveSteps = MutableStateFlow<List<StepLog>>(emptyList())

    /** The current run's step lines so far; cleared together with [streamingText] once the reply is saved. */
    val liveSteps: StateFlow<List<StepLog>> = _liveSteps.asStateFlow()

    private val _liveSearches = MutableStateFlow(0)


    val liveSearches: StateFlow<Int> = _liveSearches.asStateFlow()

    /** Real-time thinking trace, MCP/tool badges, live timer, and instant stream cancellation state. */
    val sessionCoordinator = SovereignSessionCoordinator()
    val sessionState: StateFlow<SovereignSessionState> = sessionCoordinator.state

    /** Dynamic `/` slash command + `.lamsa_internal/skills_vault` SKILL.md registry. */
    val slashRegistry = com.lamsa.agent.skills.DynamicSlashCommandRegistry { context.filesDir }

    /** WP-4: the installed SKILL.md skills, for the on-demand catalog in the system prompt. */
    private val skillRoots = listOf(
        com.lamsa.agent.skills.GitHubSkillSourceRegistry.vaultDir(context.filesDir),
    )

    private val _currentTask = MutableStateFlow("")

    /** The message of the current run, or of the last run once it ended (the home-screen task widget's title). */
    val currentTask: StateFlow<String> = _currentTask.asStateFlow()


    @Volatile private var quietHours = QuietHours()

    private fun quietNow(): Boolean = quietHours.contains(java.time.LocalTime.now().let { it.hour * 60 + it.minute })

    /** Cards for the chat screen; requests go here until the overlay comes up. */
    val chatGate = ChatUserGate { _activeConversation.value }
    private val attachmentStore = AttachmentStore(context)

    /** Where the current (or last) run came from; a routine's questions are announced even with the app open. */
    @Volatile private var runSource: Source? = null

    /** The screen-on lock of a run that uses the device. */
    private val awake = ScreenAwake(context)

    init {
        scope.launch {
            try {
                settings.quietHours.collect { quietHours = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "reading quiet hours failed", e)
            }
        }
        // A card left from a previous process can no longer be answered.
        guarded("needs-ok cleanup") { Notifier.cancelNeedsOk(context) }
        scope.launch { announceCards() }
        // The screen stays on from a run's first use of the device (engage) to the run's end; chat-only runs
        // never hold it.
        scope.launch { running.collect { if (!it) awake.release() } }
    }

    /**
     * A card waiting in the chat while the app is not in front (or any card of a routine run, which nobody may be
     * watching) becomes a "needs your OK" notification; it goes away once the card is answered or given up.
     */
    private suspend fun announceCards() {
        var shown: Long? = null
        combine(chatGate.card, uiVisible) { card, visible -> card to visible }.collect { (card, visible) ->
            try {
                if (card == null) {
                    if (shown != null) Notifier.cancelNeedsOk(context)
                    shown = null
                } else if (card.id != shown && (!visible || runSource == Source.ROUTINE)) {
                    val id = _activeConversation.value
                    val title = id?.let { c -> chats.conversations().first().firstOrNull { it.id == c }?.title }
                    if (Notifier.needsOk(context, card, id, title, quietNow())) shown = card.id
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "needs-ok notification failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * A "needs your OK" notification's button: answers the waiting card through the same [ChatUserGate.answer] as
     * the card's own buttons, only when it is still the card the notification showed and the button may answer it
     * ([NeedsOk.answer]). False when nothing was answered.
     */
    fun answerFromNotification(key: String, button: NeedsOk.Button): Boolean {
        val card = chatGate.card.value ?: return false
        val answer = NeedsOk.answer(card, key, button) ?: return false
        chatGate.answer(card.id, answer)
        return true
    }

    @Volatile private var job: Job? = null
    @Volatile private var finishing = false
    @Volatile private var steering: SteeringQueue? = null
    @Volatile private var session: OverlaySession? = null
    @Volatile private var steps: MutableList<StepLog>? = null

    /**
     * Sends [text] to [conversationId], or to a new conversation titled with its first 30 characters when null.
     * Returns true only when a run was actually launched. [attachments] go with the user message (never for
     * [Source.CARD]). [suggested]: [text] is a side-button suggestion the model wrote from the screen, so it is
     * never taken as the user's authorization to send (like a card button).
     */
    fun send(
        conversationId: Long?,
        text: String,
        source: Source,
        attachments: List<Attachment> = emptyList(),
        routine: RoutineRun? = null,
        suggested: Boolean = false,
        /** No "already running" toast: a routine firing in the background defers its run by itself. */
        quiet: Boolean = source == Source.ROUTINE,
    ): Boolean {
        if (source == Source.ASSIST && PhoneUseAccessibilityService.instance?.overlay == null) {
            if (!quiet) toast(if (running.value) tr("Already running", "يعمل بالفعل") else NO_SERVICE)
            return false
        }
        val files = source.allowed(attachments)
        if (source == Source.APP) {
            when {
                PlanCommands.isPlan(text) -> AppGraph.agentMode.value = AgentMode.PLAN
                AgentMode.PLAN == AppGraph.agentMode.value && PlanCommands.isExecute(text) -> AppGraph.agentMode.value = AgentMode.BUILD
            }
        }
        val turnKind = if (source == Source.APP) TurnRouter.route(text, files.isNotEmpty()) else TurnKind.WORK
        var runId = 0L
        var overlay: OverlaySession? = null
        // Atomic: the slot is taken and the job published together, and an older run's completion frees the slot
        // only for its own job, so it can never free (or reset) this run while it is starting.
        val launched = runSlot.claim {
            finishing = false
            runSource = source
            runId = runGeneration.begin()
            activeRunId = runId
            sessionCoordinator.reserveRun(runId)
            _currentTask.value = text.trim()
            val o = OverlaySession(onStop = { stop() }, onSteer = { steer(it) })
            overlay = o
            session = o
            sessionCoordinator.registerAbortHook(runId) {
                runCatching { http.dispatcher.runningCalls().forEach { it.cancel() } }
                runCatching { http.dispatcher.queuedCalls().forEach { it.cancel() } }
            }
            // Lazy: the job is published before it can run, so stop() can never miss it.
            scope.launch(start = CoroutineStart.LAZY) {
                run(conversationId, text, source, o, files, routine, suggested, turnKind, runId)
            }
                .also { job = it }
        }
        if (launched == null) {
            if (!quiet) toast(tr("Already running", "يعمل بالفعل"))
            return false
        }
        // A new run silences a reply still being read aloud (not a refused one, e.g. a routine firing while busy).
        ReadAloud.stop()
        val started = overlay!!
        // The run's end, or a job cancelled before its body ever ran: reset state, release the overlay, free the slot.
        launched.invokeOnCompletion {
            runSlot.release(launched) {
                if (activeRunId == runId) {
                    runGeneration.invalidate(runId)
                    activeRunId = 0L
                    started.releaseNow()
                    sessionCoordinator.finishRun(runId)
                    rawStream = ""
                    _streamingText.value = ""
                    _liveSteps.value = emptyList()
                    _liveSearches.value = 0
                }
            }
        }
        launched.start()
        return true
    }

    /**
     * A plain conversational answer with no tools, for chats that live outside the app (the Telegram bot).
     * It does not take the run slot, so it answers while a task is running. Null when no model is set up.
     */
    suspend fun chatReply(history: List<com.lamsa.agent.model.InputItem>, instructions: String, client: okhttp3.OkHttpClient): String? {
        val backend = resolveBackend() ?: return null
        val options = ModelOptions(
            settings.model.first(),
            settings.fastMode.first(),
            "low",
            webSearch = settings.webSearch.first(),
            temperature = settings.inferenceTemperature.first(),
            maxTokens = settings.inferenceMaxTokens.first().takeIf { it > 0 },
        )
        return backend.client(options, client).next(instructions, history, emptyList()).text
    }

    fun stop() {
        runGeneration.invalidate(activeRunId)
        sessionCoordinator.abortImmediately(activeRunId)
        job?.cancel()
    }

    /** Stops the run and waits until it has ended: its reply, memories and tips are written (or dropped) by then. */
    suspend fun stopAndWait() {
        runGeneration.invalidate(activeRunId)
        sessionCoordinator.abortImmediately(activeRunId)
        job?.cancelAndJoin()
    }

    fun steer(text: String): Boolean {
        if (finishing || job?.isActive != true) return false
        val queue = steering ?: return false
        if (!queue.post(text)) return false
        steps?.let { publishStep(it, tr("Me: $text", "توجيه مني: $text")) }
        session?.addLine(tr("Me: $text", "توجيه مني: $text"))
        return true
    }

    private suspend fun run(
        conversationId: Long?,
        text: String,
        source: Source,
        overlay: OverlaySession,
        attachments: List<Attachment> = emptyList(),
        routine: RoutineRun? = null,
        suggested: Boolean = false,
        turnKind: TurnKind,
        runId: Long,
    ) {
        // The run's state lives in [RunState] and its body in [runBody]: the end below stays in a small method.
        // A Stop used to abort the process here (ART: 'divide by zero' with a pending JobCancellationException)
        // while this cleanup sat at the end of the very large body, so nothing was saved, the chat never came
        // back and the running-task notification stayed.
        val st = RunState()
        val checkpointManager = com.lamsa.agent.coding.WorkspaceCheckpointManager(context.filesDir)
        val checkpointSession = checkpointManager.beginSession(text.take(80))
        st.checkpointSession = checkpointSession
        checkpointManager.activateSession(checkpointSession)
        try {
            runBody(st, conversationId, text, source, overlay, attachments, routine, suggested, turnKind, runId)
        } finally {
            checkpointManager.clearActiveSession(checkpointSession)
            st.watcher?.cancel()
            val capturedThinking: String? = null
            val cpId = checkpointSession.checkpointId.takeIf { checkpointSession.touchedCount() > 0 }
            val cpSummary = if (cpId != null) checkpointSession.summaryText() else null
            val runJob = currentCoroutineContext().job
            withContext(NonCancellable) {
                // The run slot is freed by the job's completion (RunSlot, see send()), never here.
                endRun(
                    EndOfRun(
                        overlay, st.progress, st.conversation, st.reply, st.sources, st.searchCount(),
                        st.usedMemories, st.remembered.toList(), st.forgotten.toList(), st.runSteps.toList(), st.runCards.toList(),
                        st.runExecutor?.thirdPartySeen == true, st.cancelled, source, st.learned, st.tipsOn, st.modelCalls.get(),
                        st.deviceUsed, st.stayInApp, st.outcome, st.runTitle, routine, st.serviceLost.get(), st.failureCode,
                        capturedThinking, cpId, cpSummary, runId,
                    ),
                    runJob,
                )
            }
        }
    }

    private suspend fun runBody(
        st: RunState,
        conversationId: Long?,
        text: String,
        source: Source,
        overlay: OverlaySession,
        attachments: List<Attachment>,
        routine: RoutineRun?,
        suggested: Boolean,
        turnKind: TurnKind,
        runId: Long,
    ) {
        st.runJob = currentCoroutineContext()[Job]
        val runPreparationStartedNanos = System.nanoTime()
        // Read once: getters in this very large method trip a D8 register bug (VerifyError on device).
        val msg = RunMessages()

        // Shows the overlay; from then on, losing the accessibility service cancels the run as a failure.
        suspend fun engage(): Boolean {
            if (overlay.active) return true
            val id = st.conversation ?: return false
            if (!overlay.engage(id, tr("Start: $text", "البدء: $text"))) return false
            // A routine never turns the screen on by itself (it may fire at 3 a.m.); it only keeps a lit one on.
            awake.hold(wakeUp = source != Source.ROUTINE)
            st.watcher = scope.launch {
                PhoneUseAccessibilityService.connected.first { !it }
                st.serviceLost.set(true)
                st.runJob?.cancel()
            }
            return true
        }

        try {
            val firstId = conversationId ?: chats.createConversation(Attachment.title(text, attachments, TITLE_CHARS))
            st.conversation = firstId
            _activeConversation.value = firstId
            val priorMessages = if (conversationId != null && source.usesHistory()) {
                withContext(Dispatchers.IO) { chats.messages(firstId).first() }
            } else {
                emptyList()
            }
            // Persist the user message immediately so the UI shows the turn right away before heavy IO work.
            val id = storeUserMessage(firstId, text, attachments, source.messageIsThirdParty(routine, suggested, attachments))
            st.conversation = id
            if (source == Source.ASSIST && !engage()) {
                st.reply = msg.noService
                toast(msg.noService)
                return
            }

            val backend = resolveBackend()
            if (backend == null) {
                finishing = true
                st.reply = msg.notSignedIn
                overlay.update(AgentEvent.Failed(msg.notSignedIn))
                return
            }
            // Offline fail-fast (WP-2): a cloud run starts only with a validated network, so the error arrives
            // right here instead of after the Thinking state and a doomed model call. A device-local server
            // (localhost/LAN endpoint) works without internet and is never blocked.
            if (runBlockedOffline(backend.requiresInternet, networkValidated())) {
                finishing = true
                st.reply = msg.offline
                overlay.update(AgentEvent.Failed(msg.offline))
                return
            }

            val budget = ImageBudget()
            val parsedSlash = slashRegistry.parse(text)
            val basePromptText = if (parsedSlash != null) {
                slashRegistry.buildInjectedPrompt(parsedSlash, text)
            } else {
                text
            }
            val modelPromptText = if (turnKind == TurnKind.WORK) appendMentionRouting(basePromptText, text) else basePromptText
            val ledgerStore = if (turnKind == TurnKind.WORK) {
                com.lamsa.agent.core.SqliteTaskLedgerStore(context)
            } else {
                null
            }

            val prep = coroutineScope {
                val msgJob = async(Dispatchers.IO) {
                    HistoryBuilder.userItem(modelPromptText, attachments, withContent = true, loadImage = budget.load(attachmentStore::loadImage))
                }
                val histJob = async(Dispatchers.IO) {
                    if (priorMessages.isEmpty() || id != firstId) {
                        emptyList()
                    } else {
                        HistoryBuilder.build(priorMessages, loadImage = budget.load(attachmentStore::loadImage))
                    }
                }
                val skillsJob = async(Dispatchers.IO) {
                    if (turnKind == TurnKind.CHAT) return@async emptyList()
                    try {
                        com.lamsa.agent.skills.GitHubSkillSourceRegistry.migrateLegacySkills(context.filesDir)
                        val off = com.lamsa.agent.skills.SkillSwitches.off(context)
                        com.lamsa.agent.skills.SkillLoader.mergedCatalog(skillRoots).filter { it.name.lowercase() !in off }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "skill catalog unavailable: ${e.javaClass.simpleName}")
                        emptyList()
                    }
                }
                val connJob = async(Dispatchers.IO) {
                    if (turnKind == TurnKind.CHAT) return@async null
                    try {
                        // A slow or dead MCP server must not hold up the reply.
                        kotlinx.coroutines.withTimeoutOrNull(CONNECTOR_WAIT_MS) { connectors?.forRun() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "connectors unavailable: ${e.javaClass.simpleName}")
                        null
                    }
                }
                val ledgerJob = async(Dispatchers.IO) {
                    if (turnKind == TurnKind.CHAT) {
                        com.lamsa.agent.core.TaskLedger(text)
                    } else {
                        ledgerStore?.load(text) ?: com.lamsa.agent.core.TaskLedger(text)
                    }
                }
                PreparedRunIO(
                    message = msgJob.await(),
                    history = histJob.await(),
                    skills = skillsJob.await(),
                    connectorTools = connJob.await(),
                    taskLedger = ledgerJob.await(),
                )
            }
            val message = prep.message
            val history = prep.history
            val skills = prep.skills
            val connectorTools = prep.connectorTools
            val taskLedger = prep.taskLedger

            val memoryOn = settings.memoryEnabled.first()
            val policy = RunMemoryPolicy.of(memoryOn, settings.autoRemember.first(), source)
            st.tipsOn = policy.appTips
            val activeWorkspace = try {
                if (turnKind == TurnKind.CHAT) null else settings.activeWorkspaceId.first()?.let { workspaces?.get(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "active workspace unreadable: ${e.javaClass.simpleName}")
                null
            }
            val chosen = if (policy.inject) {
                try {
                    MemoryRanker.top(
                        text,
                        com.lamsa.agent.workspace.WorkspaceRegistry
                            .scopedMemories(memories.candidates(text), activeWorkspace?.id)
                            .filter { com.lamsa.agent.memory.MemorySecrets.refusal(it.text) == null },
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "reading memories failed", e)
                    emptyList()
                }
            } else {
                emptyList()
            }
            st.usedMemories = chosen.filter { it.score > 0 }.map { MemoryRef(it.memory.id, it.memory.text) }
            val personalization = settings.personalization.first()
            val modelProfile = try {
                settings.activeModelProfile()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "model profile unreadable: ${e.javaClass.simpleName}")
                null
            }
            val webSearch = turnKind == TurnKind.WORK && AppGraph.agentMode.value != AgentMode.CHAT && settings.webSearch.first()
            var instructions = AgentPrompt.build(personalization, policy.inject, policy.offerRemember, webSearch, skills)
            modelProfile?.systemPrompt?.trim()?.takeIf { it.isNotEmpty() }?.let { instructions += "\n\n$it" }
            if (activeWorkspace != null) {
                com.lamsa.agent.workspace.WorkspaceRegistry.promptBlock(activeWorkspace)?.let { instructions += "\n\n$it" }
            }
            val observationProject = activeWorkspace?.name ?: "default"
            val observationSession = "conversation-$id"
            val observationRepository = if (turnKind == TurnKind.WORK && AppGraph.agentMode.value != AgentMode.CHAT) {
                runCatching {
                    com.lamsa.agent.memory.AndroidObservationRepository(
                        com.lamsa.agent.chat.ChatDb.get(context).writable,
                    )
                }.getOrNull()
            } else {
                null
            }
            val observationService = observationRepository?.let {
                com.lamsa.agent.memory.ObservationService(
                    repository = it,
                    projectProvider = { observationProject },
                    sessionProvider = { observationSession },
                    requestProvider = { message.text },
                )
            }
            val observationEvents = Collections.synchronizedList(mutableListOf<com.lamsa.agent.memory.ToolObservationEvent>())
            val observationModule = observationRepository?.let { repository ->
                observationService?.let { service ->
                    com.lamsa.agent.memory.ObservationToolModule(repository, service)
                }
            }
            if (observationService != null && turnKind == TurnKind.WORK) {
                val sessionKey = "$id:${activeWorkspace?.id ?: "default"}"
                val shouldInject = synchronized(observationContextSessions) { observationContextSessions.add(sessionKey) }
                if (shouldInject) {
                    try {
                        val recent = observationService.recentIndex(observationProject)
                        instructions += "\n\nRecent project decisions (use IDs with mem_get only when needed):\n$recent"
                    } catch (error: Exception) {
                        Log.w(TAG, "reading observation context failed", error)
                    }
                }
            }
            if (turnKind == TurnKind.WORK && AppGraph.agentMode.value == AgentMode.PLAN) {
                instructions += "\n\n" + AgentPrompt.PLAN_MODE
            }
            val memoryNote = AgentPrompt.memoryNote(chosen, policy.inject)
            val title = chats.conversations().first().firstOrNull { it.id == id }?.title
            st.runTitle = title
            st.progress = watchProgress(id, title ?: text)
            val queue = SteeringQueue()
            val options = ModelOptions(
                if (source == Source.ROUTINE) settings.routineModel.first() else settings.model.first(),
                settings.fastMode.first(),
                if (turnKind == TurnKind.CHAT) "minimal" else {
                    modelProfile?.effort?.takeIf { it.isNotBlank() }
                        ?: settings.reasoningEffort.first().wire
                },
                webSearch = webSearch,
                promptCacheKey = "lamsa-conversation-$id",
                verbosity = personalization.length.verbosity,
                temperature = modelProfile?.temperature ?: settings.inferenceTemperature.first(),
                maxTokens = modelProfile?.maxTokens ?: settings.inferenceMaxTokens.first().takeIf { it > 0 },
            )
            val model = backend.client(options, http)
            // Empty-reply fallback (WP-2): when the chosen model keeps replying empty after its nudges, the run
            // rotates once through the fallback chain. Only the OpenAI-compatible backend carries that chain.
            val modelFallback = com.lamsa.agent.models.RuntimeModelFallback()
            var activeModelId = options.model
            // The fast helper (delegate): the provider's light model at low effort, unless the run already uses it
            // (a provider without a light model has no helper).
            val light = backend.lightModel
            val helperModel = if (settings.helperModel.first() && light != null && options.model != light) {
                backend.client(
                    options.copy(
                        model = light, effort = "low", webSearch = false,
                        promptCacheKey = options.promptCacheKey?.let { "$it-helper" }, verbosity = null,
                    ),
                    http,
                )
            } else {
                null
            }
            // photos_look's sub-call: same sign-in and usage, but no hosted web search (an image must not start one).
            val vision = backend.client(options.copy(webSearch = false, promptCacheKey = null), http)
            // An earlier run here read text the user did not write; the history may carry it.
            val historyTainted = source.historyTainted(
                source.usesHistory() && try {
                    chats.thirdPartySeen(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "reading the third-party flag failed", e)
                    true
                },
            )
            val capabilityGate = settings.capabilityGateSnapshot()
            val capabilityEnforcer = com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer(capabilityGate)
            val downloadsDir = java.io.File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "Lamsa",
            )
            val workspaceDir = java.io.File(context.filesDir, "workspaces")
            val sovereignModules = com.lamsa.agent.tools.AndroidSovereignToolBridges.buildAllSovereignModules(
                context = context,
                workspaceDir = workspaceDir,
                downloadsDir = downloadsDir,
                http = http,
                capabilityGate = capabilityGate,
                onBeforeFileModify = { file, display -> st.checkpointSession?.snapshotBeforeModify(file, display) },
            )
            // The real Drive REST tools (gdrive_*), on the same Google session and the same gate
            // as the UI; the gate decides whether the agent may reach them at all.
            val driveModule = com.lamsa.agent.connectors.GoogleDriveBackupAndMcp(
                http = http,
                accessTokenProvider = { AppGraph.connectors.google.accessToken() },
                gate = capabilityGate,
            )
            val runGate = RoutingUserGate(overlay.gate, chatGate) { overlay.active }.let { gate ->
                // Nobody may be watching a routine: say a question is waiting, and give up after a while.
                if (source != Source.ROUTINE) {
                    gate
                } else {
                    TimedUserGate(gate, TimedUserGate.ROUTINE_TIMEOUT_MS)
                }
            }
            val telegramModule = com.lamsa.agent.sync.TelegramVaultToolModule(
                service = AppGraph.telegramStorage,
                backupCenter = com.lamsa.agent.sync.DriveSyncCenter(context.filesDir, capabilityGate),
                appContext = context,
                capabilityGate = capabilityGate,
                confirm = runGate,
            )
            val extensionsModule = com.lamsa.agent.tools.ExtensionsModule(
                context = context,
                http = http,
                connectors = connectors,
                gate = runGate,
                canInstall = source != Source.ROUTINE && !suggested,
            )
            val capabilityResolver = com.lamsa.agent.core.CapabilityResolver.forModules(
                sovereignModules + driveModule + telegramModule + extensionsModule + listOfNotNull(observationModule),
            )
            val startMode = AppGraph.agentMode.value
            val loop = AgentLoop(
                model,
                ToolExecutor(
                    LiveDeviceController,
                    runGate,
                    if (Environment.isExternalStorageManager()) {
                        FileTools(Environment.getExternalStorageDirectory(), AndroidExifReader())
                    } else {
                        null
                    },
                    trustUserAuthorized = source.trustsUserAuthorized(routine) && !suggested,
                    memory = policy.access(memories, conversationSearch, id, title, workspaceId = activeWorkspace?.id),
                    // A side-button suggestion's text was written from the screen: it never counts as typed.
                    phone = AndroidPhone.access(context, http, vision, source.trigger(text, suggested)) {
                        chats.messages(id).first().flatMap { it.cards }
                    },
                    messaging = AndroidMessaging.access(context),
                    connectors = connectorTools,
                    coding = coding,
                    routines = routineAccess(),
                    historyTainted = historyTainted,
                    // The switch never widens a routine run: nobody wrote this request just now.
                    confirmSend = settings.confirmSend.first() || source == Source.ROUTINE,
                    screenshots = settings.screenContent.first() == ScreenContent.ALL,
                    fixedSend = routine?.fixedSend,
                    appContext = context,
                    inlineRisk = settings.riskJudge.first(),
                    capabilityEnforcer = capabilityEnforcer,
                    extraModules = sovereignModules + driveModule + telegramModule + extensionsModule + listOfNotNull(observationModule),
                    permissionMode = permissionMode,
                    capabilityResolver = capabilityResolver,
                    agentMode = { AppGraph.agentMode.value },
                    observationCapture = observationService?.let { service ->
                        { toolName: String, arguments: Map<String, String>, output: String, success: Boolean ->
                            synchronized(observationEvents) {
                                observationEvents += com.lamsa.agent.memory.ToolObservationEvent(toolName, arguments, output, success)
                            }
                        }
                    },
                    turnIntent = if (source == Source.APP) TurnRouter.classify(text, attachments.isNotEmpty()) else com.lamsa.agent.app.TurnIntent.WORK,
                ).also {
                    // A suggestion's prompt came from screen text, so the run is third-party from its first step;
                    // so is a run with MCP tools, whose descriptions the server wrote (and may change any time).
                    if (routine?.thirdParty == true || suggested || hasMcpTools(connectorTools)) it.markThirdParty()
                    st.runExecutor = it
                },
                queue,
                instructions = instructions,
                taskLedger = taskLedger,
                ledgerStore = if (startMode == AgentMode.PLAN) null else ledgerStore,
                onTimings = { Log.i(TAG, "timing ${it.format()}") },
                helperModel = helperModel,
                appTips = if (policy.appTips) {
                    { pkg -> AppTips.note(pkg, tips.top(pkg, text, TIPS_PER_APP)) }
                } else {
                    null
                },
                swapModel = if (backend is ModelBackend.Chat) {
                    {
                        modelFallback.recordFailure(activeModelId, 500)
                        val next = modelFallback.selectActiveModel(activeModelId)
                        if (next == activeModelId) {
                            null
                        } else {
                            activeModelId = next
                            backend.client(options.copy(model = next), http)
                        }
                    }
                } else {
                    null
                },
                toolsEnabled = turnKind == TurnKind.WORK && startMode != AgentMode.CHAT,
            )
            steps = st.runSteps
            steering = queue
            // Captured before the run: a mode switch mid-run must not change how its end is treated.
            var traceStarted = false
            val preparationMs = (System.nanoTime() - runPreparationStartedNanos) / 1_000_000L
            Log.i(TAG, "timing run=$runId prepare=${preparationMs}ms mode=${turnKind.name.lowercase()}")
            try {
                loop.run(history, message.text, observeFirst = source == Source.ASSIST, images = message.images, attached = attachments.isNotEmpty(), note = memoryNote).collect { event ->
                if (event == AgentEvent.DeviceUse) {
                    if (!runGeneration.dispatch(runId) { st.deviceUsed = true }) return@collect
                    if (!runGeneration.isCurrent(runId) || !engage()) {
                        if (runGeneration.isCurrent(runId)) throw NoServiceException()
                        return@collect
                    }
                    if (!runGeneration.dispatch(runId) {
                            overlay.update(event)
                            flagThirdPartyEarly(st.runExecutor, st.conversation, st.flaggedThirdParty)
                        }
                    ) return@collect
                } else {
                    var persistPlan = false
                    val accepted = runGeneration.dispatch(runId) {
                        when (event) {
                            AgentEvent.Thinking -> {
                                st.modelCalls.incrementAndGet()
                                st.earlierSearches += st.turnSearches.size
                                st.turnSearches.clear()
                                rawStream = ""
                                _streamingText.value = ""
                            }
                            is AgentEvent.ThinkingDelta -> {
                                if (turnKind == TurnKind.WORK) {
                                    if (!traceStarted) {
                                        sessionCoordinator.startRun(parsedSlash, tr("Preparing…", "جارٍ التحضير…"), runId)
                                        traceStarted = true
                                    }
                                    sessionCoordinator.setPhase(tr("Working on your request…", "جارٍ العمل على طلبك…"), runId)
                                }
                            }
                            is AgentEvent.ToolBadge -> {
                                if (turnKind == TurnKind.WORK) {
                                    if (!traceStarted) {
                                        sessionCoordinator.startRun(parsedSlash, tr("Preparing…", "جارٍ التحضير…"), runId)
                                        traceStarted = true
                                    }
                                    sessionCoordinator.recordToolBadge(event.badge, runId)
                                    if (event.badge.status == ToolBadgeStatus.RUNNING) {
                                        publishStep(
                                            st.runSteps,
                                            event.badge.detail.ifBlank { event.badge.toolName },
                                            StepState.RUNNING,
                                            event.badge,
                                        )
                                        sessionCoordinator.setPhase(
                                            tr("Running ${toolActivityLabel(event.badge.toolName)}…", "جارٍ تشغيل ${toolActivityLabel(event.badge.toolName)}…"),
                                            runId,
                                        )
                                    } else {
                                        updateStepState(
                                            st.runSteps,
                                            when (event.badge.status) {
                                                ToolBadgeStatus.SUCCEEDED -> StepState.SUCCESS
                                                ToolBadgeStatus.BLOCKED -> StepState.WARNING
                                                ToolBadgeStatus.FAILED -> StepState.FAILED
                                                ToolBadgeStatus.CANCELLED -> StepState.CANCELLED
                                                ToolBadgeStatus.DECLINED -> StepState.DECLINED
                                                ToolBadgeStatus.RUNNING -> StepState.RUNNING
                                            },
                                            event.badge,
                                        )
                                    }
                                }
                            }
                            AgentEvent.TextReset -> {
                                st.turnSearches.clear()
                                _liveSearches.value = st.searchCount()
                                rawStream = ""
                                _streamingText.value = ""
                                sessionCoordinator.resetAnswerTurn(runId)
                            }
                            is AgentEvent.TextDelta -> {
                                rawStream += event.text
                                _streamingText.value = com.lamsa.agent.policy.UntrustedDataEnvelope
                                    .sanitizeAssistantOutput(WebSearch.stripMarks(rawStream))
                                if (traceStarted) {
                                    sessionCoordinator.setPhase(tr("Writing reply…", "جارٍ كتابة الرد…"), runId)
                                    sessionCoordinator.appendAnswer(
                                        com.lamsa.agent.policy.UntrustedDataEnvelope.sanitizeAssistantOutput(event.text),
                                        runId,
                                    )
                                }
                            }
                            AgentEvent.DeviceUse -> Unit
                            is AgentEvent.Acting -> publishStep(st.runSteps, event.description)
                            // A sentence before tool calls belongs to the run's trace, not to the answer bubble:
                            // move it there as its own note and keep it with the saved steps.
                            is AgentEvent.Log -> if (event.beforeTools && event.text.isNotBlank()) {
                                val note = com.lamsa.agent.policy.UntrustedDataEnvelope
                                    .sanitizeAssistantOutput(WebSearch.stripMarks(event.text)).trim()
                                rawStream = ""
                                _streamingText.value = ""
                                sessionCoordinator.resetAnswerTurn(runId)
                                if (traceStarted) sessionCoordinator.addNarration(note, runId)
                                synchronized(st.runSteps) {
                                    st.runSteps += StepLog(
                                        id = "note-${System.currentTimeMillis()}-${st.runSteps.size}",
                                        text = note,
                                        state = StepState.SUCCESS,
                                        startedAtMs = System.currentTimeMillis(),
                                        output = note,
                                        toolName = NOTE_STEP,
                                    )
                                }
                            }
                            is AgentEvent.Card -> st.runCards += event.card
                            is AgentEvent.Remembered -> st.remembered += event.memory
                            is AgentEvent.Forgot -> st.forgotten += event.memory
                            is AgentEvent.DeviceTaskDone -> st.learned = event
                            is AgentEvent.Searching -> {
                                st.turnSearches += event.id ?: "#${st.turnSearches.size}"
                                _liveSearches.value = st.searchCount()
                            }
                            is AgentEvent.Sources -> synchronized(st.sources) {
                                for (s in event.sources) st.sources.putIfAbsent(s.url, SourceLink(s.title, s.url))
                            }
                            is AgentEvent.Usage ->
                                Log.i(TAG, "step=${event.step} in=${event.inputTokens} cached=${event.cachedTokens} out=${event.outputTokens} ms=${event.millis}")
                            is AgentEvent.Finished -> {
                                finishing = true
                                if (event.summary.isBlank()) {
                                    st.reply = tr("The model returned no output. Please retry.", "لم يُرجع النموذج أي نص. حاول مرة أخرى.")
                                    st.failureCode = com.lamsa.agent.core.EMPTY_REPLY_CODE
                                    st.outcome = RunOutcome.FAILED
                                } else {
                                    st.reply = com.lamsa.agent.policy.UntrustedDataEnvelope
                                        .sanitizeAssistantOutput(WebSearch.stripMarks(event.summary))
                                    st.outcome = RunOutcome.FINISHED
                                    st.stayInApp = event.stayInApp
                                    persistPlan = startMode == AgentMode.PLAN
                                }
                            }
                            is AgentEvent.Failed -> {
                                finishing = true
                                st.reply = event.message
                                st.failureCode = event.code
                            }
                            AgentEvent.Cancelled -> Unit
                        }
                        overlay.update(event)
                        flagThirdPartyEarly(st.runExecutor, st.conversation, st.flaggedThirdParty)
                    }
                    if (!accepted) return@collect
                    if (persistPlan) {
                        if (!runGeneration.isCurrent(runId)) return@collect
                        PlanPersistence.persistPlan(
                            goal = taskLedger.goal,
                            taskLedger = taskLedger,
                            ledgerStore = ledgerStore,
                            availableTools = st.runExecutor?.specs?.map { it.name }.orEmpty(),
                            persistToDisk = false,
                        )
                    }
                }
                }
            } finally {
                if (observationService != null) {
                    try {
                        withContext(NonCancellable) {
                            val events = synchronized(observationEvents) { observationEvents.toList() }
                            observationService.captureBatch(events)
                            observationService.sessionSummary(message.text)
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "saving observation session failed", error)
                    }
                }
            }
        } catch (e: NoServiceException) {
            finishing = true
            st.reply = msg.noService
        } catch (e: CancellationException) {
            st.cancelled = true
            finishing = true
            val lost = st.serviceLost.get()
            st.reply = if (lost) msg.serviceLost else msg.cancelled
            st.outcome = if (lost) RunOutcome.SERVICE_LOST else RunOutcome.CANCELLED
            overlay.update(if (lost) AgentEvent.Failed(msg.serviceLost) else AgentEvent.Cancelled)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "agent run failed", e)
            finishing = true
            st.reply = msg.error
            overlay.update(AgentEvent.Failed(msg.error))
        }
    }

    private fun hasMcpTools(tools: com.lamsa.agent.core.ConnectorTools?): Boolean =
        tools?.specs?.any { com.lamsa.agent.mcp.McpRegistry.isMcpTool(it.name) } == true

    /**
     * The conversation's third-party flag, written as soon as the run has read text the user did not write (not
     * only at the end): a process death mid-run must still leave the next run history-tainted.
     */
    private fun flagThirdPartyEarly(executor: ToolExecutor?, conversationId: Long?, done: AtomicBoolean) {
        if (conversationId == null || executor?.thirdPartySeen != true || !done.compareAndSet(false, true)) return
        scope.launch {
            try {
                chats.markThirdPartySeen(conversationId)
            } catch (e: Exception) {
                Log.e(TAG, "saving the third-party flag failed", e)
            }
        }
    }

    /** Adds a step line and publishes the list; the run thread and steer() both go through the list's lock. */
    private fun publishStep(
        list: MutableList<StepLog>,
        line: String,
        state: StepState = StepState.RUNNING,
        badge: LiveToolBadgeEvent? = null,
    ) {
        synchronized(list) {
            val links = com.lamsa.agent.core.runEventLinks(badge?.args, line)
            list += StepLog(
                id = badge?.id ?: "step-${System.currentTimeMillis()}-${list.size}",
                text = line,
                state = state,
                startedAtMs = if (state == StepState.RUNNING) System.currentTimeMillis() else null,
                output = badge?.output,
                source = badge?.source,
                toolName = badge?.toolName.orEmpty(),
                domains = com.lamsa.agent.core.runEventDomains(links),
                links = links,
            )
            _liveSteps.value = list.toList()
        }
    }

    private fun updateStepState(
        list: MutableList<StepLog>,
        state: StepState,
        badge: LiveToolBadgeEvent? = null,
    ) {
        synchronized(list) {
            val index = list.indexOfLast { it.state == StepState.RUNNING }
            if (index >= 0) {
                val step = list[index]
                val links = com.lamsa.agent.core.runEventLinks(badge?.args, step.text)
                val fallbackOutput = if (state == StepState.FAILED || state == StepState.WARNING || state == StepState.DECLINED) {
                    badge?.detail?.ifBlank { "Tool failed without an error message." }
                } else {
                    null
                }
                list[index] = step.copy(
                    state = state,
                    endedAtMs = System.currentTimeMillis(),
                    output = when {
                        badge == null -> step.output
                        badge.output.isNotBlank() -> badge.output
                        fallbackOutput != null -> fallbackOutput
                        else -> step.output
                    },
                    source = badge?.source ?: step.source,
                    toolName = badge?.toolName?.ifBlank { step.toolName } ?: step.toolName,
                    domains = com.lamsa.agent.core.runEventDomains(links).ifEmpty { step.domains },
                    links = links.ifEmpty { step.links },
                )
                _liveSteps.value = list.toList()
            }
        }
    }

    /** Stores the run's user message; a conversation gone meanwhile is replaced by a new one, which the run follows. */
    private suspend fun storeUserMessage(conversationId: Long, text: String, attachments: List<Attachment>, thirdParty: Boolean): Long {
        val stored = ConversationStart.storeUserMessage(
            chats, conversationId, Attachment.title(text, attachments, TITLE_CHARS), text, attachments, thirdParty,
        )
        if (stored.movedToNew) {
            Log.w(TAG, "conversation gone; the run continues in a new one")
            _activeConversation.value = stored.conversationId
        }
        return stored.conversationId
    }

    /** One run's state, filled in by [runBody] and read by run()'s end; fields, not locals of the very large body. */
    private class RunState {
        @Volatile var cancelled = false
        @Volatile var conversation: Long? = null
        // The assistant reply stored when the run ends; null stores nothing.
        @Volatile var reply: String? = null
        val runSteps: MutableList<StepLog> = Collections.synchronizedList(ArrayList())
        // Cards shown during this run; they are stored with its reply, in order.
        val runCards: MutableList<CardSpec> = Collections.synchronizedList(ArrayList())
        val serviceLost = AtomicBoolean(false)
        // Web use of this run: searches made and cited sources (first title per URL).
        // Searches are counted by item id; the current turn's are dropped when its model call is retried.
        @Volatile var earlierSearches = 0
        val turnSearches = HashSet<String>()
        fun searchCount() = earlierSearches + turnSearches.size
        val sources = LinkedHashMap<String, SourceLink>()
        val modelCalls = AtomicInteger(0)
        @Volatile var deviceUsed = false
        // How the run ended and finish's stay_in_app; they decide whether the chat comes back (ReturnPolicy).
        @Volatile var outcome = RunOutcome.FAILED
        @Volatile var failureCode: String? = null
        @Volatile var stayInApp = false
        @Volatile var runJob: Job? = null
        @Volatile var watcher: Job? = null
        // The running-task notification, and the conversation's title for it and the result's.
        @Volatile var progress: Job? = null
        @Volatile var runTitle: String? = null
        // Memories the prompt matched (chips above the reply), memories saved, and a device task to keep as a tip.
        @Volatile var usedMemories: List<MemoryRef> = emptyList()
        val remembered: MutableList<MemoryRef> = Collections.synchronizedList(ArrayList())
        val forgotten: MutableList<ForgottenMemory> = Collections.synchronizedList(ArrayList())
        @Volatile var learned: AgentEvent.DeviceTaskDone? = null
        // This run's executor: whether it read third-party text decides the conversation's flag.
        @Volatile var runExecutor: ToolExecutor? = null
        val flaggedThirdParty = AtomicBoolean(false)
        @Volatile var tipsOn = false
        @Volatile var checkpointSession: com.lamsa.agent.coding.WorkspaceCheckpointManager.Session? = null
    }

    private class PreparedRunIO(
        val message: com.lamsa.agent.model.InputItem.UserText,
        val history: List<com.lamsa.agent.model.InputItem>,
        val skills: List<com.lamsa.agent.skills.LoadedSkill>,
        val connectorTools: com.lamsa.agent.core.ConnectorTools?,
        val taskLedger: com.lamsa.agent.core.TaskLedger,
    )

    /** What a run leaves for [endRun]; kept out of run() itself, whose size already trips the verifier on device. */
    private class EndOfRun(
        val overlay: OverlaySession,
        val progress: Job?,
        val conversation: Long?,
        val reply: String?,
        val sources: LinkedHashMap<String, SourceLink>,
        val searches: Int,
        val usedMemories: List<MemoryRef>,
        val remembered: List<MemoryRef>,
        val forgotten: List<ForgottenMemory>,
        val runSteps: List<StepLog>,
        val runCards: List<CardSpec>,
        val thirdPartySeen: Boolean,
        val cancelled: Boolean,
        val source: Source,
        val learned: AgentEvent.DeviceTaskDone?,
        val tipsOn: Boolean,
        val modelCalls: Int,
        val deviceUsed: Boolean,
        val stayInApp: Boolean,
        val outcome: RunOutcome,
        val runTitle: String?,
        val routine: RoutineRun?,
        val serviceLost: Boolean,
        val failureCode: String?,
        val thinkingTrace: String? = null,
        val checkpointId: String? = null,
        val checkpointSummary: String? = null,
        val runId: Long,
    )

    /** The end of a run: touches back, the reply stored, usage and tips recorded, and the user told. */
    private suspend fun endRun(e: EndOfRun, runJob: Job) {
        steering = null
        steps = null
        // Touches come back first, before any storage work.
        e.overlay.releaseTouches()
        endProgress(e.progress)
        val id = e.conversation
        val answer = e.reply?.let(com.lamsa.agent.policy.UntrustedDataEnvelope::sanitizeAssistantOutput)
        // Not on the "Stopped" reply of a Stop that came just after the failure.
        val usageLimit = !e.cancelled && e.failureCode == ModelException.PLAN_USAGE_LIMIT
        if (e.outcome == RunOutcome.FINISHED) liftPlanPause()
        if (id != null && answer != null) {
            try {
                val cited = synchronized(e.sources) { e.sources.values.toList() }
                val extras = ReplyExtras(
                    e.searches, cited, usedMemories = e.usedMemories, remembered = e.remembered, forgotten = e.forgotten,
                    planUsageLimit = usageLimit, thinkingTrace = e.thinkingTrace,
                    checkpointId = e.checkpointId, checkpointSummary = e.checkpointSummary,
                )
                // A run that read third-party text flags the conversation in the same write as its reply.
                chats.addMessage(
                    id, MessageRole.ASSISTANT, answer, e.runSteps, withSources(e.runCards, cited), extras,
                    thirdParty = e.thirdPartySeen,
                )
            } catch (x: Exception) {
                Log.e(TAG, "saving the reply failed", x)
            }
        }
        sessionCoordinator.finishRun(
            e.runId,
            when (e.outcome) {
                RunOutcome.FINISHED -> RunCompletionStatus.SUCCEEDED
                RunOutcome.CANCELLED -> RunCompletionStatus.CANCELLED
                RunOutcome.FAILED, RunOutcome.SERVICE_LOST -> RunCompletionStatus.FAILED
            },
        )
        // Also when no reply was stored (or storing it failed): the next run must start tainted.
        if (id != null && e.thirdPartySeen) {
            try {
                chats.markThirdPartySeen(id)
            } catch (x: Exception) {
                Log.e(TAG, "saving the third-party flag failed", x)
            }
        }
        // Only in runs that keep tips (memory on); the task is finish's summary, never the message.
        e.learned?.let { tip ->
            val task = AppTips.task(tip.summary)
            if (e.tipsOn && answer != null && !e.cancelled && task != null && tip.actions.isNotEmpty()) {
                guarded("app tip") { tips.add(tip.packageName, task, AppTips.steps(tip.actions)) }
            }
        }
        val calls = e.modelCalls
        if (calls > 0) {
            val kind = when {
                e.source == Source.ROUTINE -> RequestKind.ROUTINE
                e.deviceUsed -> RequestKind.DEVICE
                e.searches > 0 -> RequestKind.SEARCH
                else -> RequestKind.CHAT
            }
            guarded("usage log") { usage.record(kind, count = calls) }
        }
        rawStream = ""
        _streamingText.value = ""
        _liveSteps.value = emptyList()
        _liveSearches.value = 0
        // A run from the chat that operated another app brings the chat back, showing the reply.
        val usedDevice = e.deviceUsed && !uiVisible.value
        val shouldReturn = ReturnPolicy.shouldReturn(e.source, usedDevice, e.stayInApp, e.outcome)
        // Finish any open dictation before bringing another activity forward or reading the reply aloud.
        val last = e.overlay.release(if (e.cancelled || shouldReturn) 0 else RESULT_LINGER_MS, runJob)
        if (id != null && answer != null && !e.cancelled && e.source != Source.ROUTINE) {
            guarded("read aloud") {
                if (settings.readAloud.first()) ReadAloud.speak(context, answer, settings.voiceLanguage.first().tag)
            }
        }
        var returned = false
        if (id != null && shouldReturn) {
            val launchedAt = SystemClock.elapsedRealtime()
            guarded("return to chat") {
                MainActivity.open(PhoneUseAccessibilityService.instance ?: context, id)
                returned = true
            }
            // Fallback for a launch the system blocked: the chat never resumed after it, so notify.
            if (returned) {
                val text = answer ?: ReturnPolicy.fallbackText(null)
                scope.launch {
                    var waited = 0L
                    for (check in ReturnPolicy.FALLBACK_CHECKS_MS) {
                        delay(check - waited)
                        waited = check
                        if (!ReturnPolicy.needsFallback(launchedAt, MainActivity.lastResumedAt)) return@launch
                    }
                    notifyResult(id, e.runTitle, text, usageLimit)
                }
            }
        }
        // The whole reply, not the overlay's last line: the notification shows its first line and expands.
        val summary = answer ?: last
        if (e.source == Source.ROUTINE) {
            // Routine results always come as a notification that opens the routine's conversation.
            if (summary != null) notifyRoutineResult(id, e.routine, summary, usageLimit)
            guarded("routine result") { e.routine?.onDone?.invoke(if (e.cancelled) null else answer) }
        } else if (summary != null && !returned && !uiVisible.value && !(e.cancelled && !e.serviceLost)) {
            // Not after the user's own Stop: they know, and a "Stopped" notification is noise.
            notifyResult(id, e.runTitle, summary, usageLimit)
        }
    }

    /** A run on the plan went through, so the limit isn't in the way: automatic requests may go again ([PlanPause]). */
    private suspend fun liftPlanPause() {
        guarded("plan pause") { if (settings.authMode.first() == AuthMode.CHATGPT) settings.setPlanPausedUntil(0) }
    }

    /** Results cards without their own sources show the reply's citations. */
    private fun withSources(cards: List<CardSpec>, cited: List<SourceLink>): List<CardSpec> {
        if (cited.isEmpty()) return cards
        return cards.map { if (it is ResultsCard && it.sources.isEmpty()) it.copy(sources = cited) else it }
    }

    /**
     * The one ChatGPT sign-in of the process: runs, suggestions, proactive checks and widget briefs all refresh
     * through it, so a rotated refresh token is never spent twice.
     */
    private val planAuth by lazy {
        com.lamsa.agent.auth.PlanAuth(com.lamsa.agent.auth.SettingsPlanStore(settings), com.lamsa.agent.auth.PlanTokenClient(http), usageLimitHit = {
            settings.setPlanPausedUntil(PlanPause.until(System.currentTimeMillis()))
        })
    }

    /** The provider and sign-in the settings choose, or null when it has nothing configured (signed out, no key). */
    internal suspend fun resolveBackend(): ModelBackend? = settings.chosenBackend(planAuth)

    /** Whether automatic requests stay off the server for now, after the plan's usage limit. */
    internal suspend fun planPaused(): Boolean =
        PlanPause.holds(settings.authMode.first() == AuthMode.CHATGPT, settings.planPausedUntil.first(), System.currentTimeMillis())

    /** [resolveBackend] for what nobody asked for just now (side-button suggestions, briefs, proactive checks): also null during [planPaused]. */
    internal suspend fun automaticBackend(): ModelBackend? = if (planPaused()) null else resolveBackend()

    /** Ends collection when the device is needed but the accessibility service is off. */
    /** The run's user-facing failure texts, in the app language at the start of the run. */
    private class RunMessages(
        val serviceLost: String = SERVICE_LOST,
        val noService: String = NO_SERVICE,
        val notSignedIn: String = NOT_SIGNED_IN,
        val offline: String = OFFLINE,
        val cancelled: String = CANCELLED,
        val error: String = ERROR,
    )

    /** Whether a network is usable right now: a validated capability on the active network, conservatively true
     * when the connectivity service is missing (desktop JVM tests). */
    private fun networkValidated(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private class NoServiceException : CancellationException("accessibility service not connected")

    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.e(TAG, "cleanup step failed: $what", e)
        }
    }

    private fun toast(message: String) {
        mainHandler.post { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    private fun routineTitle(routine: RoutineRun?): String? = routine?.let { tr("Routine · ${it.title}", "مهمة مجدولة · ${it.title}") }

    /** make_routine: place names from memories or a geocode; Play services decides whether places work at all. */
    private fun routineAccess(): RoutineAccess {
        val system = RoutineSystem.get(context)
        return RoutineAccess(
            places = AndroidPhone.geocoder(http),
            memories = memories,
            permissionFor = { system.missingPermission(it) },
            placesSupported = system.geofences.available(),
        )
    }

    /**
     * The running-task notification while the app is not in front: the latest progress line (the overlay's), the
     * step count and Stop. Throttled ([UpdateThrottle]): never for a quick answer, at most once per
     * [PROGRESS_EVERY_MS], and taken away while the app is in front; the run's end cancels it.
     */
    private fun watchProgress(conversationId: Long, title: String): Job = scope.launch {
        val throttle = UpdateThrottle(SystemClock.elapsedRealtime(), PROGRESS_FIRST_MS, PROGRESS_EVERY_MS)
        val startedAt = System.currentTimeMillis()
        val writing = _streamingText.map { it.isNotEmpty() }.distinctUntilChanged()
        combine(_liveSteps, writing, uiVisible) { steps, typing, visible ->
            if (visible) {
                null
            } else {
                val line = steps.lastOrNull()?.text ?: if (typing) tr("Writing the answer…", "يكتب الرد…") else tr("Thinking…", "يفكر…")
                ProgressLine(line, steps.size)
            }
        }.collectLatest { line ->
            try {
                if (line == null) {
                    Notifier.cancelProgress(context)
                    throttle.cleared()
                    return@collectLatest
                }
                val wait = throttle.waitFor(line, SystemClock.elapsedRealtime()) ?: return@collectLatest
                delay(wait)
                if (Notifier.progress(context, conversationId, title, line.text, line.steps, startedAt)) {
                    throttle.posted(line, SystemClock.elapsedRealtime())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "progress notification failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private data class ProgressLine(val text: String, val steps: Int)

    // Kept out of run(): that method is at the size where more code trips D8 (see RunMessages).

    private fun appendMentionRouting(basePrompt: String, rawText: String): String {
        val hint = com.lamsa.agent.mcp.McpMentionHelper.buildPromptRoutingHint(
            text = rawText,
            servers = connectors?.store?.servers?.value.orEmpty(),
            cachedTools = connectors?.registry?.cachedToolsSnapshot().orEmpty(),
        )
        return if (hint.isEmpty()) basePrompt else basePrompt + "\n" + hint
    }

    /** Stops the running-task notification's updates, then takes it away. */
    private suspend fun endProgress(progress: Job?) {
        progress?.cancelAndJoin()
        guarded("progress notification") { Notifier.cancelProgress(context) }
    }

    private fun notifyResult(conversationId: Long?, title: String?, answer: String, usageLimit: Boolean) {
        guarded("notify") { Notifier.result(context, conversationId, title, answer, quietNow(), planUsageLimit = usageLimit) }
    }

    /** A routine's result has its own id per routine, so it never replaces an ordinary result (or another routine's). */
    private fun notifyRoutineResult(conversationId: Long?, routine: RoutineRun?, answer: String, usageLimit: Boolean) {
        guarded("notify") {
            Notifier.result(
                context, conversationId, routineTitle(routine), answer, quietNow(),
                Notifier.TAG_ROUTINE_RESULT, routine?.routineId?.toInt() ?: conversationId?.toInt() ?: 0,
                planUsageLimit = usageLimit,
            )
        }
    }

    private companion object {
        private const val CONNECTOR_WAIT_MS = 6_000L

        const val TAG = "PhoneUse"
        const val PROGRESS_FIRST_MS = 2_500L
        const val PROGRESS_EVERY_MS = 1_000L
        const val RESULT_LINGER_MS = 2000L
        const val TITLE_CHARS = 30
        const val TIPS_PER_APP = 3
        val SERVICE_LOST: String get() = tr("Accessibility service was turned off", "تم إيقاف خدمة تسهيل الاستخدام")
        val NO_SERVICE: String get() = tr("Please turn on the accessibility service", "فعّل خدمة تسهيل الاستخدام")
        val NOT_SIGNED_IN: String get() = tr("Sign in or add an API key in Settings", "سجّل الدخول أو أضف مفتاح API من الإعدادات")
        val OFFLINE: String get() = tr(
"No internet connection. Check Wi-Fi or mobile data and try again",
"لا يوجد اتصال بالإنترنت. تحقّق من Wi-Fi أو بيانات الهاتف ثم أعد المحاولة",
        )
        val CANCELLED: String get() = tr("Stopped")
        val ERROR: String get() = tr("Something went wrong")
    }
}
