package com.lamsa.agent.ui

import com.lamsa.agent.understand.UnderstandScheduler
import com.lamsa.agent.understand.UnderstandText
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.chat.ProjectEditorDialog
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.ModelProviders
import com.lamsa.agent.app.ReasoningEffort
import com.lamsa.agent.app.SettingsStore
import com.lamsa.agent.app.ThemeMode
import com.lamsa.agent.ui.chat.ChatPaneLayout
import com.lamsa.agent.ui.chat.ChatPaneState
import com.lamsa.agent.ui.cards.CardStateStore
import com.lamsa.agent.ui.cards.CardUiState
import com.lamsa.agent.ui.cards.LocalCardStates
import androidx.compose.runtime.CompositionLocalProvider
import com.lamsa.agent.ui.chat.ChatScreen
import com.lamsa.agent.ui.chat.ChatViewModel
import com.lamsa.agent.ui.chat.ConversationDraft
import com.lamsa.agent.ui.chat.ConversationDrafts
import com.lamsa.agent.ui.chat.appendSpeech
import com.lamsa.agent.ui.chat.rememberAttachActions
import com.lamsa.agent.ui.chat.rememberConversationDraft
import com.lamsa.agent.ui.chat.DrawerContent
import com.lamsa.agent.ui.skills.SkillsScreen
import com.lamsa.agent.ui.chat.ModelChoices
import com.lamsa.agent.ui.chat.ModelSheet
import com.lamsa.agent.ui.chat.asChatRunner
import com.lamsa.agent.ui.settings.AccountInfo
import com.lamsa.agent.ui.coding.ArtifactsScreen
import com.lamsa.agent.ui.coding.AuditLogScreen
import com.lamsa.agent.ui.coding.DiffReviewScreen
import com.lamsa.agent.ui.coding.TaskQueueScreen
import com.lamsa.agent.ui.coding.TerminalScreen
import com.lamsa.agent.ui.coding.WorkspaceScreen
import com.lamsa.agent.ui.settings.SettingsScreen
import com.lamsa.agent.ui.connectors.ConnectorsScreen
import com.lamsa.agent.ui.settings.MemorySettings
import com.lamsa.agent.ui.memory.MemoryScreen
import com.lamsa.agent.memory.Confidence
import com.lamsa.agent.memory.Memory
import com.lamsa.agent.memory.MemoryKind
import com.lamsa.agent.notify.AppScreen
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.lamsa.agent.core.Personalization
import com.lamsa.agent.ui.digest.DigestScreen
import com.lamsa.agent.ui.usage.UsageScreen
import com.lamsa.agent.ui.cards.rememberCardActionRunner
import com.lamsa.agent.ui.fold.FlexScreen
import com.lamsa.agent.ui.fold.FoldLayoutPolicy
import com.lamsa.agent.ui.fold.FoldMode
import com.lamsa.agent.ui.fold.ResultPane
import com.lamsa.agent.ui.fold.rememberMultiWindow
import com.lamsa.agent.ui.fold.rememberPosture
import com.lamsa.agent.ui.routines.RoutinesScreen
import com.lamsa.agent.proactive.ProactiveSystem
import com.lamsa.agent.ui.home.runNudgeAction
import com.lamsa.agent.ui.settings.NudgeSettingsScreen
import com.lamsa.agent.ui.theme.PhoneUseTheme
import com.lamsa.agent.ui.theme.isDark
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.widget.WidgetLinks
import com.lamsa.agent.widget.WidgetPrompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.lamsa.agent.i18n.Lang

private enum class Screen { CHAT, SKILLS, SETTINGS, USAGE, MEMORY, CONNECTORS, DIGEST, ROUTINES, NUDGES, WORKSPACE, TERMINAL, DIFF_REVIEW, TASK_QUEUE, ARTIFACTS, AUDIT_LOG }

/** Width from which the conversation list stays on screen (unfolded Fold, tablets). */
private val WIDE = FoldLayoutPolicy.WIDE_DP.dp

/** The conversation list as a rail (two-pane, and very wide screens beside the result pane). */
private val LIST_RAIL = 300.dp

class MainActivity : ComponentActivity() {
    /** Bumped on every resume so screens re-read state changed in system settings. */
    private var resumeTick by mutableIntStateOf(0)

    /** A conversation to show, from [open]'s intent; cleared once the chat has switched to it. */
    private var openRequest by mutableStateOf<OpenRequest?>(null)

    /** A screen a notification opens (usage, today, …); cleared once shown. */
    private var screenRequest by mutableStateOf<AppScreen?>(null)

    /** A nudge notification tapped: its id and button index (ProactiveSystem.OPEN_HOME for the body). */
    private var nudgeRequest by mutableStateOf<Pair<String, Int>?>(null)

    /** A home-screen widget's prompt (ask bar, quick action), verified; cleared once the chat started it. */
    private var promptRequest by mutableStateOf<WidgetPrompt?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest = conversationOf(intent)
        if (savedInstanceState == null) nudgeRequest = nudgeOf(intent)
        if (savedInstanceState == null) screenRequest = screenOf(intent)
        if (savedInstanceState == null) promptRequest = WidgetLinks.promptOf(this, intent) ?: sharedLinkPromptOf(intent)
        com.lamsa.agent.entry.AppShortcuts.push(this)
        com.lamsa.agent.entry.QuickButtonService.ensureStarted(this)
        setContent {
            val loaded by AppGraph.themeMode.collectAsState()
            val fontSizeLoaded by AppGraph.fontSize.collectAsState()
            var splashDone by remember { mutableStateOf(false) }
            val theme = loaded
            val dark = if (theme != null) isDark(theme) else isSystemInDarkTheme()
            val fontSize = fontSizeLoaded ?: com.lamsa.agent.app.FontSize.DEFAULT
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                if (theme != null) {
                    PhoneUseTheme(dark, fontSize.scale) {
                        // The whole UI follows the in-app language (Arabic is right-to-left); screens that show code,
                        // terminals or artifacts force Ltr locally and keep doing so.
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (Lang.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
                        ) {
                            // Card state by card, above every layout: a card keeps its selection when it moves between
                            // the chat, the unfolded result pane and flex mode.
                            AppRoot(theme, resumeTick, openRequest, nudgeRequest, { nudgeRequest = null }, screenRequest, { screenRequest = null }, promptRequest, { promptRequest = null }) { openRequest = null }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = !splashDone || theme == null,
                    exit = fadeOut(tween(420)) + scaleOut(targetScale = 1.04f, animationSpec = tween(420)),
                ) {
                    LamsaSplashScreen(
                        dark = dark,
                        onAnimationComplete = { splashDone = true },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        conversationOf(intent)?.let { openRequest = it }
        nudgeOf(intent)?.let { nudgeRequest = it }
        screenOf(intent)?.let { screenRequest = it }
        (WidgetLinks.promptOf(this, intent) ?: sharedLinkPromptOf(intent))?.let { promptRequest = it }
    }

    /** A browser's Share action is an explicit request to inspect the shared page. */
    private fun sharedLinkPromptOf(intent: Intent?): WidgetPrompt? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (sharedText.isBlank()) return null
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val payload = buildString {
            appendLine("Analyze the page or media link I explicitly shared from another app.")
            appendLine("Find a playable audio/video stream when a public, non-DRM source is available.")
            appendLine("Do not bypass DRM, authentication, private sessions, or paywalls; explain any access limitation.")
            if (subject.isNotBlank()) appendLine("Shared title: ${subject.take(300)}")
            appendLine("Shared content:")
            append(sharedText.take(8_000))
        }
        return WidgetPrompt(text = payload, typed = true)
    }

    override fun onStart() {
        super.onStart()
        AppGraph.uiVisible.value = true
    }

    override fun onResume() {
        super.onResume()
        lastResumedAt = SystemClock.elapsedRealtime()
        resumeTick++
    }

    override fun onStop() {
        AppGraph.uiVisible.value = false
        super.onStop()
    }

    // MainActivity is exported (the launcher); extras count only with our own signature (LaunchToken).
    private fun conversationOf(intent: Intent?): OpenRequest? {
        val id = intent?.getLongExtra(EXTRA_CONVERSATION, -1L)?.takeIf { it >= 0 } ?: return null
        if (!LaunchToken.of(this).verify(LaunchToken.conversation(id), intent.getStringExtra(LaunchToken.EXTRA))) return null
        return OpenRequest(id, intent.getBooleanExtra(EXTRA_REVEAL, false))
    }

    private fun screenOf(intent: Intent?): AppScreen? {
        val name = intent?.getStringExtra(EXTRA_SCREEN) ?: return null
        if (!LaunchToken.of(this).verify(LaunchToken.screen(name), intent.getStringExtra(LaunchToken.EXTRA))) return null
        return AppScreen.entries.firstOrNull { it.name == name }
    }

    private fun nudgeOf(intent: Intent?): Pair<String, Int>? {
        val id = intent?.getStringExtra(ProactiveSystem.EXTRA_NUDGE) ?: return null
        val action = intent.getIntExtra(ProactiveSystem.EXTRA_NUDGE_ACTION, ProactiveSystem.OPEN_HOME)
        if (!LaunchToken.of(this).verify(LaunchToken.nudge(id, action), intent.getStringExtra(LaunchToken.EXTRA))) return null
        return id to action
    }

    companion object {
        const val EXTRA_CONVERSATION = "com.lamsa.agent.extra.CONVERSATION"
        private const val EXTRA_REVEAL = "com.lamsa.agent.extra.REVEAL"
        private const val EXTRA_SCREEN = "com.lamsa.agent.extra.SCREEN"

        /** elapsedRealtime of the last onResume; the return-to-chat fallback checks it. */
        @Volatile
        var lastResumedAt: Long = 0L
            private set

        /**
         * Brings the chat to the front showing [conversationId] (after a run that operated another app).
         * Callable from the accessibility service or the application context.
         */
        fun open(context: Context, conversationId: Long) {
            context.startActivity(openIntent(context, conversationId))
        }

        /**
         * The intent [open] starts; also used by the result notification's tap. Its data URI is the
         * conversation's own, so two notifications' PendingIntents never merge; the token signs the id.
         * [reveal]: scroll to the start of the newest answer (a result notification), not to its end.
         */
        fun openIntent(context: Context, conversationId: Long, reveal: Boolean = false): Intent =
            Intent(context, MainActivity::class.java)
                .setData(Uri.parse(LaunchTargets.uri(LaunchTargets.Kind.CONVERSATION, conversationId.toString())))
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                .putExtra(EXTRA_CONVERSATION, conversationId)
                .putExtra(EXTRA_REVEAL, reveal)
                .putExtra(LaunchToken.EXTRA, LaunchToken.of(context).sign(LaunchToken.conversation(conversationId)))

        /** Opens the app on [screen] (a notification's tap); signed like a conversation, since the activity is exported. */
        fun screenIntent(context: Context, screen: AppScreen): Intent =
            Intent(context, MainActivity::class.java)
                .setData(Uri.parse(LaunchTargets.uri(LaunchTargets.Kind.SCREEN, screen.name.lowercase())))
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                .putExtra(EXTRA_SCREEN, screen.name)
                .putExtra(LaunchToken.EXTRA, LaunchToken.of(context).sign(LaunchToken.screen(screen.name)))
    }
}

/** A conversation to open; [reveal] shows the start of its newest answer. */
private data class OpenRequest(val id: Long, val reveal: Boolean)

internal suspend fun loadAccount(settings: SettingsStore): AccountInfo {
    val plan = com.lamsa.agent.auth.SettingsPlanStore(settings).load()
    val mode = settings.authMode.first()
    return AccountInfo(
        mode = mode,
        chatGptSignedIn = plan != null,
        email = plan?.email,
        hasApiKey = settings.providerKey(mode).first().isNotBlank(),
        planEnabled = plan?.canUsePlan == true,
        compatibleBaseUrl = settings.compatibleBaseUrl.first(),
        hasModel = settings.model.first().isNotBlank(),
    )
}

@Composable
private fun AppRoot(
    theme: ThemeMode,
    resumeTick: Int,
    openRequest: OpenRequest?,
    nudgeRequest: Pair<String, Int>?,
    onNudgeHandled: () -> Unit,
    screenRequest: AppScreen?,
    onScreenHandled: () -> Unit,
    promptRequest: WidgetPrompt?,
    onPromptHandled: () -> Unit,
    onOpenHandled: () -> Unit,
) {
    val c = pu
    val settings = AppGraph.settings
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Memory actions from the UI: a failure (disk full, locked DB) shows a toast instead of crashing the app.
    fun memoryAction(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.lamsa.agent.memory.SecretInMemoryException) {
                // A password, card or ID number: say why it was not kept.
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, tr("Couldn't change the memory"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    val vm = remember {
        // What the user types to start a conversation is the only source of the repeated-ask nudge.
        ChatViewModel(
            AppGraph.chats, AppGraph.runner.asChatRunner(), scope,
            onTypedAsk = { text, id -> ProactiveSystem.get(context).typed(text, id) },
            onDraftMoved = ConversationDrafts::move,
            onDeleted = {
                ConversationDrafts.forget(it)
                ProactiveSystem.get(context).conversationsGone(it)
            },
        )
    }

    // Keep the open conversation across activity recreation.
    // Also a new chat being followed (sent, not yet created), so its run stays stoppable from here.
    var savedCurrent by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedFollowing by rememberSaveable { mutableStateOf(false) }
    var savedStale by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedMoveDraft by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm) {
        val restore = savedCurrent
        if (restore != null) vm.select(restore) else if (savedFollowing) vm.resumeFollowing(savedStale, savedMoveDraft)
        launch {
            vm.followingNew.collect {
                savedFollowing = it
                savedStale = vm.followStale
                savedMoveDraft = vm.moveDraftOnFollow
            }
        }
        vm.current.collect {
            savedCurrent = it
            AppGraph.shownConversation = it
        }
    }

    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    val screenStateHolder = rememberSaveableStateHolder()
    val drawerStateHolder = rememberSaveableStateHolder()
    var selectedProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    // WP-7 sidebar projects: "+ New Project" dialog state and the SAF folder pickers.
    var showNewProject by remember { mutableStateOf(false) }
    var editingProject by remember { mutableStateOf<com.lamsa.agent.workspace.SidebarProject?>(null) }
    var projectsRefreshKey by remember { mutableIntStateOf(0) }
    var pendingSafProjectName by remember { mutableStateOf("") }
    var pendingSafProjectInstructions by remember { mutableStateOf("") }
    var pendingSafProjectColor by remember { mutableStateOf(com.lamsa.agent.workspace.ProjectRegistry.DEFAULT_COLOR_HEX) }
    fun takeTreePermission(uri: android.net.Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }
    val newProjectFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: android.net.Uri? ->
        if (uri != null) {
            takeTreePermission(uri)
            val existing = editingProject
            if (existing != null) {
                AppGraph.projectRegistry.updateProject(
                    id = existing.id,
                    name = pendingSafProjectName.ifBlank { existing.name },
                    kind = com.lamsa.agent.workspace.ProjectRegistry.KIND_SAF,
                    path = uri.toString(),
                    customInstructions = pendingSafProjectInstructions,
                    colorHex = pendingSafProjectColor,
                )
            } else {
                AppGraph.projectRegistry.createProject(
                    name = pendingSafProjectName.ifBlank { "Project" },
                    kind = com.lamsa.agent.workspace.ProjectRegistry.KIND_SAF,
                    path = uri.toString(),
                    customInstructions = pendingSafProjectInstructions,
                    colorHex = pendingSafProjectColor,
                )
            }
            pendingSafProjectName = ""
            pendingSafProjectInstructions = ""
            editingProject = null
            showNewProject = false
            projectsRefreshKey++
        }
    }
    val workspaceFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: android.net.Uri? ->
        if (uri != null) {
            takeTreePermission(uri)
            runCatching {
                val convId = AppGraph.shownConversation ?: 0L
                AppGraph.chatBindings.bindFolder(convId, uri)
            }
        }
    }
    // Where the memory screen was opened from (the chat's memory chips or settings); back returns there.
    var memoryFrom by rememberSaveable { mutableStateOf(Screen.SETTINGS) }
    // Where the digest was opened from (settings or the home tile); back returns there.
    var digestFrom by rememberSaveable { mutableStateOf(Screen.SETTINGS) }
    var connectorsFrom by rememberSaveable { mutableStateOf(Screen.SETTINGS) }
    fun openDigest(from: Screen) {
        digestFrom = from
        screen = Screen.DIGEST
    }
    fun openMemory(from: Screen) {
        memoryFrom = from
        screen = Screen.MEMORY
    }
    // Coming back after a run that operated another app: show that conversation.
    // The chat pane's scroll state; a result notification asks it to show the answer's start.
    val chatPaneState = remember(vm) { ChatPaneState() }
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        vm.select(request.id)
        if (request.reveal) chatPaneState.reveal = request.id
        screen = Screen.CHAT
        onOpenHandled()
    }
    // A notification's own screen: usage alerts open Usage, the daily summary Today (the home screen), and so on.
    LaunchedEffect(screenRequest) {
        val target = screenRequest ?: return@LaunchedEffect
        onScreenHandled()
        when (target) {
            AppScreen.HOME -> {
                vm.newChat()
                screen = Screen.CHAT
            }
            AppScreen.DIGEST -> openDigest(Screen.CHAT)
            AppScreen.ROUTINES -> screen = Screen.ROUTINES
        }
    }
    // A nudge notification: its body shows the home screen (where its card is), a button does what the card's would.
    LaunchedEffect(nudgeRequest) {
        val (id, index) = nudgeRequest ?: return@LaunchedEffect
        onNudgeHandled()
        screen = Screen.CHAT
        val action = ProactiveSystem.get(context).log.get(id)?.nudge?.actions?.getOrNull(index)
        if (action == null) {
            // The body was tapped: the user looked, which counts as opened (not toward the back-off).
            ProactiveSystem.get(context).opened(id)
            vm.newChat()
        } else {
            runNudgeAction(context, id, action) { vm.startCardPrompt(it) }
        }
    }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<com.lamsa.agent.app.UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        val info = com.lamsa.agent.app.UpdateChecker.checkForUpdate(context)
        if (info != null && info.tagName != com.lamsa.agent.app.UpdateChecker.skippedVersion(context)) {
            availableUpdate = info
        }
    }
    var accountVersion by remember { mutableIntStateOf(0) }
    val connectorServers by AppGraph.connectors.store.servers.collectAsState()
    val connectorGoogle by AppGraph.connectors.store.google.collectAsState()
    LaunchedEffect(Unit) {
        try {
            AppGraph.connectors.store.load()
        } catch (e: Exception) {
            android.util.Log.w("PhoneUse", "loading connectors failed", e)
        }
    }
    val connectorsSummary = (listOfNotNull("Google".takeIf { connectorGoogle?.connected == true }) + connectorServers.filter { it.enabled }.map { it.name })
        .takeIf { it.isNotEmpty() }?.joinToString(" · ", postfix = tr(" connected")).orEmpty()

    val model by settings.model.collectAsState(SettingsStore.DEFAULT_MODEL)
    val modelAuto by settings.modelAuto.collectAsState(true)
    val fast by settings.fastMode.collectAsState(SettingsStore.DEFAULT_FAST_MODE)
    val effort by settings.reasoningEffort.collectAsState(ReasoningEffort.MEDIUM)
    val authMode by settings.authMode.collectAsState(null)
    // The chosen provider's presets and, with its key, the models its own endpoint lists.
    val modelChoices by produceState(ModelChoices(), authMode, accountVersion) {
        val mode = authMode ?: return@produceState
        val base = ModelChoices(
            presets = ModelProviders.presets(mode), defaultModel = ModelProviders.defaultModel(mode),
            fastSupported = ModelProviders.supportsFast(mode),
            autoSupported = mode != com.lamsa.agent.app.AuthMode.COMPATIBLE,
        )
        value = base
        // The plan sign-in lists the account's own models.
        val key = if (mode == com.lamsa.agent.app.AuthMode.CHATGPT) {
            val plan = com.lamsa.agent.auth.SettingsPlanStore(settings).load() ?: return@produceState
            value = value.copy(planUsage = plan.canUsePlan)
            try {
                com.lamsa.agent.auth.PlanAuth(com.lamsa.agent.auth.SettingsPlanStore(settings), com.lamsa.agent.auth.PlanTokenClient(AppGraph.http))
                    .headers().getValue("Authorization").removePrefix("Bearer ")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                plan.accessToken
            }
        } else {
            settings.providerKey(mode).first()
        }
        // A compatible server is reached by its address; a local one may take no key.
        val baseUrl = if (mode == com.lamsa.agent.app.AuthMode.COMPATIBLE) settings.compatibleBaseUrl.first() else ""
        if (if (mode == com.lamsa.agent.app.AuthMode.COMPATIBLE) baseUrl.isBlank() else key.isBlank()) return@produceState
        val shown = value
        value = try {
            val listed = ModelProviders.listModels(mode, key, AppGraph.http, baseUrl)
            // A newer model of the default's family becomes the default, unless one was picked.
            settings.rememberListedModels(mode, listed)
            shown.copy(listed = listed, defaultModel = ModelProviders.upgrades(mode, listed).first ?: shown.defaultModel)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            shown.copy(listError = tr("Couldn't load the model list: ") + (e.message ?: e.javaClass.simpleName).take(120))
        }
    }
    val webSearch by settings.webSearch.collectAsState(true)
    val memoryOn by settings.memoryEnabled.collectAsState(true)
    val autoRemember by settings.autoRemember.collectAsState(true)
    val personalization by settings.personalization.collectAsState(Personalization())
    val memories by remember { AppGraph.memories.observe() }.collectAsState(null)
    val memoryIds = remember(memories) { memories?.mapTo(HashSet()) { it.id } }
    val memoryTexts = remember(memories) { memories?.mapTo(HashSet()) { it.text } }
    val unfoldedLayout by settings.unfoldedLayout.collectAsState(com.lamsa.agent.app.UnfoldedLayout.SIDE_BY_SIDE)
    val account by produceState(AccountInfo(), accountVersion, resumeTick, authMode) {
        // Off the main thread: reading the sign-in decrypts with the Keystore.
        value = runCatching { withContext(Dispatchers.Default) { loadAccount(settings) } }.getOrDefault(value)
    }
    val conversations by vm.conversations.collectAsState()
    val current by vm.current.collectAsState()
    // Inputs of the fold layouts (FoldLayoutPolicy).
    val messages by vm.messages.collectAsState()
    val runningHere by vm.runningHere.collectAsState()
    val asking by vm.cardHere.collectAsState()
    val liveSteps by vm.liveSteps.collectAsState()
    val resultCard = remember(messages) { FoldLayoutPolicy.resultCard(messages) }
    val streaming by vm.streamingText.collectAsState()
    // Card states belong to the conversation on screen (a new store per conversation, remembered, so a discarded
    // composition changes nothing); every layout below shares it, so a card keeps its state across them.
    val cardStates = remember(current) { CardStateStore { CardUiState() } }
    CompositionLocalProvider(LocalCardStates provides cardStates) {
    // Scroll position and attach sheet of the chat (chatPaneState above), kept while flex mode shows no chat.
    val posture = rememberPosture()
    val multiWindow = rememberMultiWindow()
    val onResultAction = rememberCardActionRunner { text ->
        if (!vm.sendCardPrompt(text)) Toast.makeText(context, tr("You can do that when the current task finishes"), Toast.LENGTH_SHORT).show()
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !settings.notificationsAsked.first()) {
            settings.markNotificationsAsked()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Notification analysis is on by default; the first time notification access is on, say what it sends.
    var understandNotice by remember { mutableStateOf(false) }
    LaunchedEffect(resumeTick) {
        understandNotice = UnderstandText.showNotice(com.lamsa.agent.phone.PhoneUseNotificationListener.enabled(context), settings.understandNoticeShown.first())
    }
    if (understandNotice) {
        val done = { off: Boolean ->
            understandNotice = false
            scope.launch {
                settings.markUnderstandNoticeShown()
                if (off) UnderstandScheduler.setEnabled(context, false)
            }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { done(false) },
            containerColor = pu.surface,
            title = { androidx.compose.material3.Text(UnderstandText.NOTICE_TITLE, color = pu.text) },
            text = { androidx.compose.material3.Text(UnderstandText.subtitle(authMode ?: com.lamsa.agent.app.AuthMode.CHATGPT), color = pu.text2) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { done(false) }) { androidx.compose.material3.Text(UnderstandText.KEEP, color = pu.text) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { done(true) }) { androidx.compose.material3.Text(UnderstandText.TURN_OFF, color = pu.textSub) } },
        )
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    BackHandler(enabled = screen == Screen.SETTINGS) { screen = Screen.CHAT }
    BackHandler(enabled = screen == Screen.USAGE) { screen = Screen.SETTINGS }
    BackHandler(enabled = screen == Screen.MEMORY) { screen = memoryFrom }
    BackHandler(enabled = screen == Screen.CONNECTORS) { screen = connectorsFrom }
    BackHandler(enabled = screen == Screen.DIGEST) { screen = digestFrom }
    BackHandler(enabled = screen == Screen.ROUTINES) { screen = Screen.CHAT }
    BackHandler(enabled = screen == Screen.NUDGES) { screen = Screen.SETTINGS }
    val routineList by remember { com.lamsa.agent.routine.RoutineSystem.get(context).store.routines }.collectAsState()

    val draftState = rememberConversationDraft(current)
    // A home-screen widget's prompt: started like text from the composer (typed) or a card button (chips, tiles),
    // so every confirmation still applies. While a run is going it waits in the composer instead.
    LaunchedEffect(promptRequest) {
        val p = promptRequest ?: return@LaunchedEffect
        onPromptHandled()
        screen = Screen.CHAT
        val started = when {
            !p.typed -> vm.startCardPrompt(p.text)
            p.conversationId != null -> {
                vm.select(p.conversationId)
                vm.send(p.text)
            }
            else -> vm.startTyped(p.text)
        }
        if (!started) {
            if (p.typed) ConversationDrafts.state(vm.current.value).value = TextFieldValue(p.text)
            Toast.makeText(context, tr("You can do that when the current task finishes"), Toast.LENGTH_SHORT).show()
        }
    }
    // The picker and import scope survive even when a fold layout temporarily has no chat pane.
    val attach = rememberAttachActions(vm, chatPaneState)
    val chatPane = remember(vm, attach) {
        movableContentOf { showMenu: Boolean, modifier: Modifier, layout: ChatPaneLayout, composer: Pair<Long?, ConversationDraft> ->
            val (owner, ownerDraft) = composer
            ChatScreen(
                vm = vm,
                current = owner,
                attach = attach,
                model = model,
                fast = fast && authMode?.let { ModelProviders.supportsFast(it) } == true,
                showMenuButton = showMenu,
                onMenu = { scope.launch { drawerState.open() } },
                onModelChip = { sheetOpen = true },
                input = ownerDraft.value,
                onInput = { ownerDraft.value = it },
                onAppendSpeech = { ownerDraft.value = ownerDraft.value.appendSpeech(it) },
                modifier = modifier,
                memoryIds = memoryIds,
                onForgetMemory = { memoryId -> memoryAction { AppGraph.memories.delete(memoryId) } },
                memoryTexts = memoryTexts,
                onRestoreMemory = { forgotten ->
                    memoryAction {
                        AppGraph.memories.restore(
                            Memory(
                                id = forgotten.id,
                                text = forgotten.text,
                                kind = runCatching { MemoryKind.valueOf(forgotten.kind) }.getOrDefault(MemoryKind.ME),
                                confidence = runCatching { Confidence.valueOf(forgotten.confidence) }.getOrDefault(Confidence.SURE),
                                conversationId = forgotten.conversationId,
                                origin = forgotten.origin,
                                date = forgotten.date,
                                due = forgotten.due,
                                createdAt = 0L,
                                updatedAt = 0L,
                            ),
                        )
                    }
                },
                onOpenMemory = { openMemory(Screen.CHAT) },
                layout = layout,
                paneState = chatPaneState,
                onOpenDigest = { openDigest(Screen.CHAT) },
                onOpenConnectors = {
                    connectorsFrom = Screen.SETTINGS
                    screen = Screen.CONNECTORS
                },
                onOpenProjectSheet = {
                    editingProject = null
                    showNewProject = true
                },
            )
        }
    }

    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg)) {
        val wide = maxWidth >= WIDE
        val chatColumn = FoldLayoutPolicy.chatColumnDp(maxWidth.value.toInt()).dp
        val fold = FoldLayoutPolicy.decide(
            widthDp = maxWidth.value.toInt(),
            posture = posture,
            multiWindow = multiWindow,
            hasCard = resultCard != null && unfoldedLayout == com.lamsa.agent.app.UnfoldedLayout.SIDE_BY_SIDE,
            runningHere = runningHere,
            asking = asking != null,
        )
        // The list is in the drawer on the phone layout, the progress layout and the result pane without a rail.
        val hasDrawer = when (fold.mode) {
            FoldMode.PHONE, FoldMode.SPLIT_PROGRESS -> true
            FoldMode.RESULT_PANE -> !fold.listRail
            FoldMode.TWO_PANE, FoldMode.FLEX -> false
        }
        // Back closes the drawer only where the drawer exists; unfolding with it open just closes it.
        BackHandler(enabled = screen == Screen.CHAT && hasDrawer && drawerState.isOpen) { scope.launch { drawerState.close() } }
        LaunchedEffect(hasDrawer) {
            if (!hasDrawer && drawerState.isOpen) drawerState.snapTo(DrawerValue.Closed)
        }


    if (showNewProject) {
        ProjectEditorDialog(
            editing = editingProject,
            onPickSafFolder = { draftName, draftInstructions, draftColor ->
                pendingSafProjectName = draftName
                pendingSafProjectInstructions = draftInstructions
                pendingSafProjectColor = draftColor
                newProjectFolderPicker.launch(null)
            },
            onSave = { cleanName, rawPath, instructions, colorHex ->
                val resolvedPath = rawPath.ifBlank {
                    java.io.File(context.filesDir, "workspaces/proj_${cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "default" }}").also { it.mkdirs() }.absolutePath
                }
                val existing = editingProject
                runCatching {
                    if (existing != null) {
                        val kind = if (resolvedPath.startsWith("content://")) com.lamsa.agent.workspace.ProjectRegistry.KIND_SAF else com.lamsa.agent.workspace.ProjectRegistry.KIND_POSIX
                        AppGraph.projectRegistry.updateProject(
                            id = existing.id,
                            name = cleanName,
                            kind = kind,
                            path = resolvedPath,
                            customInstructions = instructions,
                            colorHex = colorHex,
                        )
                    } else {
                        val created = AppGraph.projectRegistry.createProject(
                            name = cleanName,
                            kind = com.lamsa.agent.workspace.ProjectRegistry.KIND_POSIX,
                            path = resolvedPath,
                            customInstructions = instructions,
                            colorHex = colorHex,
                        )
                        val convId = AppGraph.shownConversation
                        if (convId != null && convId != 0L) {
                            AppGraph.chatBindings.bindPosix(convId, resolvedPath)
                            vm.setProject(convId, created.id)
                        }
                    }
                }
                editingProject = null
                showNewProject = false
                projectsRefreshKey++
            },
            onDismiss = {
                editingProject = null
                showNewProject = false
            },
        )
    }

        @Composable
        fun drawer(modifier: Modifier) = drawerStateHolder.SaveableStateProvider("drawer") {
            DrawerContent(
                conversations = conversations,
                current = current,
                accountLine = account.summary,
                theme = theme,
                onSetTheme = { mode -> scope.launch { settings.setThemeMode(mode) } },
                onNewChat = {
                    vm.newChat()
                    scope.launch { drawerState.close() }
                },
                onSelect = {
                    vm.select(it)
                    scope.launch { drawerState.close() }
                },
                onDelete = { vm.delete(it) },
                onSettings = {
                    screen = Screen.SETTINGS
                    scope.launch { drawerState.close() }
                },
                onSkills = {
                    screen = Screen.SKILLS
                    scope.launch { drawerState.close() }
                },
                onConnectors = {
                    connectorsFrom = Screen.CHAT
                    screen = Screen.CONNECTORS
                    scope.launch { drawerState.close() }
                },
                modifier = modifier,
                isOpen = drawerState.isOpen,
                onQuickPrompt = { text ->
                    if (!vm.send(text)) Toast.makeText(context, tr("You can do that when the current task finishes"), Toast.LENGTH_SHORT).show()
                    scope.launch { drawerState.close() }
                },
                onRoutines = {
                    screen = Screen.ROUTINES
                    scope.launch { drawerState.close() }
                },
                routinesOn = routineList.count { it.enabled },
                onWorkspace = {
                    screen = Screen.WORKSPACE
                    scope.launch { drawerState.close() }
                },
                onNewProject = {
                    editingProject = null
                    showNewProject = true
                },
                onOpenProject = {
                    screen = Screen.WORKSPACE
                    scope.launch { drawerState.close() }
                },
                onEditProject = { proj ->
                    editingProject = proj
                    showNewProject = true
                },
                onStartChatInProject = { proj ->
                    scope.launch {
                        val newId = AppGraph.chats.createConversation(proj.name)
                        AppGraph.chats.setProject(newId, proj.id)
                        if (proj.path.isNotBlank()) {
                            if (proj.kind == com.lamsa.agent.workspace.ProjectRegistry.KIND_POSIX) {
                                AppGraph.chatBindings.bindPosix(newId, proj.path)
                            } else {
                                runCatching { AppGraph.chatBindings.bindFolder(newId, android.net.Uri.parse(proj.path)) }
                            }
                        }
                        vm.select(newId)
                        drawerState.close()
                    }
                },
                onPickWorkspaceFolder = { workspaceFolderPicker.launch(null) },
                onRenameChat = { id, title -> vm.rename(id, title) },
                onPinChat = { id, pinned -> vm.setPinned(id, pinned) },
                onCustomizeChat = { id, cardHex, badgeHex -> vm.setCustomization(id, cardHex, badgeHex) },
                onAssignChatProject = { id, projId -> vm.setProject(id, projId) },
                projectsRefreshKey = projectsRefreshKey,
            )
        }

        @Composable
        fun settingsPane(modifier: Modifier) = screenStateHolder.SaveableStateProvider("settings") {
            SettingsScreen(
                settings = settings,
                http = AppGraph.http,
                account = account,
                model = model,
                fast = fast,
                effort = effort,
                theme = theme,
                resumeTick = resumeTick,
                webSearch = webSearch,
                memory = MemorySettings(memoryOn, autoRemember, memories?.size ?: 0, personalization),
                onAccountChanged = { accountVersion++ },
                onOpenModelSheet = { sheetOpen = true },
                onOpenUsage = { screen = Screen.USAGE },
                onOpenMemory = { openMemory(Screen.SETTINGS) },
                onDeleteAll = {
                    // The chat leaves the deleted conversation and any run stops; FullWipe deletes everything else
                    // (and the conversations again, in case the screen's own delete raced a new one).
                    // The run is stopped and waited for first, and the wipe runs in the process scope (AppGraph.wipeAll).
                    vm.newChat()
                    com.lamsa.agent.app.FullWipe.resultText(AppGraph.wipeAll(context))
                },
                onBack = { screen = Screen.CHAT },
                modifier = modifier,
                onOpenConnectors = { screen = Screen.CONNECTORS },
                connectorsSummary = connectorsSummary,
                onOpenDigest = { openDigest(Screen.SETTINGS) },
                onOpenNudges = { screen = Screen.NUDGES },
                onExport = { com.lamsa.agent.chat.ChatExport.saveToDownloads(context, AppGraph.chats) },
                countExpired = { days -> AppGraph.expiredConversations(days) },
            )
        }

        when (screen) {
            Screen.SKILLS -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                SkillsScreen(
                    onBack = { screen = Screen.CHAT },
                    onChoose = { prompt ->
                        val started = vm.startTyped(prompt)
                        if (started) screen = Screen.CHAT
                        started
                    },
                    modifier = Modifier.widthIn(max = 720.dp),
                )
            }
            Screen.ROUTINES -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                RoutinesScreen(
                    onBack = { screen = Screen.CHAT },
                    // The sentence goes to a new chat, where make_routine shows the preview card to save.
                    onMakeFromSentence = { text ->
                        val started = vm.startTyped(tr("Make a routine: $text"))
                        if (started) {
                            screen = Screen.CHAT
                        } else {
                            Toast.makeText(context, tr("You can do that when the current task finishes"), Toast.LENGTH_SHORT).show()
                        }
                        started
                    },
                    onOpenConversation = { id ->
                        vm.select(id)
                        screen = Screen.CHAT
                    },
                    resumeTick = resumeTick,
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
            Screen.NUDGES -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                NudgeSettingsScreen(onBack = { screen = Screen.SETTINGS }, modifier = Modifier.widthIn(max = 640.dp))
            }
            Screen.CONNECTORS -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                ConnectorsScreen(
                    connectors = AppGraph.connectors,
                    resumeTick = resumeTick,
                    onBack = { screen = connectorsFrom },
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
            Screen.SETTINGS -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                settingsPane(Modifier.widthIn(max = 640.dp))
            }
            Screen.DIGEST -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                DigestScreen(
                    onBack = { screen = digestFrom },
                    onPrompt = { text -> vm.startCardPrompt(text).also { started -> if (started) screen = Screen.CHAT } },
                    resumeTick = resumeTick,
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
            // Board UnfoldedSettings: wide screens keep the settings list beside the memory pane.
            Screen.MEMORY -> if (wide) {
                Row(Modifier.fillMaxSize().windowInsetsPadding(topInsets)) {
                    Box(Modifier.width(360.dp).fillMaxHeight()) { settingsPane(Modifier.fillMaxWidth()) }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                    MemoryScreen(
                        store = AppGraph.memories,
                        memoryOn = memoryOn,
                        onMemoryOn = { v -> scope.launch { settings.setMemoryEnabled(v) } },
                        onBack = null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        wide = true,
                    )
                }
            } else {
                Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                    MemoryScreen(
                        store = AppGraph.memories,
                        memoryOn = memoryOn,
                        onMemoryOn = { v -> scope.launch { settings.setMemoryEnabled(v) } },
                        onBack = { screen = memoryFrom },
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                }
            }
            Screen.WORKSPACE -> WorkspaceScreen(
                selectedProjectId = selectedProjectId,
                onSelectProject = { selectedProjectId = it },
                onBack = { screen = Screen.CHAT },
                onBuildZip = { proj ->
                    selectedProjectId = proj
                    screen = Screen.ARTIFACTS
                },
            )
            Screen.TERMINAL -> TerminalScreen(selectedProjectId = selectedProjectId, onBack = { screen = Screen.CHAT })
            Screen.DIFF_REVIEW -> DiffReviewScreen(onBack = { screen = Screen.CHAT })
            Screen.TASK_QUEUE -> TaskQueueScreen(onBack = { screen = Screen.CHAT })
            Screen.ARTIFACTS -> ArtifactsScreen(selectedProjectId = selectedProjectId, onBack = { screen = Screen.CHAT })
            Screen.AUDIT_LOG -> AuditLogScreen(onBack = { screen = Screen.CHAT })
            Screen.USAGE -> Box(Modifier.fillMaxSize().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                UsageScreen(
                    settings = settings,
                    usage = AppGraph.usage,
                    onBack = { screen = Screen.SETTINGS },
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
            Screen.CHAT -> {
                val card = resultCard
                @Composable
                fun withDrawer(content: @Composable () -> Unit) = ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = drawerState.isOpen,
                    scrimColor = c.scrim,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerState = drawerState,
                            modifier = Modifier.width(318.dp),
                            drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
                            drawerContainerColor = c.surface,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            drawer(Modifier.fillMaxWidth())
                        }
                    },
                    content = content,
                )
                when {
                    fold.mode == FoldMode.TWO_PANE -> Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(LIST_RAIL).fillMaxHeight().background(c.surface)) {
                            drawer(Modifier.fillMaxWidth())
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                        Box(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(topInsets), contentAlignment = Alignment.TopCenter) {
                            chatPane(false, Modifier.widthIn(max = 560.dp), ChatPaneLayout.NORMAL, current to draftState)
                        }
                    }
                    // Board UnfoldedFlex: the whole screen; opening the device flat again returns to the chat.
                    fold.mode == FoldMode.FLEX && card != null -> FlexScreen(
                        pane = card,
                        // While the agent answers here, its live text; otherwise the newest reply.
                        reply = FoldLayoutPolicy.flexReply(messages, runningHere, streaming),
                        outdated = FoldLayoutPolicy.cardIsOutdated(messages, card),
                        onAction = onResultAction,
                        runningHere = runningHere,
                        liveSteps = liveSteps,
                        onVoice = { spoken ->
                            if (!vm.send(spoken)) Toast.makeText(context, tr("You can speak when the task in the other chat finishes"), Toast.LENGTH_SHORT).show()
                        },
                        onStop = { vm.stop() },
                        modifier = Modifier.fillMaxSize().windowInsetsPadding(topInsets),
                    )
                    // Board Unfolded / UnfoldedPhotos: the chat, then the conversation's last card large.
                    fold.mode == FoldMode.RESULT_PANE && card != null -> {
                        @Composable
                        fun panes() = Row(Modifier.fillMaxSize()) {
                            if (fold.listRail) {
                                Box(Modifier.width(LIST_RAIL).fillMaxHeight().background(c.surface)) {
                                    drawer(Modifier.fillMaxWidth())
                                }
                                Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                            }
                            Box(Modifier.width(chatColumn).fillMaxHeight().windowInsetsPadding(topInsets)) {
                                chatPane(!fold.listRail, Modifier.fillMaxSize(), ChatPaneLayout.BESIDE_RESULT, current to draftState)
                            }
                            Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                            ResultPane(card, onResultAction, Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(topInsets))
                        }
                        if (fold.listRail) panes() else withDrawer { panes() }
                    }
                    else -> withDrawer {
                        Box(Modifier.fillMaxSize().background(c.bg).windowInsetsPadding(topInsets)) {
                            // Board UnfoldedSplit: a small window beside the app being operated shows the progress only.
                            val layout = if (fold.mode == FoldMode.SPLIT_PROGRESS) ChatPaneLayout.PROGRESS else ChatPaneLayout.NORMAL
                            chatPane(true, Modifier.fillMaxSize(), layout, current to draftState)
                        }
                    }
                }
            }
        }
    }

    if (sheetOpen) {
        ModelSheet(
            model = model,
            fast = fast,
            effort = effort,
            onModel = { scope.launch { settings.setModel(it) } },
            auto = modelAuto,
            onAuto = if (modelChoices.autoSupported) ({ scope.launch { settings.setModelAuto() } }) else null,
            onFast = { scope.launch { settings.setFastMode(it) } },
            onEffort = { scope.launch { settings.setReasoningEffort(it) } },
            onDismiss = { sheetOpen = false },
            choices = modelChoices,
        )
    }

    availableUpdate?.let { update ->
        com.lamsa.agent.ui.settings.UpdateAvailableDialog(
            info = update,
            onDownload = {
                com.lamsa.agent.ui.settings.AboutLinks.open(context, update.downloadUrl)
                availableUpdate = null
            },
            onSkip = {
                com.lamsa.agent.app.UpdateChecker.skipVersion(context, update.tagName)
                availableUpdate = null
            },
            onDismiss = { availableUpdate = null },
        )
    }
    }
}
