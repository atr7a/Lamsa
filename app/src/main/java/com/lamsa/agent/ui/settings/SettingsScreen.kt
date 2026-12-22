package com.lamsa.agent.ui.settings

import com.lamsa.agent.understand.UnderstandScheduler
import com.lamsa.agent.understand.UnderstandText
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.i18n.tr
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.models.ModelProfile
import com.lamsa.agent.models.ModelProfiles
import com.lamsa.agent.policy.PermissionMode
import androidx.compose.ui.graphics.Color
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.app.AssistAction
import com.lamsa.agent.app.ControlSpeed
import com.lamsa.agent.app.FontSize
import com.lamsa.agent.app.QuietHours
import com.lamsa.agent.app.ScreenContent
import com.lamsa.agent.app.UnfoldedLayout
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.BuildConfig
import com.lamsa.agent.core.AnswerLength
import com.lamsa.agent.tools.MediaDownloadTool
import com.lamsa.agent.core.Personalization
import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.app.ReasoningEffort
import com.lamsa.agent.app.ModelProviders
import com.lamsa.agent.app.SettingsStore
import com.lamsa.agent.app.ThemeMode
import com.lamsa.agent.ui.chat.DeleteDialog
import com.lamsa.agent.ui.chat.EFFORT_OPTIONS
import com.lamsa.agent.ui.chat.FAST_MODE_LABEL
import com.lamsa.agent.ui.chat.REASONING_EFFORT_LABEL
import com.lamsa.agent.ui.chat.modelDisplayName
import com.lamsa.agent.ui.theme.ButtonKind
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PlexSans
import com.lamsa.agent.ui.theme.PuButton
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.PuRadio
import com.lamsa.agent.ui.theme.PuSwitch
import com.lamsa.agent.ui.theme.Segmented
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import com.lamsa.agent.service.PhoneUseAccessibilityService

/** Who the app talks to the model as. */
data class AccountInfo(
    val mode: AuthMode = AuthMode.CHATGPT,
    val chatGptSignedIn: Boolean = false,
    val email: String? = null,
    val hasApiKey: Boolean = false,
    /** The sign-in was granted the ChatGPT plan's scope; without it it is only an identity. */
    val planEnabled: Boolean = false,
    /** [AuthMode.COMPATIBLE]'s saved server; empty when none. */
    val compatibleBaseUrl: String = "",
    /** A model is chosen (or the server's one listed model is used); a compatible server has no default. */
    val hasModel: Boolean = true,
) {
    /** The drawer's line under Settings. */
    val summary: String
        get() = when (mode) {
            AuthMode.CHATGPT -> if (chatGptSignedIn) tr("Signed in to ChatGPT", "مسجل الدخول في ChatGPT") + (email?.let { " · $it" } ?: "") else tr("Sign-in needed", "مطلوب تسجيل الدخول")
            AuthMode.API_KEY -> if (hasApiKey) tr("Using API key", "يستخدم مفتاح API") else tr("Enter an API key", "أدخل مفتاح API")
            AuthMode.CLAUDE, AuthMode.GROK, AuthMode.GEMINI -> ModelProviders.label(mode) + " · " +
                if (hasApiKey) tr("Using API key", "يستخدم مفتاح API") else tr("Enter an API key", "أدخل مفتاح API")
            AuthMode.COMPATIBLE -> ModelProviders.label(mode) + " · " + when {
                compatibleBaseUrl.isBlank() -> tr("Enter the server address", "أدخل عنوان الخادم")
                !hasModel -> tr("Choose a model", "اختر نموذجاً")
                else -> com.lamsa.agent.app.CompatibleEndpoints.displayHost(compatibleBaseUrl)
            }
        }
}

val THEME_OPTIONS get() = listOf(ThemeMode.SYSTEM to tr("Follow system", "حسب النظام"), ThemeMode.LIGHT to tr("Light", "فاتح"), ThemeMode.DARK to tr("Dark", "داكن"))

/** Language choices: Arabic, English, or the system locale (the default). */
val LANGUAGE_OPTIONS get() = listOf("ar" to tr("Arabic", "العربية"), "en" to "English", "system" to tr("System language", "لغة النظام"))

/** The language choice key matching the current [Lang] state. */
val currentLanguageKey: String
    get() = if (Lang.followSystem) "system" else if (Lang.arabic) "ar" else "en"

/** Applies a language choice; the theme rows and every screen recompose from [Lang]'s state. */
fun applyLanguageChoice(context: android.content.Context, key: String) {
    when (key) {
        "ar" -> Lang.setUiLanguage(context, true)
        "en" -> Lang.setUiLanguage(context, false)
        else -> Lang.setFollowSystem(context)
    }
}

/**
 * The Settings board, limited to clean, active controls: account, AI, phone permissions, autonomy & essential tools,
 * sync & skills, phone control, notifications, display, privacy, and version.
 */
@Composable
fun SettingsScreen(
    settings: SettingsStore,
    http: OkHttpClient,
    account: AccountInfo,
    model: String,
    fast: Boolean,
    effort: ReasoningEffort,
    theme: ThemeMode,
    resumeTick: Int,
    webSearch: Boolean,
    memory: MemorySettings,
    onAccountChanged: () -> Unit,
    onOpenModelSheet: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenMemory: () -> Unit,
    /** Wipes everything; returns the line to show (what failed, if anything). */
    onDeleteAll: suspend () -> String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Board Connectors; [connectorsSummary] is its sub line (what is connected). */
    onOpenConnectors: () -> Unit = {},
    connectorsSummary: String = "",
    /** Board Digest. */
    onOpenDigest: () -> Unit = {},
    /** Board NudgeSettings. */
    onOpenNudges: () -> Unit = {},
    /** Exports chats JSON to Downloads and returns the file name; throws when it could not. */
    onExport: suspend () -> String = { error("export unavailable") },
    /** How many conversations a retention of this many days would delete right now (asked before shortening). */
    countExpired: suspend (Int) -> Int = { 0 },
) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permissions by remember { mutableStateOf(Permissions.check(context)) }
    var mediaEngineStatus by remember { mutableStateOf(tr("Checking media engine…", "جارٍ فحص محرك الوسائط…")) }
    var ytDlpAvailable by remember { mutableStateOf(false) }
    var updatingMediaEngine by remember { mutableStateOf(false) }
    LaunchedEffect(resumeTick) {
        permissions = Permissions.check(context)
        mediaEngineStatus = withContext(Dispatchers.IO) {
            ytDlpAvailable = MediaDownloadTool.ytDlpAvailable()
            MediaDownloadTool.engineStatus(context)
        }
    }
    LaunchedEffect(context) {
        PhoneUseAccessibilityService.connected.collect {
            permissions = Permissions.check(context)
        }
    }
    var themeDialog by remember { mutableStateOf(false) }
    var langDialog by remember { mutableStateOf(false) }
    var deleteAllDialog by remember { mutableStateOf(false) }
    var styleDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var choice by rememberSaveable { mutableStateOf<Choice?>(null) }
    var permissionsOpen by rememberSaveable { mutableStateOf(false) }
    var licensesOpen by rememberSaveable { mutableStateOf(false) }
    var profilesOpen by rememberSaveable { mutableStateOf(false) }
    val modelProfiles by settings.modelProfiles.collectAsState(emptyList())
    var exporting by remember { mutableStateOf(false) }
    var shorten by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val modelAuto by settings.modelAuto.collectAsState(true)
    val retention by settings.retentionDays.collectAsState(0)
    val confirmSend by settings.confirmSend.collectAsState(true)
    val riskJudge by settings.riskJudge.collectAsState(true)
    val understand by settings.understandNotifications.collectAsState(true)
    val assistAction by settings.assistAction.collectAsState(AssistAction.SUGGEST)
    val speed by settings.controlSpeed.collectAsState(ControlSpeed.NORMAL)
    val summaryMinute by settings.summaryMinute.collectAsState(SettingsStore.DEFAULT_SUMMARY_MINUTE)
    val quiet by settings.quietHours.collectAsState(QuietHours())
    val fontSize by settings.fontSize.collectAsState(FontSize.DEFAULT)
    val unfolded by settings.unfoldedLayout.collectAsState(UnfoldedLayout.SIDE_BY_SIDE)
    val voice by settings.voiceLanguage.collectAsState(SettingsStore.DEFAULT_VOICE_LANGUAGE)
    val readAloud by settings.readAloud.collectAsState(false)
    val screenContent by settings.screenContent.collectAsState(ScreenContent.ALL)
    val autonomyLevel by settings.userAutonomyLevel.collectAsState(AutonomyLevel.GUIDED)
    val assistantToolsEnabled by settings.assistantToolsEnabled.collectAsState(false)
    val showRawToolOutput by settings.showRawToolOutput.collectAsState(false)
    val permissionMode by AppGraph.permissionMode.collectAsState()
    val autoSyncTarget by settings.autoSyncTarget.collectAsState("off")
    val extendedCaps by settings.enabledExtendedCapabilities.collectAsState(emptySet())
    val shizukuEnabled by settings.toolEnabled(ToolCapability.SHIZUKU_POWER).collectAsState(false)
    val shizukuExecutor = remember { com.lamsa.agent.control.RikkaShizukuExecutor() }
    var shizukuConnected by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(resumeTick, shizukuEnabled) {
        shizukuConnected = withContext(Dispatchers.IO) { shizukuExecutor.isAvailable() }
    }
    var skillsDialog by remember { mutableStateOf(false) }

    if (permissionsOpen) {
        BackHandler { permissionsOpen = false }
        PermissionsPage(
            permissions = permissions,
            onRefresh = { permissions = Permissions.check(context) },
            onBack = { permissionsOpen = false },
            modifier = modifier,
        )
        return
    }
    if (licensesOpen) {
        BackHandler { licensesOpen = false }
        LicensesPage(onBack = { licensesOpen = false }, modifier = modifier)
        return
    }
    if (profilesOpen) {
        BackHandler { profilesOpen = false }
        ModelProfilesPage(settings, modelProfiles, onBack = { profilesOpen = false }, modifier = modifier)
        return
    }

    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val modelsScroll = rememberScrollState()
    val memoryScroll = rememberScrollState()
    val phoneScroll = rememberScrollState()
    val notifyScroll = rememberScrollState()
    val connectorsScroll = rememberScrollState()
    val appearanceScroll = rememberScrollState()
    val privacyScroll = rememberScrollState()
    val advancedScroll = rememberScrollState()
    val hubScroll = rememberScrollState()
    if (page != null) BackHandler { page = null }

    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(PuIcons.Back, tr("Back"), onClick = { if (page != null) page = null else onBack() })
            Text(if (page != null) tr(page!!.titleEn) else tr("Settings"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, textAlign = TextAlign.Center)
            Spacer(Modifier.width(44.dp))
        }

        when (page) {
            null -> SettingsHub(
                onOpen = { page = it },
                scrollState = hubScroll,
                accountLine = account.summary,
                modelLine = modelDisplayName(model),
                connectorsLine = connectorsSummary,
            )
            SettingsPage.MODELS ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(modelsScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.liveBg)
                    .border(1.dp, c.liveBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    tr("With a Google key, Lamsa picks the best model available on your account automatically."),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = c.liveText,
                )
            }

            AccountCard(settings, http, account, scope = scope, onAccountChanged = onAccountChanged, onOpenUsage = onOpenUsage)

            Section("AI")
            Group {
                val modelValue = when {
                    model.isBlank() -> tr("Choose", "اختر")
                    modelAuto && account.mode != AuthMode.COMPATIBLE -> tr("Auto · ", "تلقائي · ") + modelDisplayName(model)
                    else -> modelDisplayName(model)
                }
                ValueRow(tr("Default model", "النموذج الافتراضي"), modelValue, onClick = onOpenModelSheet, first = true)
                if (ModelProviders.supportsFast(account.mode)) SwitchRow(FAST_MODE_LABEL, tr("Faster answers, uses your plan or credits faster", "ردود أسرع مع استهلاك أسرع للرصيد"), fast) { v -> scope.launch { settings.setFastMode(v) } }
                ValueRow(REASONING_EFFORT_LABEL, EFFORT_OPTIONS.first { it.first == effort }.second, onClick = onOpenModelSheet)
                SubRow(
                    tr("Saved model profiles", "\u0627\u0644\u0645\u0644\u0641\u0627\u062a \u0627\u0644\u0634\u062e\u0635\u064a\u0629 \u0644\u0644\u0645\u0648\u062f\u064a\u0644\u0627\u062a"),
                    if (modelProfiles.isEmpty()) {
                        tr("Per-model presets: key, URL, temperature, tokens, prompt", "\u0625\u0639\u062f\u0627\u062f\u0627\u062a \u0644\u0643\u0644 \u0645\u0648\u062f\u064a\u0644: \u0627\u0644\u0645\u0641\u062a\u0627\u062d\u060c \u0627\u0644\u0639\u0646\u0648\u0627\u0646\u060c \u0627\u0644\u062d\u0631\u0627\u0631\u0629\u060c \u0627\u0644\u062d\u062f\u060c \u0627\u0644\u0646\u0637\u0642")
                    } else {
                        tr("${modelProfiles.size} saved", "${modelProfiles.size} \u0645\u062d\u0641\u0648\u0638")
                    },
                    onClick = { profilesOpen = true },
                )
                SwitchRow(tr("Web search", "البحث في الويب"), tr("Looks things up on the web when needed and shows sources", "يبحث على الويب عند الحاجة ويعرض المصادر"), webSearch) { v -> scope.launch { settings.setWebSearch(v) } }
                SubRow(tr("Tone and name", "الأسلوب والاسم"), styleSummary(memory.personalization), onClick = { styleDialog = true })
                SubRow(
                    tr("Tell me about you", "أخبرني عنك"),
                    memory.personalization.about.trim().ifEmpty { tr("Job, where you live, interests", "العمل، مكان الإقامة، الاهتمامات") },
                    onClick = { aboutDialog = true },
                )
            }
            }
            SettingsPage.MEMORY ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(memoryScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Memory and history", "الذاكرة والسجل"))
            Group {
                SubRow(
                    tr("Manage memory", "إدارة الذاكرة"),
                    if (memory.enabled) tr("${memory.count} things remembered", "${memory.count} عنصر محفوظ") else tr("Off · ${memory.count} things remembered", "متوقف · ${memory.count} عنصر محفوظ"),
                    onClick = onOpenMemory,
                    first = true,
                )
                SwitchRow(tr("Use memory", "استخدام الذاكرة"), tr("Uses what it remembered when answering", "يستفيد مما تذكره أثناء الرد"), memory.enabled) { v -> scope.launch { settings.setMemoryEnabled(v) } }
                SwitchRow(
                    tr("Remember from chats automatically", "التذكر تلقائياً من المحادثات"),
                    tr("Saves new things you share, like family, places and tastes", "يحفظ المعلومات الجديدة التي تشاركها تلقائياً"),
                    memory.autoRemember,
                    enabled = memory.enabled,
                ) { v -> scope.launch { settings.setAutoRemember(v) } }
                ValueRow(tr("Keep chat history", "الاحتفاظ بسجل المحادثات"), label(RETENTION_LABELS, retention), onClick = { choice = Choice.RETENTION })
            }
            }
            SettingsPage.PHONE ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(phoneScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Phone control", "التحكم بالهاتف"))
            Group {
                SwitchRow(
                    tr("Confirm before sending messages", "التأكيد قبل إرسال الرسائل"),
                    tr("Asks before sending messages or mail, calling, posting, or changing alarms and wallpaper. A call, alarm or timer you asked for yourself, or a text you dictated word for word, goes ahead without asking. Off: still confirms in tasks that read SMS or outside content", "يطلب التأكيد قبل إرسال الرسائل أو البريد أو الاتصال أو النشر أو تغيير المنبهات. المكالمات والمنبهات التي طلبتها مباشرة تُنفذ فوراً."),
                    confirmSend,
                    first = true,
                ) { v -> scope.launch { settings.setConfirmSend(v) } }
                SwitchRow(
                    tr("AI safety check", "فحص الأمان بالذكاء الاصطناعي"),
                    tr("The AI judges from the screen whether a step pays, sends or deletes, and asks you then. Off: keyword checks only", "يتحقق الذكاء الاصطناعي من الشاشة قبل خطوات الدفع أو الإرسال أو الحذف ويطلب تأكيدك."),
                    riskJudge,
                ) { v -> scope.launch { settings.setRiskJudge(v) } }
                ValueRow(tr("Press and hold side button", "الضغط المطول على الزر الجانبي"), label(ASSIST_LABELS, assistAction), onClick = { choice = Choice.ASSIST })
                ValueRow(tr("Control speed", "سرعة التحكم"), label(SPEED_LABELS, speed), onClick = { choice = Choice.SPEED })
            }


            }
            SettingsPage.NOTIFY ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(notifyScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Notifications and routines", "الإشعارات والروتينات"))
            Group {
                SubRow(tr("Notification summary", "ملخص الإشعارات"), tr("Sorts incoming notifications into replies, money and parcels", "يفرز الإشعارات الواردة إلى ردود ومال وطرود"), onClick = onOpenDigest, first = true)
                SubRow(tr("Proactive help", "المساعدة الاستباقية"), tr("Tells you before you ask · briefing, leaving, replies, anniversaries", "ينبهك قبل أن تسأل · الإحاطات والردود والمناسبات"), onClick = onOpenNudges)
                ValueRow(tr("Daily summary", "الملخص اليومي"), summaryLabel(summaryMinute), onClick = { choice = Choice.SUMMARY }, mono = summaryMinute >= 0)
                ValueRow(tr("Quiet hours", "ساعات الهدوء"), quietLabel(quiet), onClick = { choice = Choice.QUIET }, mono = quiet.on)
            }
            }
            SettingsPage.CONNECTORS ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(connectorsScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Connections", "الاتصالات"))
            Group {
                SubRow(tr("Connectors", "الموصلات"), connectorsSummary.ifEmpty { tr("Google, Notion, MCP servers", "Google، Notion، خوادم MCP") }, onClick = onOpenConnectors, first = true)
                val missing = permissions.count { !it.granted }
                ValueRow(
                    tr("Phone permissions", "أذونات الهاتف"),
                    if (missing == 0) tr("All allowed", "مسموح للكل") else tr("$missing needed", "مطلوب $missing"),
                    onClick = { permissionsOpen = true },
                    sub = tr("Accessibility, files, notifications, location", "إمكانية الوصول، الملفات، الإشعارات، الموقع"),
                    dot = if (missing == 0) c.success else c.accentText,
                )
            }


            Section(tr("Media engine", "محرك الوسائط"))
            Group {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(tr("yt-dlp extractor", "محرك استخراج الوسائط"), fontSize = 15.sp, color = c.text)
                        Text(mediaEngineStatus, fontSize = 11.5.sp, lineHeight = 16.sp, color = c.textSub)
                    }
                    TextButton(
                        enabled = !updatingMediaEngine && ytDlpAvailable,
                        onClick = {
                            updatingMediaEngine = true
                            scope.launch {
                                try {
                                    val outcome = withContext(Dispatchers.IO) { MediaDownloadTool.checkOrUpdateYtDlp(context) }
                                    mediaEngineStatus = withContext(Dispatchers.IO) { MediaDownloadTool.engineStatus(context) }
                                    Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                } finally {
                                    updatingMediaEngine = false
                                }
                            }
                        },
                    ) {
                        Text(if (updatingMediaEngine) tr("Updating…", "جارٍ التحديث…") else tr("Update yt-dlp", "تحديث yt-dlp"))
                    }
                }
            }


            Section(tr("Sync & Skills", "المزامنة والمهارات"))
            Group {
                val installedSkillsCount = remember(skillsDialog) {
                    com.lamsa.agent.skills.GitHubSkillSourceRegistry.listInstalledSkills(context.filesDir).size
                }
                // The real catalog size (bundled + curated GitHub sources), never a hard-coded number.
                val catalogSkillsCount = remember(skillsDialog) {
                    com.lamsa.agent.skills.GitHubSkillSourceRegistry.search("").size
                }
                SubRow(
                    tr("Skills Vault & GitHub Sources", "خزنة المهارات ومصادر GitHub"),
                    // Piecewise so the numbers stay real in both languages (tr matches whole strings).
                    "$installedSkillsCount " + tr("installed") + " · $catalogSkillsCount " + tr("built-in & GitHub skills"),
                    onClick = { skillsDialog = true },
                )
            }
            }
            SettingsPage.APPEARANCE ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(appearanceScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Display and voice", "العرض والصوت"))
            Group {
                ValueRow(tr("Theme", "المظهر"), THEME_OPTIONS.first { it.first == theme }.second, onClick = { themeDialog = true }, first = true)
                ValueRow(tr("Language", "اللغة"), LANGUAGE_OPTIONS.first { it.first == currentLanguageKey }.second, onClick = { langDialog = true })
                ValueRow(tr("Text size", "حجم الخط"), label(FONT_LABELS, fontSize), onClick = { choice = Choice.FONT })
                ValueRow(tr("On the unfolded screen", "على الشاشة المفتوحة"), label(UNFOLDED_LABELS, unfolded), onClick = { choice = Choice.UNFOLDED })
                ValueRow(tr("Speak by voice", "التحدث بالصوت"), label(VOICE_LABELS, voice), onClick = { choice = Choice.VOICE })
                SwitchRow(tr("Read answers aloud", "قراءة الإجابات بصوت عالٍ"), tr("Reads the answer when a task finishes", "يقرأ الإجابة عند انتهاء المهمة"), readAloud) { v -> scope.launch { settings.setReadAloud(v) } }
            }
            }
            SettingsPage.PRIVACY ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(privacyScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Privacy", "الخصوصية"))
            Group {
                ValueRow(tr("Screen content sent to the model", "محتوى الشاشة المرسل للنموذج"), label(SCREEN_LABELS, screenContent), onClick = { choice = Choice.SCREEN }, first = true)
                SwitchRow(UnderstandText.TITLE, UnderstandText.subtitle(account.mode), understand) { v ->
                    scope.launch { UnderstandScheduler.setEnabled(context, v) }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button, enabled = !exporting) {
                            exporting = true
                            scope.launch {
                                val message = try {
                                    val exportedFile = onExport()
                                    tr("Saved to Downloads · $exportedFile", "تم الحفظ في التنزيلات · $exportedFile")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    tr("Couldn't export", "تعذر التصدير")
                                } finally {
                                    exporting = false
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Export chats", "تصدير المحادثات"), Modifier.weight(1f), fontSize = 15.sp, color = c.text)
                    Text(if (exporting) tr("Saving…", "جارٍ الحفظ…") else "JSON ›", fontSize = 13.5.sp, color = c.textSub)
                }
                RowDivider(false)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { deleteAllDialog = true }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Delete all chats and memory", "حذف جميع المحادثات والذاكرة"), fontSize = 15.sp, color = c.danger)
                }
            }


            Section(tr("About", "حول"))
            Group {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Version", "الإصدار"), Modifier.weight(1f), fontSize = 15.sp, color = c.text)
                    Text(BuildConfig.VERSION_NAME, style = MonoStyle, fontSize = 13.5.sp, color = c.textSub)
                }
                LinkRow(
                    tr("Official Website"),
                    "lamsa-agent.cv",
                    onClick = {
                        if (!AboutLinks.open(context, AboutLinks.OFFICIAL_WEBSITE)) {
                            Toast.makeText(context, tr("No app can open this"), Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }            }
            SettingsPage.ADVANCED ->             Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(advancedScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            ) {
            Section(tr("Autonomy and tools", "الاستقلالية والأدوات"))
            Group {
                ValueRow(
                    tr("Autonomy level", "مستوى الاستقلالية"),
                    label(AUTONOMY_LEVEL_LABELS, autonomyLevel),
                    onClick = { choice = Choice.AUTONOMY },
                    first = true,
                    sub = tr(
                        "Autonomous and Full Power-User automatically enable core working tools while keeping critical confirmations enforced.",
                        "يفعّل الوضع المستقل والمتقدم أدوات العمل الأساسية تلقائياً مع إبقاء التأكيدات الحساسة إلزامية.",
                    ),
                )
                SwitchRow(
                    tr("Enable assistant tools", "تفعيل أدوات المساعد"),
                    tr(
                        "One switch enables the standard on-device, file, web, media, document and routine tools. Android permissions are still requested when needed; sensitive actions still require confirmation.",
                        "مفتاح واحد يفعّل أدوات الهاتف والملفات والويب والوسائط والمستندات والروتين. أذونات Android تُطلب عند الحاجة، وتبقى العمليات الحساسة بحاجة إلى تأكيد.",
                    ),
                    assistantToolsEnabled,
                ) { enabled ->
                    scope.launch { settings.setAssistantToolsEnabled(enabled) }
                }
                SwitchRow(
                    tr(
                        "Auto-continue reversible local work",
                        "المتابعة التلقائية للتغييرات المحلية القابلة للعكس",
                    ),
                    tr(
                        "Skips confirmation cards for file changes and deletions while this session runs; messages, payments, security and sign-in actions still ask.",
                        "\u064a\u062a\u062e\u0637\u0649 \u0628\u0637\u0627\u0642\u0627\u062a \u0627\u0644\u062a\u0623\u0643\u064a\u062f \u0644\u062a\u063a\u064a\u064a\u0631\u0627\u062a \u0627\u0644\u0645\u0644\u0641\u0627\u062a \u0648\u0627\u0644\u062d\u0630\u0641 \u0623\u062b\u0646\u0627\u0621 \u062a\u0634\u063a\u064a\u0644 \u0647\u0630\u0647 \u0627\u0644\u062c\u0644\u0633\u0629\u061b \u0627\u0644\u0631\u0633\u0627\u0626\u0644 \u0648\u0627\u0644\u062f\u0641\u0639\u0627\u062a \u0648\u0627\u0644\u0623\u0645\u0646 \u0648\u062a\u0633\u062c\u064a\u0644 \u0627\u0644\u062f\u062e\u0648\u0644 \u062a\u0628\u0642\u0649 \u062a\u0637\u0644\u0628 \u0627\u0644\u0645\u0648\u0627\u0641\u0642\u0629.",
                    ),
                    permissionMode != PermissionMode.ASK_ALWAYS,
                ) { on ->
                    AppGraph.permissionMode.value = if (on) PermissionMode.ALLOW_ALWAYS else PermissionMode.ASK_ALWAYS
                }
            }




            Section(tr("Developer", "المطوّر"))
            Group {
                SwitchRow(
                    tr("Show raw tool output", "إظهار مخرجات الأدوات"),
                    tr(
                        "Off by default. When on, the opened thinking step shows the full command output. The chat answer stays a sentence either way.",
                        "مغلق افتراضياً. عند فتحه تعرض الخطوة المفتوحة مخرج الأمر كاملاً. تبقى فقاعة الرد جملة في الحالتين.",
                    ),
                    showRawToolOutput,
                    first = true,
                ) { v -> scope.launch { settings.setShowRawToolOutput(v) } }
            }

            // Stage-4: power capabilities moved here from Phone control — they are advanced, and
            // they are shown in understandable groups (WorkingCapabilitiesModel.GROUPS), never one
            // flat list. Hidden capabilities keep their availability reasons.
            Section(tr("Power capabilities", "\u0627\u0644\u0642\u062f\u0631\u0627\u062a \u0627\u0644\u0645\u0648\u0633\u0651\u0639\u0629"))
            Group {
                val workingModel = remember {
                    WorkingCapabilitiesModel { cap ->
                        if (cap == ExtendedCapability.GOOGLE_DRIVE_MCP &&
                            com.google.android.gms.common.GoogleApiAvailability.getInstance()
                                .isGooglePlayServicesAvailable(context) != com.google.android.gms.common.ConnectionResult.SUCCESS
                        ) {
                            tr("Needs Google Play services", "\u062a\u062a\u0637\u0644\u0628 \u062e\u062f\u0645\u0627\u062a Google Play")
                        } else {
                            null
                        }
                    }
                }
                val capabilityGroups = remember(extendedCaps) { workingModel.groupedToggles(extendedCaps) }
                capabilityGroups.forEach { group ->
                    Text(tr(group.titleEn), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textSub, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp))
                    group.toggles.forEach { toggle ->
                        SwitchRow(
                            toggle.title,
                            toggle.description,
                            toggle.userEnabled,
                        ) { v -> scope.launch { settings.setExtendedCapabilityEnabled(toggle.capability, v) } }
                    }
                }
            }


            // Stage-5 package 2: project workspaces — create, edit, activate, delete. The active
            // selection is real state (settings.activeWorkspaceId): AgentRunner scopes memory and adds
            // the workspace's standing instructions while it is set. No fake selection, no fake storage.
            Section(tr("Project workspaces", "\u0645\u0633\u0627\u062d\u0627\u062a \u0639\u0645\u0644 \u0627\u0644\u0645\u0634\u0631\u0648\u0639"))
            Group {
                val wsList = remember { mutableStateOf(AppGraph.workspaces.list()) }
                val activeWs = settings.activeWorkspaceId.collectAsState(initial = null)
                var wsEditor by remember { mutableStateOf<com.lamsa.agent.workspace.ProjectWorkspace?>(null) }
                var wsNew by remember { mutableStateOf(false) }
                fun refreshWorkspaces() { wsList.value = AppGraph.workspaces.list() }

                ValueRow(
                    tr("New workspace", "\u0645\u0633\u0627\u062d\u0629 \u0639\u0645\u0644 \u062c\u062f\u064a\u062f\u0629"),
                    "+",
                    onClick = { wsNew = true },
                    first = true,
                    sub = tr("A project with its own instructions, files and memories", "\u0645\u0634\u0631\u0648\u0639 \u0628\u062a\u0639\u0644\u064a\u0645\u0627\u062a\u0647 \u0648\u0645\u0644\u0641\u0627\u062a\u0647 \u0648\u0630\u0627\u0643\u0631\u062a\u0647 \u0627\u0644\u062e\u0627\u0635\u0629"),
                )
                if (wsList.value.isEmpty()) {
                    Text(
                        tr("No workspaces yet — create one to keep a project's memories and rules separate.", "\u0644\u0627 \u0645\u0633\u0627\u062d\u0627\u062a \u0628\u0639\u062f — \u0623\u0646\u0634\u0626 \u0648\u0627\u062d\u062f\u0629 \u0644\u0641\u0635\u0644 \u0630\u0627\u0643\u0631\u0629 \u0645\u0634\u0631\u0648\u0639\u0643 \u0648\u0642\u0648\u0627\u0639\u062f\u0647."),
                        fontSize = 12.5.sp, color = c.textSub,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                wsList.value.forEach { ws ->
                    ValueRow(
                        ws.name,
                        if (activeWs.value == ws.id) tr("Active", "\u0646\u0634\u0637\u0629") else tr("Inactive", "\u0645\u062a\u0648\u0642\u0641\u0629"),
                        onClick = { wsEditor = ws },
                        sub = ws.description.ifBlank { null },
                    )
                }

            // Workspace editor: rename, describe, set standing instructions, activate, delete.
            wsEditor?.let { ws ->
                var nm by remember(ws.id) { mutableStateOf(ws.name) }
                var ds by remember(ws.id) { mutableStateOf(ws.description) }
                var ins by remember(ws.id) { mutableStateOf(ws.instructions) }
                AlertDialog(
                    onDismissRequest = { wsEditor = null },
                    containerColor = c.surface,
                    shape = RoundedCornerShape(22.dp),
                    title = { Text(tr("Edit workspace", "\u062a\u0639\u062f\u064a\u0644 \u0645\u0633\u0627\u062d\u0629 \u0627\u0644\u0639\u0645\u0644"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            DialogField(nm, { nm = it }, tr("Name", "\u0627\u0644\u0627\u0633\u0645"), minHeight = 48.dp, singleLine = true, label = "workspace name")
                            DialogField(ds, { ds = it }, tr("Description (optional)", "\u0627\u0644\u0648\u0635\u0641 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), minHeight = 60.dp, singleLine = false, label = "workspace description")
                            DialogField(ins, { ins = it }, tr("Standing instructions the agent always follows (optional)", "\u062a\u0639\u0644\u064a\u0645\u0627\u062a \u062f\u0627\u0626\u0645\u0629 \u064a\u062a\u0628\u0639\u0647\u0627 \u0627\u0644\u0648\u0643\u064a\u0644 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), minHeight = 100.dp, singleLine = false, label = "workspace instructions")
                        }
                    },
                    confirmButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = {
                                scope.launch { settings.setActiveWorkspaceId(ws.id) }
                                wsEditor = null
                            }) { Text(if (activeWs.value == ws.id) tr("Active \u2713", "\u0646\u0634\u0637\u0629 \u2713") else tr("Use", "\u0627\u0633\u062a\u062e\u062f\u0627\u0645"), color = c.accent) }
                            TextButton(onClick = {
                                AppGraph.workspaces.delete(ws.id)
                                if (activeWs.value == ws.id) scope.launch { settings.setActiveWorkspaceId(null) }
                                refreshWorkspaces()
                                wsEditor = null
                            }) { Text(tr("Delete", "\u062d\u0630\u0641"), color = c.danger) }
                            TextButton(onClick = {
                                AppGraph.workspaces.update(ws.id, name = nm, description = ds, instructions = ins)
                                refreshWorkspaces()
                                wsEditor = null
                            }) { Text(tr("Save", "\u062d\u0641\u0638"), color = c.text) }
                        }
                    },
                )
            }
            // New workspace: a blank name is refused by the registry, and the error is shown honestly.
            if (wsNew) {
                var nm by remember { mutableStateOf("") }
                var ds by remember { mutableStateOf("") }
                var ins by remember { mutableStateOf("") }
                var err by remember { mutableStateOf<String?>(null) }
                AlertDialog(
                    onDismissRequest = { wsNew = false },
                    containerColor = c.surface,
                    shape = RoundedCornerShape(22.dp),
                    title = { Text(tr("New workspace", "\u0645\u0633\u0627\u062d\u0629 \u0639\u0645\u0644 \u062c\u062f\u064a\u062f\u0629"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            DialogField(nm, { nm = it; err = null }, tr("Name", "\u0627\u0644\u0627\u0633\u0645"), minHeight = 48.dp, singleLine = true, label = "new workspace name")
                            DialogField(ds, { ds = it }, tr("Description (optional)", "\u0627\u0644\u0648\u0635\u0641 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), minHeight = 60.dp, singleLine = false, label = "new workspace description")
                            DialogField(ins, { ins = it }, tr("Standing instructions the agent always follows (optional)", "\u062a\u0639\u0644\u064a\u0645\u0627\u062a \u062f\u0627\u0626\u0645\u0629 \u064a\u062a\u0628\u0639\u0647\u0627 \u0627\u0644\u0648\u0643\u064a\u0644 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), minHeight = 100.dp, singleLine = false, label = "new workspace instructions")
                            if (err != null) Text(err!!, fontSize = 13.sp, color = c.danger)
                        }
                    },
                    confirmButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { wsNew = false }) { Text(tr("Cancel", "\u0625\u0644\u063a\u0627\u0621"), color = c.textSub) }
                            TextButton(onClick = {
                                val created = AppGraph.workspaces.create(nm, ds, ins)
                                if (created == null) {
                                    err = tr("A name is required", "\u0627\u0644\u0627\u0633\u0645 \u0645\u0637\u0644\u0648\u0628")
                                } else {
                                    refreshWorkspaces()
                                    wsNew = false
                                }
                            }) { Text(tr("Create", "\u0625\u0646\u0634\u0627\u0621"), color = c.accent) }
                        }
                    },
                )
            }
            }

            Section(tr("Legal", "قانوني"))
            Group {
                SubRow(
                    tr("Open-source licenses", "تراخيص المصادر المفتوحة"),
                    tr("Libraries bundled in this app", "المكتبات المدمجة في التطبيق"),
                    onClick = { licensesOpen = true },
                    first = true,
                )
            }

            Section(tr("Shizuku power layer", "طبقة قوة Shizuku"))
            Group {
                SwitchRow(
                    tr("Shizuku power tools", "أدوات Shizuku المتقدمة"),
                    "",
                    shizukuEnabled,
                    first = true,
                ) { enabled ->
                    scope.launch {
                        settings.setToolEnabled(ToolCapability.SHIZUKU_POWER, enabled)
                        if (enabled) {
                            withContext(Dispatchers.IO) {
                                shizukuExecutor.requestPermissionIfNeeded()
                                shizukuConnected = shizukuExecutor.isAvailable()
                            }
                        }
                    }
                }
                RowDivider(false)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("shizuku_status_row")
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tr("Shizuku service status", "حالة خدمة Shizuku"), fontSize = 14.5.sp, color = c.text)
                        Text(
                            when (shizukuConnected) {
                                true -> tr("Connected", "متصل")
                                false -> tr("Disconnected", "غير متصل")
                                null -> tr("Checking Shizuku…", "جارٍ الفحص…")
                            },
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = if (shizukuConnected == true) c.success else c.textSub,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    PuButton(
                        tr("Authorize", "تفويض"),
                        {
                            scope.launch {
                                val msg = withContext(Dispatchers.IO) {
                                    val backend = com.lamsa.agent.control.ShizukuBackend(shizukuExecutor) { shizukuEnabled }
                                    val result = backend.recover()
                                    shizukuConnected = shizukuExecutor.isAvailable()
                                    result
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        Modifier.testTag("shizuku_authorize_button"),
                        kind = ButtonKind.OUTLINE,
                        height = 36.dp,
                        radius = 12.dp,
                        fontSize = 12,
                    )
                }
            }
            }
        }
    }
    if (themeDialog) {
        AlertDialog(
            onDismissRequest = { themeDialog = false },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("Theme", "المظهر"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Column {
                    for ((mode, label) in THEME_OPTIONS) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(selected = mode == theme, role = Role.RadioButton) {
                                    scope.launch { settings.setThemeMode(mode) }
                                    themeDialog = false
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PuRadio(mode == theme)
                            Spacer(Modifier.width(12.dp))
                            Text(label, fontSize = 15.sp, color = c.text)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { themeDialog = false }) { Text(tr("Close", "إغلاق"), color = c.text) }
            },
        )
    }

    if (langDialog) {
        AlertDialog(
            onDismissRequest = { langDialog = false },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("Language", "اللغة"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Column {
                    for ((key, label) in LANGUAGE_OPTIONS) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(selected = key == currentLanguageKey, role = Role.RadioButton) {
                                    applyLanguageChoice(context, key)
                                    langDialog = false
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PuRadio(key == currentLanguageKey)
                            Spacer(Modifier.width(12.dp))
                            Text(label, fontSize = 15.sp, color = c.text)
                        }
                    }
                }
            },
            confirmButton = {},
        )
    }
    choice?.let { open ->
        val close = { choice = null }
        when (open) {
            Choice.RETENTION -> ChoiceDialog(
                tr("Keep chat history", "الاحتفاظ بسجل المحادثات"), RETENTION_LABELS, retention, close,
                note = tr("Chats older than this, counted from the last message, are cleared every day. Deleted chats can't be restored.", "تُحذف المحادثات الأقدم من هذه المدة تلقائياً ولا يمكن استعادتها."),
            ) { v ->
                scope.launch {
                    val shorter = v > 0 && (retention <= 0 || v < retention)
                    val count = if (shorter) countExpired(v) else 0
                    if (count > 0) shorten = v to count else settings.setRetentionDays(v)
                }
            }
            Choice.ASSIST -> ChoiceDialog(
                tr("Press and hold side button", "الضغط المطول على الزر الجانبي"), ASSIST_LABELS, assistAction, close,
                note = tr("‘Ideas for this screen’ sends the text on screen to a light model, which suggests things to do. Nothing happens before you press.", "يرسل نص الشاشة لنموذج خفيف لاقتراح إجراءات. لا يحدث شيء قبل الضغط."),
            ) { v -> scope.launch { settings.setAssistAction(v) } }
            Choice.SPEED -> ChoiceDialog(
                tr("Control speed", "سرعة التحكم"), SPEED_LABELS, speed, close,
                note = tr("How long it waits for the screen to change. If it keeps mis-tapping on a slow phone or app, try ‘Slow’.", "مدة الانتظار لتغيّر الشاشة. جرّب «بطيء» على الأجهزة البطيئة."),
            ) { v -> scope.launch { settings.setControlSpeed(v) } }
            Choice.SUMMARY -> ChoiceDialog(
                tr("Daily summary", "الملخص اليومي"), SUMMARY_OPTIONS.map { it to summaryLabel(it) }, summaryMinute, close,
                note = tr("Counts the day's notifications as replies, money and parcels.", "يجمع إشعارات اليوم كالردود والمدفوعات والطرود."),
            ) { v -> scope.launch { settings.setSummaryMinute(v) } }
            Choice.QUIET -> ChoiceDialog(
                tr("Quiet hours", "ساعات الهدوء"), QUIET_OPTIONS.map { it to quietLabel(it) }, if (quiet.on) quiet else QUIET_OPTIONS.first(), close,
                note = tr("During this time, Lamsa notifications arrive without sound or vibration.", "خلال هذا الوقت تصل إشعارات لمسة بدون صوت أو اهتزاز."),
            ) { v -> scope.launch { settings.setQuietHours(v) } }
            Choice.FONT -> ChoiceDialog(tr("Text size", "حجم الخط"), FONT_LABELS, fontSize, close) { v -> scope.launch { settings.setFontSize(v) } }
            Choice.UNFOLDED -> ChoiceDialog(tr("On the unfolded screen", "على الشاشة المفتوحة"), UNFOLDED_LABELS, unfolded, close) { v -> scope.launch { settings.setUnfoldedLayout(v) } }
            Choice.VOICE -> ChoiceDialog(tr("Speak by voice", "التحدث بالصوت"), VOICE_LABELS, voice, close) { v -> scope.launch { settings.setVoiceLanguage(v) } }
            Choice.AUTONOMY -> ChoiceDialog(
                tr("Autonomy level", "مستوى الاستقلالية"),
                AUTONOMY_LEVEL_LABELS,
                autonomyLevel,
                close,
                note = tr(
                    "Guided asks before local changes. Autonomous may perform reversible local work. Full Power-User reduces routine prompts. All modes keep critical confirmations and Android permissions.",
                    "الوضع الموجّه يطلب التأكيد قبل التغييرات المحلية. المستقل ينفّذ التغييرات القابلة للعكس. والتحكم المتقدم يقلل الأسئلة الروتينية. تبقى التأكيدات الحساسة وأذونات Android إلزامية في جميع الأوضاع.",
                ),
            ) { level -> scope.launch { settings.setUserAutonomyLevel(level) } }
            Choice.SCREEN -> ChoiceDialog(
                tr("Screen content sent to the model", "محتوى الشاشة المرسل للنموذج"), SCREEN_LABELS, screenContent, close,
                note = tr("With ‘Text only’, no screenshots are sent, just the text and structure of the screen.", "عند اختيار نص فقط لا تُرسل لقطات الشاشة بل النص والبنية فقط."),
            ) { v -> scope.launch { settings.setScreenContent(v) } }
        }
    }
    if (skillsDialog) {
        var query by remember { mutableStateOf("") }
        var skillUrl by remember { mutableStateOf("") }
        var installMsg by remember { mutableStateOf<String?>(null) }
        var installedTick by remember { mutableStateOf(0) }
        var expandedSlug by remember { mutableStateOf<String?>(null) }
        val filtered = remember(query) { com.lamsa.agent.skills.GitHubSkillSourceRegistry.search(query).take(12) }
        val installedSkills = remember(installedTick) { com.lamsa.agent.skills.GitHubSkillSourceRegistry.listInstalledSkills(context.filesDir) }
        AlertDialog(
            onDismissRequest = { skillsDialog = false },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    tr("Skills Vault") + " · ${installedSkills.size} " + tr("installed") +
                        " · ${com.lamsa.agent.skills.GitHubSkillSourceRegistry.SOURCES.size} " + tr("available"),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompatibleField(query, { query = it }, tr("Search anthropics/skills, pdf, kotlin…", "ابحث في anthropics/skills أو pdf…"), secret = false)
                    CompatibleField(
                        skillUrl,
                        { skillUrl = it; installMsg = null },
                        tr("GitHub link to a SKILL.md or a repo", "رابط GitHub لمهارة أو مستودع"),
                        secret = false,
                    )
                    Text(
                        tr("Install from link", "ثبّت من الرابط"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accentText,
                        modifier = Modifier.clickable(role = Role.Button, enabled = skillUrl.isNotBlank()) {
                            scope.launch {
                                val outcome = com.lamsa.agent.skills.GitHubSkillSourceRegistry.installFromUserUrl(
                                    skillUrl,
                                    context.filesDir,
                                    http,
                                )
                                installMsg = outcome.message
                                if (outcome.ok) {
                                    skillUrl = ""
                                    installedTick++
                                }
                            }
                        },
                    )
                    installMsg?.let { Text(it, fontSize = 12.sp, color = c.accentText) }
                    Column(
                        Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (installedSkills.isNotEmpty()) {
                            Text(
                                tr("Installed", "مثبتة"),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.textSub,
                            )
                            for (inst in installedSkills) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.bg)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("/${inst.slug} · ${inst.title}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
                                        Text(inst.description, fontSize = 11.5.sp, color = c.textSub, maxLines = 1)
                                    }
                                    Text(
                                        tr("Update", "تحديث"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.accentText,
                                        modifier = Modifier.clickable(role = Role.Button) {
                                            val source = com.lamsa.agent.skills.GitHubSkillSourceRegistry.SOURCES.firstOrNull { it.slug == inst.slug }
                                            if (source == null) {
                                                installMsg = "/${inst.slug} has no remote source to update from; it stays as installed."
                                            } else scope.launch {
                                                val outcome = com.lamsa.agent.skills.GitHubSkillSourceRegistry.updateSkill(source, context.filesDir, http)
                                                installMsg = outcome.message
                                                if (outcome.updated) installedTick++
                                            }
                                        },
                                    )
                                    Text(
                                        tr("Uninstall", "إزالة"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.danger,
                                        modifier = Modifier.clickable(role = Role.Button) {
                                            val removed = com.lamsa.agent.skills.GitHubSkillSourceRegistry.deleteSkill(inst.slug, context.filesDir)
                                            installMsg = if (removed) "Uninstalled /${inst.slug}." else "Could not uninstall /${inst.slug}."
                                            if (removed) installedTick++
                                        },
                                    )
                                }
                            }
                        }
                        val installedSlugs = installedSkills.map { it.slug }.toSet()
                        for (src in filtered.filterNot { it.slug in installedSlugs }) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.bg)
                                    .clickable(role = Role.Button) {
                                        expandedSlug = if (expandedSlug == src.slug) null else src.slug
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text("/${src.slug} · ${src.title}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
                                        Text("${src.repo} — ${src.summary}", fontSize = 11.5.sp, color = c.textSub, maxLines = 2)
                                    }
                                    Text(
                                        tr("Install", "تثبيت"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.accentText,
                                        modifier = Modifier.clickable(role = Role.Button) {
                                            scope.launch {
                                                val outcome = com.lamsa.agent.skills.GitHubSkillSourceRegistry.installSkill(src, context.filesDir, http)
                                                installMsg = outcome.message
                                                if (outcome.ok) installedTick++
                                            }
                                        },
                                    )
                                }
                                if (expandedSlug == src.slug) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        tr("Category", "التصنيف") + ": ${src.category} · ${tr("Source", "المصدر")}: ${src.repo} (${src.branch}) · ${src.skillPath}",
                                        fontSize = 11.sp,
                                        color = c.textSub,
                                    )
                                    if (src.keywords.isNotEmpty()) {
                                        Text(
                                            tr("Keywords", "الكلمات المفتاحية") + ": ${src.keywords.joinToString(", ")}",
                                            fontSize = 11.sp,
                                            color = c.textSub,
                                        )
                                    }
                                    Text(
                                        tr(
                                            "Install fetches the real SKILL.md, verifies its structure and rejects unsafe content before anything is written.",
                                            "التثبيت يجلب SKILL.md الحقيقي ويتحقق من بنيته ويرفض المحتوى الخطِر قبل كتابة أي شيء.",
                                        ),
                                        fontSize = 11.sp,
                                        color = c.textSub,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { skillsDialog = false }) { Text(tr("Done", "تم"), color = c.text) }
            },
        )
    }
    shorten?.let { (days, count) ->
        AlertDialog(
            onDismissRequest = { shorten = null },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("Delete $count chats?", "حذف $count محادثة؟"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Text(
                    tr("Shortening the retention to ‘${label(RETENTION_LABELS, days)}’ deletes $count older chats right away. This can't be undone.", "تقليص مدة الاحتفاظ إلى «${label(RETENTION_LABELS, days)}» يحذف $count محادثة قديمة فوراً ولا يمكن التراجع."),
                    fontSize = 14.sp, lineHeight = 20.sp, color = c.textSub,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    shorten = null
                    scope.launch { settings.setRetentionDays(days) }
                }) { Text(tr("Delete and change", "حذف وتغيير"), color = c.danger, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
            },
            dismissButton = {
                TextButton(onClick = { shorten = null }) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
            },
        )
    }
    if (deleteAllDialog) {
        DeleteDialog(
            title = tr("Delete all chats and memory?", "حذف جميع المحادثات والذاكرة؟"),
            body = tr("Saved chats and messages, memories, app tips, 'About me', notification history, routines and usage will all be deleted. ", "سيتم حذف المحادثات والذكريات ونصائح التطبيقات وملخص الإشعارات والروتينات والاستخدام بالكامل. ") +
                tr("This can't be undone. Sign-ins for connected services stay (you can disconnect them on the Connections screen).", "لا يمكن التراجع عن هذا الإجراء. تبقى جلسات الخدمات المتصلة كما هي."),
            confirm = tr("Delete all", "حذف الكل"),
            onConfirm = {
                deleteAllDialog = false
                scope.launch {
                    val line = onDeleteAll()
                    Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { deleteAllDialog = false },
        )
    }
    if (styleDialog) {
        StyleDialog(memory.personalization, onSave = { p -> scope.launch { settings.setPersonalization(p) } }, onDismiss = { styleDialog = false })
    }
    if (aboutDialog) {
        AboutDialog(memory.personalization.about, onSave = { text ->
            scope.launch { settings.setPersonalization(memory.personalization.copy(about = text)) }
        }, onDismiss = { aboutDialog = false })
    }
}

/** What the settings screen shows and changes about memory and personalization. */
data class MemorySettings(
    val enabled: Boolean = true,
    val autoRemember: Boolean = true,
    val count: Int = 0,
    val personalization: Personalization = Personalization(),
)

/** Board Settings' sub line. */
fun styleSummary(p: Personalization): String =
    listOfNotNull(
        p.callName.trim().takeIf { it.isNotEmpty() }?.let { "‘$it’" },
        if (p.polite) tr("Formal", "رسمي") else tr("Casual", "ودّي"),
        p.length.label,
    ).joinToString(" · ")

@Composable
private fun SubRow(title: String, sub: String, onClick: () -> Unit, first: Boolean = false) {
    val c = pu
    RowDivider(first)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = c.text)
            Text(sub, fontSize = 12.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", fontSize = 13.5.sp, color = c.textSub)
    }
}

@Composable
private fun LinkRow(title: String, sub: String, onClick: () -> Unit) {
    val c = pu
    RowDivider(false)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PuIcons.Language, contentDescription = null, tint = c.textSub, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = c.text)
            Text(sub, fontSize = 12.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(PuIcons.External, contentDescription = tr("Opens in your browser"), tint = c.textSub, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun DialogField(value: String, onChange: (String) -> Unit, placeholder: String, minHeight: Dp, singleLine: Boolean, label: String) {
    val c = pu
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .border(1.dp, c.inputBorder, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, fontSize = 15.sp, color = c.textSub)
        BasicTextField(
            value,
            onChange,
            singleLine = singleLine,
            textStyle = TextStyle(fontFamily = PlexSans, fontSize = 15.sp, lineHeight = 22.sp, color = c.text),
            cursorBrush = SolidColor(c.accent),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

@Composable
private fun StyleDialog(initial: Personalization, onSave: (Personalization) -> Unit, onDismiss: () -> Unit) {
    val c = pu
    var name by rememberSaveable { mutableStateOf(initial.callName) }
    var polite by rememberSaveable { mutableStateOf(initial.polite) }
    var length by rememberSaveable { mutableStateOf(initial.length) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(tr("Tone and name", "الأسلوب والاسم"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Name to call you", "الاسم الذي أناديك به"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.textSub)
                DialogField(name, { name = it.take(30) }, tr("e.g. Alex", "مثال: محمد"), 48.dp, singleLine = true, label = tr("Name to call you", "الاسم"))
                Text(tr("Tone", "الأسلوب"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.textSub)
                Segmented(listOf(true to tr("Formal", "رسمي"), false to tr("Casual", "ودّي")), polite, { polite = it })
                Text(tr("Answer length", "طول الإجابة"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.textSub)
                Segmented(AnswerLength.entries.map { it to it.label }, length, { length = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(initial.copy(callName = name.trim(), polite = polite, length = length))
                onDismiss()
            }) { Text(tr("Save", "حفظ"), color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
        },
    )
}

@Composable
private fun AboutDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val c = pu
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(tr("Tell me about you", "أخبرني عنك"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Always used when answering. Write only what you want me to know, like your job, where you live or your interests.", "يُستخدم دائماً أثناء الرد. اكتب فقط ما تريد مني معرفته كعملك ومكان إقامتك واهتماماتك."), fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub)
                DialogField(
                    text,
                    { text = it.take(Personalization.ABOUT_MAX) },
                    tr("e.g. I work as a developer in Seattle. I hike on weekends.", "مثال: أعمل مطور تطبيقات وأهتم بالذكاء الاصطناعي."),
                    140.dp,
                    singleLine = false,
                    label = tr("About you", "نبذة عنك"),
                )
                Text(
                    "${text.length} / ${Personalization.ABOUT_MAX}",
                    Modifier.fillMaxWidth(),
                    style = MonoStyle,
                    fontSize = 12.sp,
                    color = c.textSub,
                    textAlign = TextAlign.End,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(text.trim())
                onDismiss()
            }) { Text(tr("Save", "حفظ"), color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
        },
    )
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        Modifier.padding(start = 6.dp, end = 6.dp, top = 18.dp, bottom = 6.dp),
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Bold,
        color = pu.textSub,
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(pu.surface).border(1.dp, pu.line, shape),
        content = content,
    )
}

@Composable
private fun RowDivider(first: Boolean) {
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(pu.lineSoft))
}

/** A row with its current value on the right; [sub] goes under the title, [dot] before the value, [mono] for times. */
@Composable
private fun ValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    first: Boolean = false,
    sub: String? = null,
    dot: Color? = null,
    mono: Boolean = false,
) {
    val c = pu
    RowDivider(first)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = c.text)
            if (sub != null) Text(sub, fontSize = 12.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(dot))
            Spacer(Modifier.width(6.dp))
        }
        Text(value, style = if (mono) MonoStyle else TextStyle.Default, fontSize = 13.5.sp, color = c.textSub)
        Text(" ›", fontSize = 13.5.sp, color = c.textSub)
    }
}

/** Said wherever the ChatGPT plan is offered: a routine runs on its own schedule, with nobody tapping. */
internal fun backgroundUseNote(): String =
    tr("Routines can also run in the background and use your plan without you tapping anything.", "يمكن للروتينات العمل في الخلفية واستخدام خطتك تلقائياً.")

/** Phone permissions page: each permission with what it is for and the way to grant it. */
@Composable
private fun PermissionsPage(
    permissions: List<PermissionStatus>,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val c = pu
    val context = LocalContext.current
    Column(modifier.fillMaxSize().background(c.bg)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(PuIcons.Back, tr("Back", "رجوع"), onBack)
            Text(tr("Phone permissions", "أذونات الهاتف"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, textAlign = TextAlign.Center)
            TextButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_permissions_button")) {
                Text(tr("Refresh", "تحديث"), fontSize = 13.sp, color = c.accentText)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        ) {
            Group {
                permissions.forEachIndexed { i, p ->
                    PermissionRow(
                        p = p,
                        first = i == 0,
                        onOpen = { Permissions.open(context, p.key) },
                        onOpenAppInfo = if (p.key == PermissionKey.ACCESSIBILITY && !p.granted) {
                            { Permissions.openAppInfo(context) }
                        } else null,
                    )
                }
            }
        }
    }
}

/** A choice list in a dialog: picking one saves it and closes; [note] explains the setting under the title. */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onDismiss: () -> Unit,
    note: String? = null,
    onSelect: (T) -> Unit,
) {
    val c = pu
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (note != null) {
                    Text(note, Modifier.padding(bottom = 8.dp), fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub)
                }
                for ((value, label) in options) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(selected = value == selected, role = Role.RadioButton) {
                                onSelect(value)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PuRadio(value == selected)
                        Spacer(Modifier.width(12.dp))
                        Text(label, fontSize = 15.sp, color = c.text)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close", "إغلاق"), color = c.text) }
        },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    sub: String,
    checked: Boolean,
    first: Boolean = false,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val c = pu
    RowDivider(first)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = c.text)
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 12.5.sp, color = c.textSub)
            }
        }
        PuSwitch(checked, onChange, title, enabled = enabled)
    }
}

@Composable
private fun PermissionRow(
    p: PermissionStatus,
    first: Boolean,
    onOpen: () -> Unit,
    onOpenAppInfo: (() -> Unit)? = null,
) {
    val c = pu
    val fullyAvailable = p.granted && !p.needsAttention
    RowDivider(first)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (fullyAvailable) PuIcons.Check else PuIcons.Alert,
                contentDescription = if (fullyAvailable) tr("Allowed", "مسموح") else tr("Needs attention", "يتطلب الانتباه"),
                tint = if (fullyAvailable) c.success else c.accentText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, fontSize = 15.sp, color = c.text)
                Text(
                    if (fullyAvailable) tr("Allowed · ${p.purpose}", "مسموح · ${p.purpose}") else p.purpose,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = c.textSub,
                )
            }
            Spacer(Modifier.width(8.dp))
            PuButton(
                tr("Open", "فتح"),
                onOpen,
                Modifier.testTag("permission_open_${p.key.name.lowercase()}"),
                kind = if (fullyAvailable) ButtonKind.OUTLINE else ButtonKind.PRIMARY,
                height = 36.dp,
                radius = 12.dp,
                fontSize = 13,
            )
        }
        val hint = p.hint
        if (hint != null && (!fullyAvailable || p.key == PermissionKey.ASSISTANT)) {
            Text(
                hint,
                Modifier
                    .padding(start = 28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.sunken)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.text2,
            )
        }
        if (onOpenAppInfo != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PuButton(
                    tr("Allow restricted settings", "السماح بالإعدادات المقيدة"),
                    onOpenAppInfo,
                    Modifier.weight(1f).testTag("allow_restricted_settings_button"),
                    kind = ButtonKind.PRIMARY,
                    height = 38.dp,
                    radius = 12.dp,
                    fontSize = 12,
                )
                PuButton(
                    tr("Accessibility", "إمكانية الوصول"),
                    onOpen,
                    Modifier.testTag("open_accessibility_button"),
                    kind = ButtonKind.OUTLINE,
                    height = 38.dp,
                    radius = 12.dp,
                    fontSize = 12,
                )
            }
        }
    }
}

/** WP-6: the saved per-model profiles sub-screen (settings inside settings). */
@Composable
private fun ModelProfilesPage(
    settings: SettingsStore,
    profiles: List<ModelProfile>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    val scope = rememberCoroutineScope()
    val authMode by settings.authMode.collectAsState(AuthMode.CHATGPT)
    val compatibleBase by settings.compatibleBaseUrl.collectAsState("")
    var editing by remember { mutableStateOf<ModelProfile?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().background(c.bg)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(PuIcons.Back, tr("Back", "\u0631\u062c\u0648\u0639"), onBack)
            Text(
                tr("Saved model profiles", "\u0627\u0644\u0645\u0644\u0641\u0627\u062a \u0627\u0644\u0634\u062e\u0635\u064a\u0629 \u0644\u0644\u0645\u0648\u062f\u064a\u0644\u0627\u062a"),
                Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        ) {
            if (profiles.isEmpty()) {
                Text(
                    tr(
                        "A profile keeps one model's own API key, endpoint, temperature, thinking level, token limit and system prompt, so switching models never loses them.",
                        "\u064a\u062d\u0641\u0638 \u0627\u0644\u0645\u0644\u0641 \u0627\u0644\u0634\u062e\u0635\u064a \u0644\u0643\u0644 \u0645\u0648\u062f\u064a\u0644 \u0645\u0641\u062a\u0627\u062d\u0647 \u0648\u0639\u0646\u0648\u0627\u0646\u0647 \u0648\u062d\u0631\u0627\u0631\u062a\u0647 \u0648\u0645\u0633\u062a\u0648\u0649 \u0627\u0644\u062a\u0641\u0643\u064a\u0631 \u0648\u062d\u062f \u0627\u0644\u0645\u0642\u0627\u0637\u0639 \u0648\u0646\u0637\u0642 \u0627\u0644\u0646\u0638\u0627\u0645\u060c \u0641\u0644\u0627 \u062a\u0641\u0642\u062f \u0634\u064a\u0626\u064b\u0627 \u0639\u0646\u062f \u062a\u063a\u064a\u064a\u0631 \u0627\u0644\u0645\u0648\u062f\u064a\u0644.",
                    ),
                    Modifier.padding(bottom = 12.dp),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = c.textSub,
                )
            }
            Group {
                profiles.forEachIndexed { i, p ->
                    SubRow(p.label.ifBlank { p.id.substringAfter('|') }, profileSummary(p), onClick = { editing = p }, first = i == 0)
                }
            }
            PuButton(tr("Add profile", "\u0625\u0636\u0627\u0641\u0629 \u0645\u0644\u0641"), { adding = true }, Modifier.fillMaxWidth().padding(top = 12.dp))
        }
    }
    if (adding || editing != null) {
        ProfileEditDialog(
            initial = editing,
            authMode = authMode,
            defaultBaseUrl = compatibleBase,
            onSave = { profile, key ->
                scope.launch { settings.saveModelProfile(profile, key) }
                adding = false
                editing = null
            },
            onDelete = {
                val id = editing?.id
                if (id != null) scope.launch { settings.deleteModelProfile(id) }
                editing = null
            },
            onDismiss = { adding = false; editing = null },
        )
    }
}

private fun profileSummary(p: ModelProfile): String {
    val parts = buildList {
        p.baseUrl.takeIf { it.isNotBlank() }?.let { add(it.removePrefix("https://")) }
        p.temperature?.let { add("T=$it") }
        p.effort?.let { add(it) }
        p.maxTokens?.let { add("$it tok") }
        if (p.systemPrompt.isNotBlank()) add(tr("custom prompt", "\u0646\u0637\u0642 \u0645\u062e\u0635\u0635"))
    }
    return parts.joinToString(" \u00b7 ").ifEmpty { tr("No overrides", "\u0628\u062f\u0648\u0646 \u062a\u062e\u0635\u064a\u0635\u0627\u062a") }
}

/** Add or edit one per-model profile: key, endpoint, temperature, thinking level, tokens and system prompt. */
@Composable
private fun ProfileEditDialog(
    initial: ModelProfile?,
    authMode: AuthMode,
    defaultBaseUrl: String,
    onSave: (ModelProfile, String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var model by remember(initial) { mutableStateOf(initial?.id?.substringAfter('|', "") ?: "") }
    var baseUrl by remember(initial) { mutableStateOf(initial?.baseUrl?.takeIf { it.isNotBlank() } ?: defaultBaseUrl) }
    var apiKey by remember(initial) { mutableStateOf("") }
    var temperature by remember(initial) { mutableStateOf(initial?.temperature?.toString() ?: "") }
    var maxTokens by remember(initial) { mutableStateOf(initial?.maxTokens?.toString() ?: "") }
    var effort by remember(initial) { mutableStateOf(initial?.effort ?: "") }
    var systemPrompt by remember(initial) { mutableStateOf(initial?.systemPrompt ?: "") }
    val effortCycle = listOf("", "low", "medium", "high")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                if (initial == null) tr("Add profile", "\u0625\u0636\u0627\u0641\u0629 \u0645\u0644\u0641") else tr("Edit profile", "\u062a\u0639\u062f\u064a\u0644 \u0627\u0644\u0645\u0644\u0641"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogField(model, { model = it.trim() }, tr("Model id (required)", "\u0645\u0639\u0631\u0651\u0641 \u0627\u0644\u0645\u0648\u062f\u064a\u0644 (\u0645\u0637\u0644\u0648\u0628)"), 46.dp, true, "model id")
                if (authMode == AuthMode.COMPATIBLE) {
                    DialogField(baseUrl, { baseUrl = it.trim() }, tr("Base URL https://\u2026", "\u0627\u0644\u0639\u0646\u0648\u0627\u0646 https://\u2026"), 46.dp, true, "base url")
                }
                DialogField(label, { label = it.trim() }, tr("Display name (optional)", "\u0627\u0633\u0645 \u0627\u0644\u0639\u0631\u0636 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), 46.dp, true, "display name")
                DialogField(apiKey, { apiKey = it }, tr("API key (stored encrypted)", "\u0645\u0641\u062a\u0627\u062d API (\u064a\u062e\u0632\u0646 \u0645\u0634\u0641\u0631\u064b\u0627)"), 46.dp, true, "api key")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        DialogField(temperature, { temperature = it.trim() }, tr("Temp 0.0\u20132.0", "\u0627\u0644\u062d\u0631\u0627\u0631\u0629 0.0\u20132.0"), 46.dp, true, "temperature")
                    }
                    Box(Modifier.weight(1f)) {
                        DialogField(maxTokens, { maxTokens = it.trim() }, tr("Max tokens", "\u0623\u0642\u0635\u0649 \u0645\u0642\u0627\u0637\u0639"), 46.dp, true, "max tokens")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Thinking level", "\u0645\u0633\u062a\u0648\u0649 \u0627\u0644\u062a\u0641\u0643\u064a\u0631"), Modifier.weight(1f), fontSize = 14.sp, color = c.text)
                    PuButton(
                        effort.ifBlank { tr("Default", "\u0627\u0641\u062a\u0631\u0627\u0636\u064a") },
                        {
                            val currentIndex = effortCycle.indexOf(effort).takeIf { it >= 0 } ?: 0
                            effort = effortCycle[(currentIndex + 1).coerceAtMost(effortCycle.lastIndex)]
                        },
                        kind = ButtonKind.OUTLINE,
                        height = 38.dp,
                        radius = 10.dp,
                        fontSize = 13,
                    )
                }
                DialogField(systemPrompt, { systemPrompt = it }, tr("System prompt override (optional)", "\u0646\u0637\u0642 \u0627\u0644\u0646\u0638\u0627\u0645 (\u0627\u062e\u062a\u064a\u0627\u0631\u064a)"), 90.dp, false, "system prompt")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PuButton(
                        tr("Save", "\u062d\u0641\u0638"),
                        {
                            onSave(
                                ModelProfile(
                                    id = ModelProfiles.id(
                                        authMode.name,
                                        if (authMode == AuthMode.COMPATIBLE) baseUrl else "",
                                        model,
                                    ),
                                    label = label.trim(),
                                    baseUrl = baseUrl.trim(),
                                    temperature = temperature.trim().toFloatOrNull()?.coerceIn(0f, 2f),
                                    effort = effort.takeIf { it.isNotBlank() },
                                    maxTokens = maxTokens.trim().toIntOrNull()?.coerceIn(256, 65_536),
                                    systemPrompt = systemPrompt.trim(),
                                ),
                                apiKey.takeIf { it.isNotBlank() },
                            )
                        },
                        Modifier.weight(1f),
                        enabled = model.isNotBlank(),
                    )
                    if (initial != null) {
                        PuButton(tr("Delete", "\u062d\u0630\u0641"), onDelete, Modifier.weight(1f), kind = ButtonKind.DANGER)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close", "\u0625\u063a\u0644\u0627\u0642"), color = c.text, fontSize = 15.sp) } },
    )
}


/** The Settings hub's pages; each opens as a subpage with its own remembered scroll position. */
internal enum class SettingsPage(val titleEn: String) {
    MODELS("Models & providers"),
    MEMORY("Memory & personalization"),
    PHONE("Phone control"),
    NOTIFY("Notifications and routines"),
    CONNECTORS("Connectors & tools"),
    APPEARANCE("Appearance & language"),
    PRIVACY("Privacy & data"),
    ADVANCED("Advanced"),
}

/** The Settings main page: compact section cards without a search bar or summary lines (Q62, Q63). */
@Composable
private fun SettingsHub(
    onOpen: (SettingsPage) -> Unit,
    scrollState: androidx.compose.foundation.ScrollState,
    accountLine: String,
    modelLine: String,
    connectorsLine: String,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = listOf(
        tr("Intelligence", "الذكاء") to listOf(SettingsPage.MODELS, SettingsPage.MEMORY),
        tr("Device", "الجهاز") to listOf(SettingsPage.PHONE, SettingsPage.NOTIFY, SettingsPage.CONNECTORS),
        tr("App", "التطبيق") to listOf(SettingsPage.APPEARANCE, SettingsPage.PRIVACY, SettingsPage.ADVANCED),
    )
    val needle = query.trim().lowercase()
    val visibleGroups = groups.mapNotNull { (title, pages) ->
        val matches = pages.filter { page ->
            val search = (page.titleEn + " " + settingsPageSummary(page) + " " + settingsPageKeywords(page)).lowercase()
            needle.isBlank() || search.contains(needle)
        }
        if (matches.isEmpty()) null else title to matches
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val overviewShape = RoundedCornerShape(17.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(overviewShape)
                .background(pu.surface)
                .border(1.dp, pu.line, overviewShape)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(
                    Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(pu.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PuIcons.Gear, contentDescription = null, tint = pu.accentText, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tr("Lamsa configuration", "إعدادات لمسة"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                    Text(tr("Account and runtime overview", "ملخص الحساب والنموذج الحالي"), fontSize = 11.5.sp, color = pu.textSub)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(pu.line))
            OverviewValueRow(tr("Account", "الحساب"), accountLine)
            OverviewValueRow(tr("Active model", "النموذج النشط"), modelLine)
            if (connectorsLine.isNotBlank()) OverviewValueRow(tr("Connections", "الاتصالات"), connectorsLine)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(15.dp))
                .background(pu.surface)
                .border(1.dp, pu.line, RoundedCornerShape(15.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(PuIcons.Search, contentDescription = null, tint = pu.textSub, modifier = Modifier.size(17.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = pu.text),
                cursorBrush = SolidColor(pu.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(tr("Search settings, tools, privacy…", "ابحث في الإعدادات والأدوات والخصوصية…"), fontSize = 13.5.sp, color = pu.textSub)
                    }
                    inner()
                },
            )
            if (query.isNotBlank()) {
                Text(
                    tr("Clear", "مسح"),
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { query = "" }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pu.accentText,
                )
            }
        }
        Text(
            tr("Every control is grouped by what it changes. Search by feature or purpose.", "كل إعداد مصنّف حسب وظيفته. ابحث باسم الميزة أو الغرض منها."),
            Modifier.padding(horizontal = 3.dp),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = pu.textSub,
        )
        if (visibleGroups.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(pu.surface)
                    .border(1.dp, pu.line, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(tr("No matching settings", "لا توجد إعدادات مطابقة"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pu.text)
                Text(tr("Try a shorter term such as model, memory, privacy or phone.", "جرّب كلمة أقصر مثل النموذج أو الذاكرة أو الخصوصية أو الهاتف."), fontSize = 12.5.sp, color = pu.textSub)
            }
        } else {
            for ((groupTitle, groupPages) in visibleGroups) {
                Section(groupTitle)
                Group {
                    groupPages.forEachIndexed { i, page ->
                        HubCard(page, first = i == 0, onClick = { onOpen(page) })
                    }
                }
            }
        }
    }
}

private fun settingsPageSummary(page: SettingsPage): String = when (page) {
    SettingsPage.MODELS -> tr("Models, providers, reasoning, web search and response style", "النماذج ومزوّدو الخدمة والتفكير والبحث وأسلوب الرد")
    SettingsPage.MEMORY -> tr("Saved context, personalization and conversation retention", "السياق المحفوظ والتخصيص والاحتفاظ بالمحادثات")
    SettingsPage.PHONE -> tr("Permissions, accessibility and safe device actions", "الأذونات وإمكانية الوصول وتنفيذ إجراءات الهاتف بأمان")
    SettingsPage.NOTIFY -> tr("Daily briefings, alerts, quiet hours and routines", "الملخصات اليومية والتنبيهات وساعات الهدوء والروتينات")
    SettingsPage.CONNECTORS -> tr("Google accounts, MCP servers and connected tools", "حسابات Google وخوادم MCP والأدوات المتصلة")
    SettingsPage.APPEARANCE -> tr("Theme, language, typography, voice and layout", "السمة واللغة والخط والصوت وتخطيط الشاشة")
    SettingsPage.PRIVACY -> tr("Data shared with models, exports and deletion", "البيانات التي تشارك مع النماذج والتصدير والحذف")
    SettingsPage.ADVANCED -> tr("Autonomy, capabilities, execution policy and diagnostics", "الاستقلالية والقدرات وسياسة التنفيذ والتشخيص")
}

private fun settingsPageKeywords(page: SettingsPage): String = when (page) {
    SettingsPage.MODELS -> "ai model provider api key token openai gemini claude grok reasoning temperature"
    SettingsPage.MEMORY -> "memory history remember personalization context forget retention"
    SettingsPage.PHONE -> "phone accessibility permission shizuku control device automation"
    SettingsPage.NOTIFY -> "notification reminder routine schedule quiet summary digest"
    SettingsPage.CONNECTORS -> "connector mcp server google drive telegram sync cloud integration"
    SettingsPage.APPEARANCE -> "theme color dark light arabic english language font rtl voice"
    SettingsPage.PRIVACY -> "privacy data export delete erase screen content"
    SettingsPage.ADVANCED -> "advanced autonomy tools capability permissions risk execution developer"
}

@Composable
@Composable
private fun OverviewValueRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, Modifier.width(84.dp), fontSize = 11.5.sp, color = pu.textSub)
        Text(value.ifBlank { tr("Not configured", "غير مهيأ") }, Modifier.weight(1f), fontSize = 12.sp, color = pu.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun HubCard(page: SettingsPage, first: Boolean, onClick: () -> Unit) {
    val c = pu
    val icon = when (page) {
        SettingsPage.MODELS -> PuIcons.Card
        SettingsPage.MEMORY -> PuIcons.Lines
        SettingsPage.PHONE -> PuIcons.Phone
        SettingsPage.NOTIFY -> PuIcons.Calendar
        SettingsPage.CONNECTORS -> PuIcons.Folder
        SettingsPage.APPEARANCE -> PuIcons.Sun
        SettingsPage.PRIVACY -> PuIcons.Shield
        SettingsPage.ADVANCED -> PuIcons.Step
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accentText, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr(page.titleEn), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text(settingsPageSummary(page), fontSize = 11.5.sp, lineHeight = 15.sp, color = c.textSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Icon(PuIcons.ChevronRight, null, tint = c.textSub, modifier = Modifier.size(16.dp))
    }
}
