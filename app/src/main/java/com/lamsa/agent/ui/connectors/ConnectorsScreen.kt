package com.lamsa.agent.ui.connectors

import com.lamsa.agent.phone.Declared
import com.lamsa.agent.i18n.tr
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.connectors.Connectors
import com.lamsa.agent.connectors.GoogleNativeAuth
import com.lamsa.agent.connectors.GoogleOAuth
import com.lamsa.agent.connectors.verificationLabel
import com.lamsa.agent.mcp.McpException
import com.lamsa.agent.mcp.MassiveMcpCatalog
import com.lamsa.agent.mcp.McpCatalogCategory
import com.lamsa.agent.mcp.McpTransportKind
import com.lamsa.agent.mcp.McpPreset
import com.lamsa.agent.mcp.McpServer
import com.lamsa.agent.ui.theme.BrandIconBadge
import com.lamsa.agent.ui.theme.ButtonKind
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.PlexSans
import com.lamsa.agent.ui.theme.PuButton
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.PuSwitch
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch


private data class PhoneSource(val title: String, val state: String?, val granted: Boolean, val open: (Context) -> Unit)

private fun granted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun appDetails(context: Context) =
    open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, tr("Couldn't open the settings screen", "تعذّر فتح شاشة الإعدادات"), Toast.LENGTH_SHORT).show()
    } catch (e: SecurityException) {
        Toast.makeText(context, tr("Couldn't open the settings screen", "تعذّر فتح شاشة الإعدادات"), Toast.LENGTH_SHORT).show()
    }
}

/** The phone sources of board Connectors; each is asked for the first time a tool needs it. */
private fun phoneSources(context: Context): List<PhoneSource> {
    val listeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
    val photos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    val location = granted(context, Manifest.permission.ACCESS_FINE_LOCATION) || granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    // Sources whose permission this build leaves out (see Declared) are not listed.
    return listOfNotNull(
        PhoneSource(tr("Contacts"), null, granted(context, Manifest.permission.READ_CONTACTS), ::appDetails)
            .takeIf { Declared.has(context, Manifest.permission.READ_CONTACTS) },
        PhoneSource(tr("Calendar"), null, granted(context, Manifest.permission.READ_CALENDAR), ::appDetails),
        PhoneSource(tr("SMS", "الرسائل النصية"), null, granted(context, Manifest.permission.READ_SMS), ::appDetails)
            .takeIf { Declared.has(context, Manifest.permission.READ_SMS) },
        PhoneSource(tr("Notifications"), null, listeners.contains(context.packageName + "/")) {
            open(it, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        },
        PhoneSource(tr("Photos"), null, granted(context, photos), ::appDetails),
        PhoneSource(tr("Location", "الموقع"), if (location) tr("While in use", "أثناء الاستخدام") else null, location, ::appDetails),
    )
}

private fun openBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, tr("Couldn't open the browser", "تعذّر فتح المتصفح"), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Board Connectors: phone sources (permission state), accounts (Google; Notion as an MCP preset; Outlook and
 * Spotify not yet available), and MCP servers added by address. [resumeTick] re-reads permission states.
 */
@Composable
fun ConnectorsScreen(connectors: Connectors, resumeTick: Int, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf(phoneSources(context)) }
    LaunchedEffect(resumeTick) { sources = phoneSources(context) }
    LaunchedEffect(Unit) {
        try {
            connectors.store.load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(context, tr("Couldn't read the connector settings", "تعذّرت قراءة إعدادات الموصلات"), Toast.LENGTH_SHORT).show()
        }
    }
    val servers by connectors.store.servers.collectAsState()
    val google by connectors.store.google.collectAsState()
    val status = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var mcpJsonOpen by remember { mutableStateOf(false) }
    var mcpJsonDraft by remember { mutableStateOf("") }
    var googleDialog by remember { mutableStateOf(false) }
    var serverDialog by remember { mutableStateOf<String?>(null) }
    var url by remember { mutableStateOf("") }
    var connectorQuery by remember { mutableStateOf("") }
    val normalizedConnectorQuery = connectorQuery.trim().lowercase()
    fun matchesConnector(vararg values: String?): Boolean =
        normalizedConnectorQuery.isBlank() || values.filterNotNull().any { it.lowercase().contains(normalizedConnectorQuery) }

    fun describe(e: Exception): String = when {
        e is McpException && e.status == 401 -> tr("Sign-in needed")
        else -> e.message ?: tr("Couldn't connect", "تعذّر الاتصال")
    }

    /** Runs [block] as the one connector action in progress ([key] shows its spinner). */
    fun act(key: String, block: suspend () -> Unit) {
        if (job != null) return
        busy = key
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, describe(e), Toast.LENGTH_LONG).show()
            } finally {
                busy = null
                job = null
            }
        }
    }

    suspend fun loginServer(id: String) {
        try {
            val toolCount = connectors.login(id) { openBrowser(context, it) }
            status[id] = tr("$toolCount tools", "${toolCount} أدوات")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status[id] = tr("Sign-in needed")
            throw Exception(tr("Couldn't sign in. You can connect with a token instead (${e.message})", "تعذّر تسجيل الدخول. يمكنك الاتصال باستخدام رمز وصول بدلاً من ذلك."))
        }
    }

    suspend fun add(address: String, preset: String?) {
        val (server, count) = connectors.addServer(address, null, preset)
        if (count >= 0) {
            status[server.id] = verificationLabel(connectors.verifyServer(server.id))
        } else {
            status[server.id] = tr("Sign-in needed")
            loginServer(server.id)
        }
    }

    // Check each enabled server once when the screen opens.
    LaunchedEffect(servers.map { it.id to it.enabled }) {
        for (s in servers) {
            if (!s.enabled || s.id in status) continue
            launch {
                status[s.id] = try {
                        verificationLabel(connectors.verifyServer(s.id))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        describe(e)
                    }
            }
        }
    }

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
            IconBtn(PuIcons.Back, tr("Back"), onBack)
            Text(tr("Connectors"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, textAlign = TextAlign.Center)
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                tr("The more you connect, the more it answers directly without operating the screen. Sending and deleting are always confirmed, even when connected.", "كلما أضفت أدوات موثوقة، أمكن إنجاز مزيد من المهام مباشرةً دون التحكم بالشاشة. يظل الإرسال والحذف بحاجة إلى تأكيد حتى مع اتصال الأدوات."),
                Modifier.padding(horizontal = 4.dp),
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                color = c.textSub,
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                androidx.compose.material3.Icon(PuIcons.Search, contentDescription = null, tint = c.textSub, modifier = Modifier.size(17.dp))
                BasicTextField(
                    value = connectorQuery,
                    onValueChange = { connectorQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.5.sp, color = c.text),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (connectorQuery.isEmpty()) Text(tr("Search connectors, services and MCP tools…", "ابحث عن الموصلات والخدمات وأدوات MCP…"), fontSize = 12.5.sp, color = c.textSub)
                        inner()
                    },
                )
                if (connectorQuery.isNotBlank()) {
                    Text(
                        tr("Clear", "مسح"),
                        Modifier.clickable(role = Role.Button) { connectorQuery = "" }.padding(4.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accentText,
                    )
                }
            }

            if (matchesConnector("phone", "permissions", "accessibility", "الهاتف", "الأذونات", "إمكانية الوصول")) SectionLabel(tr("On your phone", "على هاتفك"))
            if (matchesConnector("phone", "permissions", "accessibility", "الهاتف", "الأذونات", "إمكانية الوصول")) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sources.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { s -> PhoneTile(s, Modifier.weight(1f)) { s.open(context) } }
                    }
                }
            }
            }

            if (matchesConnector("accounts", "google", "drive", "حسابات", "جوجل", "درايف", "mcp", "connectors", "موصلات")) SectionLabel(tr("Accounts", "الحسابات"), top = 8)
            if (matchesConnector("accounts", "google", "drive", "حسابات", "جوجل", "درايف", "mcp", "connectors", "موصلات")) Card {
                if (matchesConnector("google", "drive", "حسابات", "جوجل", "درايف")) AccountRow(
                    letter = "G",
                    brandKey = "google",
                    title = "Google",
                    sub = google?.takeIf { it.connected }?.let { tr("Connected", "متصل") + (it.email?.let { e -> " · $e" } ?: "") } ?: tr("Read mail and drafts · search Drive", "قراءة البريد والمسودات · البحث في Drive"),
                    button = if (google?.connected == true) tr("Manage") else tr("Connect"),
                    primary = google?.connected != true,
                    first = true,
                ) { googleDialog = true }
                for (preset in McpPreset.entries.filter { matchesConnector(it.title, it.subtitle, it.key, "mcp", "موصل") }) {
                    val server = servers.firstOrNull { it.preset == preset.key }
                    val presetUrl = preset.url
                    AccountRow(
                        letter = preset.title.take(1),
                        brandKey = preset.key,
                        title = preset.title,
                        sub = when {
                            presetUrl == null -> tr("Coming soon")
                            server != null -> status[server.id]?.let { "${preset.subtitle} · $it" } ?: preset.subtitle
                            else -> preset.subtitle
                        },
                        button = when {
                            presetUrl == null -> tr("Coming soon")
                            server != null -> tr("Manage")
                            else -> tr("Connect")
                        },
                        primary = server == null && presetUrl != null,
                        enabled = presetUrl != null,
                        loading = busy == preset.key,
                        dim = presetUrl == null,
                    ) {
                        when {
                            server != null -> serverDialog = server.id
                            presetUrl != null -> act(preset.key) { add(presetUrl, preset.key) }
                        }
                    }
                }
            }

            // Real Google Drive, once the Google account session is live: the small encrypted app
            // backup and an honest browser over the user's ordinary Drive files.
            if (matchesConnector("google", "drive", "backup", "sync", "جوجل", "درايف", "نسخ احتياطي", "مزامنة")) GoogleDriveSection(connected = google?.connected == true)

            if (matchesConnector("telegram", "vault", "cloud storage", "backup", "restore", "sync", "file", "تليغرام", "تلغرام", "تيليغرام", "تخزين سحابي", "خزنة", "نسخ", "استعادة", "مزامنة", "ملفات")) {
                TelegramVaultSection(resumeTick = resumeTick)
            }

            val nativeTools = MassiveMcpCatalog.entries.filter {
                it.transport == McpTransportKind.LOCAL_KOTLIN &&
                    matchesConnector(it.name, it.description, it.id, "built in", "مدمجة")
            }
            if (nativeTools.isNotEmpty()) SectionLabel(tr("Built into Lamsa", "مدمجة داخل لمسة"), top = 8)
            if (nativeTools.isNotEmpty()) Card {
                nativeTools.forEachIndexed { i, entry ->
                    AccountRow(
                        letter = entry.icon,
                        brandKey = entry.id,
                        title = entry.name,
                        sub = entry.description,
                        button = tr("Built-in", "مدمجة"),
                        primary = false,
                        first = i == 0,
                        enabled = false,
                    ) {}
                }
            }

            var selectedMcpFilter by remember { mutableStateOf<McpCatalogCategory?>(null) }
            val mcpCatalogAll = MassiveMcpCatalog.entries
                .filter { it.transport != McpTransportKind.LOCAL_KOTLIN }
                .sortedWith(compareBy<com.lamsa.agent.mcp.McpCatalogEntry> { it.selfHostedOnly }.thenBy {
                    when (it.category) {
                        McpCatalogCategory.DEVELOPER -> 0
                        McpCatalogCategory.DATA_SCIENCE -> 1
                        McpCatalogCategory.PRODUCTIVITY -> 2
                        McpCatalogCategory.DOCS_RESEARCH -> 3
                        else -> 4
                    }
                })
            val mcpCatalog = mcpCatalogAll.filter { entry ->
                (selectedMcpFilter == null || entry.category == selectedMcpFilter) &&
                    matchesConnector(entry.name, entry.description, entry.id, entry.sourceRepository, entry.endpointUrl)
            }
            val filterOptions = listOf(
                null to tr("All", "الكل"),
                McpCatalogCategory.DEVELOPER to tr("Developer & Git", "المطورون وGit"),
                McpCatalogCategory.DATA_SCIENCE to tr("Data & DB", "البيانات والقواعد"),
                McpCatalogCategory.PRODUCTIVITY to tr("Productivity", "الإنتاجية"),
                McpCatalogCategory.DOCS_RESEARCH to tr("Docs & Search", "الوثائق والبحث"),
                McpCatalogCategory.WEB_BROWSER to tr("Web & Scraping", "الويب"),
            )
            SectionLabel(tr("Open-source MCP catalogue", "كتالوج MCP مفتوح المصدر"), top = 8)
            Text(
                tr(
                    "Hosted endpoints are tested when you connect. Open-source server projects without a hosted endpoint are source recipes: host them with Streamable HTTP or SSE first. This Android client does not launch stdio processes.",
                    "تُختبر الخوادم المستضافة عند الاتصال. المشاريع التي لا تملك عنواناً مستضافاً هي مصادر مفتوحة تحتاج إلى استضافة عبر HTTP أو SSE أولاً. هذا الإصدار من التطبيق لا يشغّل عمليات stdio محلياً.",
                ),
                Modifier.padding(horizontal = 4.dp),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.textSub,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filterOptions.forEach { (cat, label) ->
                    val active = selectedMcpFilter == cat
                    val chipShape = RoundedCornerShape(14.dp)
                    Box(
                        Modifier
                            .clip(chipShape)
                            .background(if (active) c.accent.copy(alpha = 0.22f) else c.surface)
                            .border(1.dp, if (active) c.accent else c.lineSoft, chipShape)
                            .clickable(role = Role.Button) { selectedMcpFilter = cat }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) c.accentText else c.textSub,
                        )
                    }
                }
            }
            Card {
                mcpCatalog.forEachIndexed { i, entry ->
                    val connected = entry.endpointUrl?.let { address -> servers.firstOrNull { it.url == address } }
                    val actionKey = "catalog:" + entry.id
                    AccountRow(
                        letter = entry.icon,
                        brandKey = entry.id,
                        title = entry.name,
                        sub = when {
                            entry.selfHostedOnly -> tr(
                                "Open-source project · requires a hosted HTTP endpoint",
                                "مشروع مفتوح المصدر · يحتاج خادماً مستضافاً عبر HTTP",
                            )
                            connected != null -> status[connected.id] ?: tr("Added · test tools", "أضيف · اختبر الأدوات")
                            entry.requiresAuth -> tr("Hosted endpoint · sign-in or credentials may be required", "خادم مستضاف · قد يحتاج إلى تسجيل الدخول أو بيانات اعتماد")
                            else -> tr("Hosted endpoint · connection is tested on add", "خادم مستضاف · يُختبر الاتصال عند الإضافة")
                        },
                        button = when {
                            connected != null -> tr("Manage", "إدارة")
                            entry.selfHostedOnly -> tr("Source", "المصدر")
                            else -> tr("Connect", "اتصال")
                        },
                        primary = connected == null && !entry.selfHostedOnly,
                        first = i == 0,
                        loading = busy == actionKey,
                    ) {
                        when {
                            connected != null -> serverDialog = connected.id
                            entry.canConnectFromApp -> act(actionKey) {
                                add(entry.endpointUrl!!, null)
                            }
                            entry.sourceRepository != null -> openBrowser(context, entry.sourceRepository)
                        }
                    }
                }
            }

            if (matchesConnector("add your own", "custom server", "إضافة خادم", "mcp")) SectionLabel(tr("Add your own", "إضافة خادمك"), top = 8)
            val custom = servers.filter { it.preset == null && matchesConnector(it.name, it.url, it.id) }
            if (custom.isNotEmpty()) {
                Card {
                    custom.forEachIndexed { i, s ->
                        AccountRow(
                            letter = s.name.take(1).uppercase(),
                            brandKey = s.id + "_" + s.name,
                            title = s.name,
                            sub = listOfNotNull(if (s.enabled) status[s.id] else tr("Off"), s.url.removePrefix("https://")).joinToString(" · "),
                            button = tr("Manage"),
                            primary = false,
                            first = i == 0,
                        ) { serverDialog = s.id }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(url, { url = it.trim() }, tr("MCP server address https://…", "عنوان خادم MCP ‏https://…"), tr("MCP server address", "عنوان خادم MCP"), Modifier.weight(1f), keyboard = KeyboardType.Uri)
                PuButton(
                    tr("Add"),
                    { act("add") { add(url, null).also { url = "" } } },
                    height = 46.dp,
                    radius = 12.dp,
                    fontSize = 14,
                    enabled = Connectors.isAllowedUrl(url),
                    loading = busy == "add",
                )
            }
            PuButton(
                tr("Import mcp.json", "استيراد mcp.json"),
                { mcpJsonOpen = true },
                Modifier.padding(top = 6.dp),
                kind = ButtonKind.OUTLINE,
                height = 46.dp,
                radius = 12.dp,
                enabled = busy == null,
            )
            Text(
                tr("Use an MCP server's tools right in chat. If the server asks you to sign in, a browser opens. Tools that send, delete or pay are confirmed every time.", "استخدم أدوات خادم MCP في المحادثة. إذا طلب الخادم تسجيل الدخول، سيفتح المتصفح. تتطلب أدوات الإرسال والحذف والدفع تأكيداً في كل مرة."),
                Modifier.padding(horizontal = 4.dp),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.textSub,
            )
            if (job != null && busy != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(tr("When the browser opens, finish signing in", "أكمل تسجيل الدخول عند فتح المتصفح"), Modifier.weight(1f), fontSize = 12.5.sp, color = c.text2)
                    TextButton(onClick = { job?.cancel() }) { Text(tr("Cancel"), color = c.text, fontSize = 13.sp) }
                }
            }
        }
    }

    if (googleDialog) {
        val googleFlow = rememberGoogleAuthorizationFlow()
        GoogleDialog(
            connected = google?.connected == true,
            email = google?.email,
            nativeConnection = google?.native == true,
            savedClientId = google?.clientId.orEmpty(),
            busy = busy == "google",
            onNativeConnect = {
                act("google") {
                    // One consent through Google Play services: no client ID, no secret, no Cloud project
                    // for the user. A cancelled or failed consent leaves the old connection untouched.
                    val token = googleFlow?.token(GoogleNativeAuth.CORE_SCOPES)
                        ?: throw com.lamsa.agent.auth.AuthException(
                            tr("Google authorization did not complete. Make sure Google Play services is up to date and try again",
                               "لم تتم تفويض Google. تأكد من تحديث خدمات Google Play ثم أعد المحاولة"),
                        )
                    connectors.connectGoogleNative(token)
                    Toast.makeText(context, tr("Connected Google", "تم ربط Google"), Toast.LENGTH_SHORT).show()
                    googleDialog = false
                }
            },
            onConnect = { id, secret ->
                act("google") {
                    connectors.connectGoogle(id, secret) { openBrowser(context, it) }
                    Toast.makeText(context, tr("Connected Google", "تم ربط Google"), Toast.LENGTH_SHORT).show()
                    googleDialog = false
                }
            },
            onCancel = { job?.cancel() },
            onDisconnect = {
                act("google") { connectors.google.disconnect() }
                googleDialog = false
            },
            onDismiss = { googleDialog = false },
        )
    }
    if (mcpJsonOpen) {
        McpJsonDialog(
            draft = mcpJsonDraft,
            onDraft = { mcpJsonDraft = it },
            busy = busy == "mcpjson",
            onImport = {
                act("mcpjson") {
                    val summary = connectors.importMcpConfig(mcpJsonDraft)
                    Toast.makeText(
                        context,
                        tr(
                            "${summary.added + summary.localStdio} added (${summary.localStdio} local), ${summary.failed} failed",
                            "تم إضافة ${summary.added + summary.localStdio} (${summary.localStdio} محلي)، فشل ${summary.failed}",
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                    mcpJsonOpen = false
                    mcpJsonDraft = ""
                }
            },
            onDismiss = { mcpJsonOpen = false },
        )
    }
    serverDialog?.let { id ->
        val server = servers.firstOrNull { it.id == id }
        if (server == null) {
            serverDialog = null
        } else {
            ServerDialog(
                server = server,
                status = status[id],
                busy = busy == id,
                onEnabled = { v -> act(id) { connectors.setEnabled(id, v) } },
                onLogin = { act(id) { loginServer(id) } },
                onToken = { token ->
                    act(id) {
                        connectors.setToken(id, token)
                        status[id] = try {
                            verificationLabel(connectors.verifyServer(id))
                        } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        describe(e)
                    }
                    }
                },
                onTest = {
                    act(id) {
                        status[id] = try {
                            verificationLabel(connectors.verifyServer(id))
                        } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        describe(e)
                    }
                    }
                },
                onRemove = {
                    act(id) {
                        connectors.removeServer(id)
                        status.remove(id)
                    }
                    serverDialog = null
                },
                onDismiss = { serverDialog = null },
            )
        }
    }
}

@Composable
private fun SectionLabel(title: String, top: Int = 6) {
    Text(
        title,
        Modifier.padding(start = 6.dp, end = 6.dp, top = top.dp),
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Bold,
        color = pu.textSub,
    )
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(pu.surface).border(1.dp, pu.line, shape), content = content)
}

@Composable
private fun PhoneTile(s: PhoneSource, modifier: Modifier, onClick: () -> Unit) {
    val c = pu
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .height(46.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClickLabel = tr("${s.title} permissions", "أذونات ${s.title}"), onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.title, Modifier.weight(1f), fontSize = 14.sp, color = c.text)
        when {
            s.state != null -> Text(s.state, fontSize = 12.sp, color = c.textSub)
            s.granted -> {
                Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(c.success))
                Spacer(Modifier.width(5.dp))
                Text(tr("Allowed", "مسموح"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.success)
            }
            else -> Text(tr("Asks when needed", "يطلب الإذن عند الحاجة"), fontSize = 12.sp, color = c.textSub)
        }
    }
}

@Composable
private fun AccountRow(
    letter: String,
    title: String,
    sub: String,
    button: String,
    primary: Boolean,
    first: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    dim: Boolean = false,
    brandKey: String = "",
    onClick: () -> Unit,
) {
    val c = pu
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandIconBadge(
            brandKey = brandKey.ifBlank { title },
            fallbackGlyph = letter,
            dim = dim,
        )
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text(sub, fontSize = 12.5.sp, color = c.textSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        PuButton(
            button,
            onClick,
            kind = if (primary) ButtonKind.PRIMARY else ButtonKind.OUTLINE,
            height = 36.dp,
            radius = 10.dp,
            fontSize = 13,
            enabled = enabled,
            loading = loading,
        )
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val c = pu
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.inputBorder, shape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, fontSize = 14.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(
            value,
            onChange,
            singleLine = true,
            textStyle = TextStyle(fontFamily = PlexSans, fontSize = 14.5.sp, color = c.text),
            cursorBrush = SolidColor(c.accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

/** WP-5: paste a standard `mcp.json` (Claude Code / OpenCode format) to import several MCP servers at once. */
@Composable
private fun McpJsonDialog(
    draft: String,
    onDraft: (String) -> Unit,
    busy: Boolean,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(tr("Import mcp.json", "استيراد mcp.json"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr(
                        "Paste a standard mcpServers JSON. Remote servers connect directly; local stdio commands run on-device behind a private loopback bridge.",
                        "الصق mcpServers بتنسيق المعيار. الخوادم البعيدة تتصل مباشرة؛ أوامر stdio المحلية تعمل على الجهاز خلف جسر محلي خاص.",
                    ),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = c.textSub,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface)
                        .border(1.dp, c.inputBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            tr("{\"mcpServers\": { ... }}", "{\"mcpServers\": { ... }}"),
                            fontSize = 13.sp,
                            color = c.textSub,
                        )
                    }
                    BasicTextField(
                        draft,
                        onDraft,
                        textStyle = TextStyle(fontFamily = PlexSans, fontSize = 13.sp, color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = tr("mcp.json content", "محتوى mcp.json")
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onImport, enabled = draft.contains("mcpServers") && !busy) {
                Text(tr("Import", "استيراد"), color = c.text, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close", "إغلاق"), color = c.text, fontSize = 15.sp) }
        },
    )
}

@Composable
private fun GoogleDialog(
    connected: Boolean,
    email: String?,
    nativeConnection: Boolean,
    savedClientId: String,
    busy: Boolean,
    onNativeConnect: () -> Unit,
    onConnect: (String, String?) -> Unit,
    onCancel: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    var clientId by remember { mutableStateOf(savedClientId) }
    var secret by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(tr("Connect Google"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (connected) {
                    Text(tr("Connected", "متصل") + (email?.let { " · $it" } ?: ""), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.success)
                    Text(tr("Uses Gmail reading and drafts, and Drive search. Sending mail is always confirmed.", "يستخدم قراءة Gmail والمسودات والبحث في Drive. يتطلب إرسال البريد تأكيداً دائماً."), fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub)
                }
                Text(
                    tr("Lamsa asks Google for these permissions, and only these: read your mail to search and read it, create drafts and send only after you confirm, a private hidden backup space on your Drive that other apps and your normal Drive view cannot see, and read-only access to Drive files when you ask about them."),
                    Modifier.clip(RoundedCornerShape(10.dp)).background(c.sunken).padding(horizontal = 10.dp, vertical = 8.dp),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = c.text2,
                )
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Connecting…", "جارٍ الاتصال…"), Modifier.weight(1f), fontSize = 13.sp, color = c.text2)
                        TextButton(onClick = onCancel) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 13.sp) }
                    }
                }
                PuButton(
                    if (connected) tr("Reconnect", "إعادة الاتصال") else tr("Connect Google", "الاتصال بـ Google"),
                    onNativeConnect,
                    Modifier.fillMaxWidth(),
                    loading = busy,
                )
                if (connected) PuButton(tr("Disconnect", "قطع الاتصال"), onDisconnect, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE, enabled = !busy)
                Text(
                    tr("Advanced: use your own OAuth client (Desktop app) ›", "متقدّم: استخدم عميل OAuth الخاص بك (تطبيق سطح مكتب) ›"),
                    fontSize = 12.5.sp,
                    color = c.accentText,
                    modifier = Modifier.clickable { advanced = !advanced }.padding(vertical = 2.dp),
                )
                if (advanced) {
                    Text(
                        GoogleOAuth.GUIDE,
                        Modifier.clip(RoundedCornerShape(10.dp)).background(c.sunken).padding(horizontal = 10.dp, vertical = 8.dp),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = c.text2,
                    )
                    Field(clientId, { clientId = it.trim() }, tr("Client ID (…apps.googleusercontent.com)", "معرّف العميل (…apps.googleusercontent.com)"), tr("Google client ID", "معرّف عميل Google"))
                    Field(secret, { secret = it.trim() }, if (connected) tr("Client secret (only to change it)", "سرّ العميل (للتغيير فقط)") else tr("Client secret", "سرّ العميل"), tr("Google client secret", "سرّ عميل Google"), secret = true)
                    PuButton(
                        if (connected) tr("Reconnect", "إعادة الاتصال") else tr("Connect with Google", "الاتصال عبر Google"),
                        { onConnect(clientId, secret.ifEmpty { null }) },
                        Modifier.fillMaxWidth(),
                        enabled = GoogleOAuth.looksLikeClientId(clientId),
                        loading = busy,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text, fontSize = 15.sp) } },
    )
}

@Composable
private fun ServerDialog(
    server: McpServer,
    status: String?,
    busy: Boolean,
    onEnabled: (Boolean) -> Unit,
    onLogin: () -> Unit,
    onToken: (String?) -> Unit,
    onTest: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    var token by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(server.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(server.url, fontSize = 12.5.sp, color = c.textSub)
                val auth = when {
                    server.oauth != null -> tr("Signed in", "تم تسجيل الدخول")
                    server.token != null -> tr("Using token", "يستخدم رمز وصول")
                    else -> tr("No authentication", "بلا مصادقة")
                }
                Text(listOfNotNull(status, auth).joinToString(" · "), fontSize = 13.5.sp, color = c.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Enabled", "مفعّل"), Modifier.weight(1f), fontSize = 15.sp, color = c.text)
                    PuSwitch(server.enabled, onEnabled, tr("Enable ${server.name}", "تفعيل ${server.name}"))
                }
                PuButton(tr("Sign in with browser", "تسجيل الدخول عبر المتصفح"), onLogin, Modifier.fillMaxWidth(), loading = busy)
                Text(tr("For servers that can't sign in, paste an access token to connect.", "للخوادم التي لا تدعم تسجيل الدخول عبر المتصفح، الصق رمز وصول للاتصال."), fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub)
                Field(token, { token = it.trim() }, tr("Bearer token", "رمز Bearer"), tr("${server.name} token", "رمز ${server.name}"), secret = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PuButton(tr("Connect with token", "الاتصال برمز وصول"), { onToken(token) }, Modifier.weight(1f), kind = ButtonKind.OUTLINE, enabled = token.isNotEmpty() && !busy)
                    PuButton(tr("Check again", "إعادة التحقق"), onTest, Modifier.weight(1f), kind = ButtonKind.OUTLINE, enabled = !busy)
                }
                PuButton(tr("Delete"), onRemove, Modifier.fillMaxWidth(), kind = ButtonKind.DANGER, enabled = !busy)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text, fontSize = 15.sp) } },
    )
}
