package com.lamsa.agent.app

import android.content.Context
import com.lamsa.agent.chat.ChatRepository
import com.lamsa.agent.chat.Retention
import com.lamsa.agent.service.SettleSpeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import com.lamsa.agent.chat.SqliteChatRepository
import com.lamsa.agent.chat.SqliteConversationSearch
import com.lamsa.agent.connectors.ConnectorStore
import com.lamsa.agent.core.CodingAccess
import com.lamsa.agent.coding.ArtifactManager
import com.lamsa.agent.coding.GitEngine
import com.lamsa.agent.coding.PendingDiff
import com.lamsa.agent.coding.SandboxMode
import com.lamsa.agent.coding.SandboxTerminal
import com.lamsa.agent.coding.TaskQueueManager
import com.lamsa.agent.coding.WorkspaceManager
import com.lamsa.agent.connectors.Connectors
import com.lamsa.agent.security.AuditLog
import com.lamsa.agent.security.NetworkAllowlist
import kotlinx.coroutines.flow.update
import com.lamsa.agent.workspace.WorkspaceRegistry
import java.io.File
import com.lamsa.agent.files.AttachmentStore
import com.lamsa.agent.memory.SqliteMemoryStore
import com.lamsa.agent.usage.UsageStore
import com.lamsa.agent.ui.chat.ConversationDrafts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Process-wide singletons, initialised once from LamsaApp.onCreate. */
object AppGraph {
    lateinit var appContext: Context
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var http: OkHttpClient
        private set
    lateinit var chats: ChatRepository
        private set
    lateinit var runner: AgentRunner
        private set
    lateinit var usage: UsageStore
        private set

    /** MCP servers and the Google connector; settings sealed in SettingsStore's encrypted secrets. */
    lateinit var connectors: Connectors
        private set

    /** TDLib-backed private-channel storage for user files and encrypted Lamsa backups. */
    lateinit var telegramStorage: com.lamsa.agent.sync.TelegramStorageService
        private set

    /** User memories and app tips, in chat.db. */
    lateinit var memories: SqliteMemoryStore
        private set

    /** Stage 5: project workspaces (metadata + per-project files) under filesDir/workspaces. */
    lateinit var workspaces: WorkspaceRegistry
        private set

    lateinit var auditLog: AuditLog
        private set

    lateinit var networkAllowlist: NetworkAllowlist
        private set

    // WP-7 sidebar projects: persistent project registry and per-chat folder bindings.
    lateinit var projectRegistry: com.lamsa.agent.workspace.ProjectRegistry
        private set
    lateinit var chatBindings: com.lamsa.agent.workspace.ChatWorkspaceBindingStore
        private set

    lateinit var runtime: com.lamsa.agent.coding.OnDeviceRuntime
        private set

    lateinit var coding: CodingAccess
        private set

    val pendingDiffs = MutableStateFlow<List<PendingDiff>>(emptyList())
    val sandboxMode = MutableStateFlow(SandboxMode.STRICT_ALLOWLIST)

    /** WP-3 three-tier run permissions; defaults to fast execution with checkpoints while ConfirmPolicyGate still gates sensitive actions. */
    val permissionMode = MutableStateFlow(com.lamsa.agent.policy.PermissionMode.ALLOW_ALWAYS)

    /** U3: Plan keeps runs read-only (see [AgentMode]); Build is the full agent. */
    val agentMode = MutableStateFlow(AgentMode.BUILD)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The chosen theme, read off the main thread at process start; null until the first read finishes.
     * The activity holds its first frame until it is known, and the overlay draws with it from the start.
     */
    lateinit var themeMode: StateFlow<ThemeMode?>
        private set

    /** The chosen text size, read like [themeMode]: null until known, so the first frame never jumps size. */
    lateinit var fontSize: StateFlow<FontSize?>
        private set

    /** True while MainActivity is started; the runner only posts its result notification when false. */
    val uiVisible = MutableStateFlow(false)

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        settings = SettingsStore(app)
        // Runs at every start and does nothing once they are gone; a failure just tries again next start.
        scope.launch { runCatching { settings.dropRetiredSecrets() } }
        scope.launch { runCatching { settings.dropRetiredPrefs() } }
        // A failed read falls back to the system theme, and so does a read that takes too long: the activity holds
        // its first frame until this is known, so it must never stay null.
        val theme = MutableStateFlow<ThemeMode?>(null)
        themeMode = theme
        scope.launch {
            settings.themeMode
                .catch { e ->
                    android.util.Log.w("AppGraph", "reading the theme failed", e)
                    if (theme.value == null) emit(ThemeMode.SYSTEM)
                }
                .collect { theme.value = it }
        }
        val size = MutableStateFlow<FontSize?>(null)
        fontSize = size
        scope.launch {
            settings.fontSize.catch { emit(FontSize.DEFAULT) }.collect { size.value = it }
        }
        scope.launch {
            delay(THEME_WAIT_MS)
            theme.compareAndSet(null, ThemeMode.SYSTEM)
            size.compareAndSet(null, FontSize.DEFAULT)
        }
        voiceLanguage = settings.voiceLanguage.catch { emit(SettingsStore.DEFAULT_VOICE_LANGUAGE) }
            .stateIn(scope, SharingStarted.Eagerly, null)
        scope.launch {
            settings.controlSpeed.catch { emit(ControlSpeed.NORMAL) }.collect { SettleSpeed.scale = it.waitScale }
        }
        http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()
        val sqliteChats = SqliteChatRepository(app)
        chats = sqliteChats
        // Attachment images no message refers to (lost drafts, failed starts) are removed once a day old.
        scope.launch {
            try {
                AttachmentStore(app).sweep(sqliteChats.attachmentFiles())
            } catch (e: Exception) {
                android.util.Log.w("AppGraph", "attachment sweep failed", e)
            }
        }
        // Notification history past its 7 days goes even when no notification arrives (access revoked).
        scope.launch {
            try {
                com.lamsa.agent.phone.NotificationStore.get(app).prune()
            } catch (e: Exception) {
                android.util.Log.w("AppGraph", "notification prune failed", e)
            }
        }
        usage = UsageStore(app)
        memories = SqliteMemoryStore(app)
        workspaces = WorkspaceRegistry(File(app.filesDir, "workspaces"))
        connectors = Connectors(
            http,
            ConnectorStore(read = { settings.readSecret(it) }, write = { k, v -> settings.writeSecret(k, v) }),
            log = { android.util.Log.w("Connectors", it) },
            nativeGoogleTokens = { scopes -> com.lamsa.agent.connectors.GoogleNativeAuth.silentToken(app, scopes) },
        )
        telegramStorage = com.lamsa.agent.sync.TelegramStorageService(app, settings)
        scope.launch {
            runCatching { telegramStorage.startSavedCredentials() }
                .onFailure { android.util.Log.w("AppGraph", "Telegram vault session could not resume", it) }
        }
        // Reconnect the Telegram remote if the user left it on. Android may refuse a start from the background.
        scope.launch {
            runCatching {
                if (com.lamsa.agent.remote.TelegramRemoteStore.enabled(app)) com.lamsa.agent.remote.TelegramRemoteService.start(app)
            }.onFailure { android.util.Log.w("AppGraph", "Telegram remote could not resume", it) }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(
                settings.telegramAutoSyncEnabled,
                settings.telegramSyncWifiOnly,
                settings.telegramSyncPeriodHours,
                settings.enabledExtendedCapabilities,
            ) { enabled, wifiOnly, hours, capabilities ->
                Triple(
                    enabled && com.lamsa.agent.policy.ExtendedCapability.TELEGRAM_AUTO_SYNC in capabilities,
                    wifiOnly,
                    hours,
                )
            }.collectLatest { (enabled, wifiOnly, hours) ->
                if (enabled) {
                    com.lamsa.agent.sync.TelegramVaultScheduler.schedule(app, hours, wifiOnly)
                } else {
                    com.lamsa.agent.sync.TelegramVaultScheduler.cancel(app)
                }
            }
        }
        auditLog = AuditLog(File(app.filesDir, "lamsa_audit.jsonl"))
        networkAllowlist = NetworkAllowlist()
        projectRegistry = com.lamsa.agent.workspace.ProjectRegistry(
            app.getSharedPreferences("lamsa_sidebar_projects_v1", Context.MODE_PRIVATE),
        )
        chatBindings = com.lamsa.agent.workspace.ChatWorkspaceBindingStore(app)
        val workspaceMgr = WorkspaceManager(com.lamsa.agent.workspace.ChatWorkspaceBindingStore.resolveVisibleWorkspaceRoot(app), auditLog)
        // WP-8 hidden on-device runtime: filesDir/runtime with installed_tools.json & media_index.json.
        runtime = com.lamsa.agent.coding.OnDeviceRuntime.forContext(app)
        val terminal = SandboxTerminal(auditLog, { sandboxMode.value }, { permissionMode.value }, runtime.binDir)
        val gitEngine = GitEngine(terminal, networkAllowlist, auditLog)
        val taskQueue = TaskQueueManager(File(app.filesDir, "lamsa_task_queue.json"))
        val artifactMgr = ArtifactManager(File(app.filesDir, "artifacts"), workspaceMgr)
        coding = CodingAccess(
            workspace = workspaceMgr,
            terminal = terminal,
            git = gitEngine,
            taskQueue = taskQueue,
            artifacts = artifactMgr,
            onPendingDiff = { diff -> pendingDiffs.update { listOf(diff) + it } },
            onBeforeModify = { file, display -> com.lamsa.agent.coding.WorkspaceCheckpointManager.snapshotActive(file, display) },
        )
        runner = AgentRunner(app, settings, http, chats, uiVisible, usage, memories, memories, SqliteConversationSearch(app), connectors, coding, permissionMode = { permissionMode.value }, workspaces = workspaces)
        // A run the previous process died in left its question unanswered: say so in that conversation.
        val startedAt = System.currentTimeMillis()
        scope.launch {
            try {
                ConversationStart.markInterrupted(
                    sqliteChats, startedAt,
                    com.lamsa.agent.i18n.tr(
                        "This request was interrupted (the app stopped) and may not have finished.",
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppGraph", "marking interrupted runs failed", e)
            }
        }
        // Routines: alarms, geofences and deferred runs; needs the runner.
        com.lamsa.agent.routine.RoutineSystem.get(app)
        // Home-screen widgets follow the runner, routines, tiles and memories from here.
        com.lamsa.agent.widget.WidgetSync.start(app)
        com.lamsa.agent.proactive.ProactiveSystem.get(app)
        scope.launch {
            settings.retentionDays.catch { emit(0) }.distinctUntilChanged().collectLatest { days ->
                while (true) {
                    pruneConversations(app, days)
                    delay(DAY_MS)
                }
            }
        }
        scope.launch {
            settings.summaryMinute.catch { emit(-1) }.distinctUntilChanged().collect { minute ->
                try {
                    DailySummary.schedule(app, minute)
                } catch (e: Exception) {
                    android.util.Log.w("AppGraph", "scheduling the daily summary failed", e)
                }
            }
        }
    }

    lateinit var voiceLanguage: StateFlow<VoiceLanguage?>
        private set

    private const val THEME_WAIT_MS = 1_500L
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** The conversation the chat screen shows (null: none); retention never deletes it from under the user. */
    @Volatile var shownConversation: Long? = null

    private fun keptConversations(): Set<Long> =
        setOfNotNull(runner.activeConversation.value.takeIf { runner.running.value }, shownConversation)

    suspend fun wipeAll(context: Context): List<String> {
        val app = context.applicationContext
        return scope.async {
            runner.stopAndWait()
            withContext(Dispatchers.Main.immediate) { ConversationDrafts.clear() }
            FullWipe.run(app)
        }.await()
    }

    /** How many conversations a retention of [days] would delete now (Settings confirms a shorter period). */
    suspend fun expiredConversations(days: Int): Int =
        Retention.expired(chats, days, System.currentTimeMillis(), keptConversations()).size

    /** Deletes conversations past the retention, never the one a run is using. */
    private suspend fun pruneConversations(app: Context, days: Int) {
        try {
            val pruned = Retention.prune(chats, days, System.currentTimeMillis(), keptConversations())
            if (pruned.isNotEmpty()) {
                withContext(Dispatchers.Main.immediate) { ConversationDrafts.forget(pruned) }
                com.lamsa.agent.proactive.ProactiveSystem.get(app).conversationsGone(pruned)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AppGraph", "pruning conversations failed", e)
        }
    }
}

/** The dictation language right now: the loaded choice, else the saved one read, else the device language. */
suspend fun AppGraph.voiceLanguageNow(): VoiceLanguage =
    com.lamsa.agent.voice.voiceLanguageNow(voiceLanguage.value, read = { settings.voiceLanguage.first() })
