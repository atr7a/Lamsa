package com.lamsa.agent.ui.chat

import androidx.compose.material3.Switch
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.i18n.tr
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.lamsa.agent.R
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.ThemeMode
import com.lamsa.agent.chat.Conversation
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.workspace.ProjectRegistry
import com.lamsa.agent.workspace.ProjectSource
import com.lamsa.agent.workspace.SidebarProject
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.time.ZoneId
import androidx.compose.ui.res.stringResource

/**
 * Long-press a conversation to delete it.
 */
@Composable
fun DrawerContent(
    conversations: List<Conversation>,
    current: Long?,
    accountLine: String,
    onNewChat: () -> Unit,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onSettings: () -> Unit,
    onSkills: () -> Unit = {},
    onConnectors: (() -> Unit)? = null,
    theme: ThemeMode = ThemeMode.SYSTEM,
    onSetTheme: (ThemeMode) -> Unit = {},
    modifier: Modifier = Modifier,

    onRoutines: (() -> Unit)? = null,
    routinesOn: Int = 0,
    onWorkspace: (() -> Unit)? = null,
    onTerminal: (() -> Unit)? = null,
    onDiffReview: (() -> Unit)? = null,
    onTaskQueue: (() -> Unit)? = null,
    onArtifacts: (() -> Unit)? = null,
    onAuditLog: (() -> Unit)? = null,
    onNewProject: () -> Unit = {},
    onOpenProject: (SidebarProject) -> Unit = {},
    onEditProject: (SidebarProject) -> Unit = {},
    onStartChatInProject: (SidebarProject) -> Unit = {},
    onPickWorkspaceFolder: () -> Unit = {},
    onRenameChat: (Long, String) -> Unit = { _, _ -> },
    onPinChat: (Long, Boolean) -> Unit = { _, _ -> },
    onCustomizeChat: (Long, Long?, Long?) -> Unit = { _, _, _ -> },
    onAssignChatProject: (Long, String?) -> Unit = { _, _ -> },
    projectsRefreshKey: Int = 0,
    isOpen: Boolean = true,
    onQuickPrompt: ((String) -> Unit)? = null,
) {
    val c = pu
    val context = LocalContext.current
    val layoutPrefs = remember { context.getSharedPreferences("drawer_layout", android.content.Context.MODE_PRIVATE) }
    var hidden by remember { mutableStateOf(layoutPrefs.getStringSet("hidden", emptySet()).orEmpty().toSet()) }
    var customizing by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<Conversation?>(null) }
    var manageChatTarget by remember { mutableStateOf<Conversation?>(null) }
    val now = remember(conversations) { System.currentTimeMillis() }
    val zone = remember { ZoneId.systemDefault() }
    val filteredConversations = remember(conversations, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) conversations else conversations.filter { it.title.lowercase().contains(q) }
    }
    val groups = remember(filteredConversations, now) { groupConversations(filteredConversations, now, zone) }
    var storageText by remember { mutableStateOf("—") }
    var batteryText by remember { mutableStateOf("—") }
    LaunchedEffect(isOpen) {
        if (!isOpen) return@LaunchedEffect
        val (freeLabel, batLabel) = withContext(Dispatchers.IO) {
            val s = runCatching {
                val stat = StatFs(Environment.getDataDirectory().path)
                val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
                String.format(java.util.Locale.US, "%.1f GB", freeGb)
            }.getOrDefault("—")
            val b = runCatching {
                val bm = context.getSystemService(android.content.Context.BATTERY_SERVICE) as? BatteryManager
                val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (pct in 0..100) {
                    "$pct%"
                } else {
                    val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                    if (level >= 0 && scale > 0) "${(level * 100) / scale}%" else "—"
                }
            }.getOrDefault("—")
            s to b
        }
        storageText = freeLabel
        batteryText = batLabel
    }
    var projectsTick by remember { mutableStateOf(0) }
    val projects = remember(projectsTick, projectsRefreshKey) {
        runCatching { AppGraph.projectRegistry.projects() }.getOrDefault(emptyList())
    }
    var expandedProjectId by remember { mutableStateOf<String?>(null) }
    var deleteProjectTarget by remember { mutableStateOf<SidebarProject?>(null) }
    var addSourceTarget by remember { mutableStateOf<SidebarProject?>(null) }
    var sourceKind by remember { mutableStateOf(ProjectRegistry.KIND_DOC) }
    var sourceLabel by remember { mutableStateOf("") }
    var sourceDetail by remember { mutableStateOf("") }
    val activeBinding = remember(current, projectsTick, projectsRefreshKey) {
        runCatching { current?.let { AppGraph.chatBindings.getBinding(it) } }.getOrNull()
    }

    Column(modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.systemBars)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.lamsa_logo), contentDescription = "Lamsa", modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, c.accentBorder.copy(alpha = 0.65f), RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.brand_full_name), fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = c.text)
                Text(stringResource(R.string.drawer_workspace_caption), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp, color = c.accent)
            }
            DrawerRoundButton(PuIcons.Gear, tr("Customize sidebar", "تخصيص الشريط الجانبي")) { customizing = true }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(1.dp, c.line, CircleShape)
                    .clickable(role = Role.Button) {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) searchQuery = ""
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(PuIcons.Search, tr("Search chats", "بحث في المحادثات"), tint = c.text, modifier = Modifier.size(18.dp))
            }
        }

        if (searchExpanded) {
            val searchShape = RoundedCornerShape(12.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(searchShape)
                    .background(c.surface)
                    .border(1.dp, c.line, searchShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PuIcons.Search, null, tint = c.textSub, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.5.sp, color = c.text),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) Text(tr("Search chats", "بحث في المحادثات"), fontSize = 13.5.sp, color = c.textSub)
                        inner()
                    },
                )
            }
        }

        val newChatPill = RoundedCornerShape(14.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .height(44.dp)
                .clip(newChatPill)
                .background(c.accent)
                .clickable(role = Role.Button, onClick = onNewChat)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(PuIcons.Plus, null, tint = Color.White, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("New chat", "محادثة جديدة"), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }

        if ("device" !in hidden) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DrawerStatTile(PuIcons.Folder, tr("Free space", "المساحة الحرة"), storageText, Modifier.weight(1f)) {
                    val prompt = tr(
                        "Inspect phone storage usage by category (images, videos, files, apps) and show what can be safely cleaned.",
                        "افحص استهلاك التخزين في الهاتف حسب الفئات (صور، فيديو، ملفات، تطبيقات) واعرض ما يمكن تنظيفه بأمان.",
                    )
                    if (onQuickPrompt != null) onQuickPrompt(prompt) else {
                        runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                DrawerStatTile(PuIcons.Bolt, tr("Battery", "البطارية"), batteryText, Modifier.weight(1f)) {
                    val prompt = tr(
                        "Check battery status and background apps consuming power, and suggest battery-saving steps.",
                        "افحص حالة البطارية والتطبيقات التي تستهلك الطاقة في الخلفية واقترح خطوات لتوفير البطارية.",
                    )
                    if (onQuickPrompt != null) onQuickPrompt(prompt) else {
                        runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        }

        val shortcuts = buildList {
            if ("projects" !in hidden) add(Triple(PuIcons.Project, tr("Projects", "المشاريع")) { onWorkspace?.invoke() ?: onNewProject() })
            if ("routines" !in hidden && onRoutines != null) add(Triple(PuIcons.Calendar, tr("Routines", "الروتينات") + if (routinesOn > 0) " · $routinesOn" else "", onRoutines))
            if ("connectors" !in hidden && onConnectors != null) add(Triple(PuIcons.Network, tr("Connections", "الموصلات"), onConnectors))
            if ("developer" !in hidden) {
                onTerminal?.let { add(Triple(PuIcons.Terminal, tr("Terminal", "الطرفية"), it)) }
                onDiffReview?.let { add(Triple(PuIcons.Lines, tr("Changes", "التعديلات"), it)) }
                onTaskQueue?.let { add(Triple(PuIcons.Check, tr("Tasks", "المهام"), it)) }
                onArtifacts?.let { add(Triple(PuIcons.File, tr("Outputs", "المخرجات"), it)) }
                onAuditLog?.let { add(Triple(PuIcons.Shield, tr("Audit log", "السجل"), it)) }
            }
        }
        shortcuts.chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { (icon, label, action) -> DrawerShortcut(icon, label, Modifier.weight(1f), action) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        if (customizing) {
            AlertDialog(
                onDismissRequest = { customizing = false },
                confirmButton = { TextButton(onClick = { customizing = false }) { Text(tr("Done", "تم")) } },
                title = { Text(tr("Customize sidebar", "تخصيص الشريط الجانبي")) },
                text = {
                    Column {
                        listOf(
                            "device" to tr("Storage and battery", "التخزين والبطارية"),
                            "projects" to tr("Projects", "المشاريع"),
                            "routines" to tr("Routines", "الروتينات"),
                            "connectors" to tr("Connections", "الموصلات"),
                            "developer" to tr("Developer tools", "أدوات المطور"),
                        ).forEach { (key, label) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f))
                                Switch(
                                    checked = key !in hidden,
                                    onCheckedChange = { on ->
                                        hidden = if (on) hidden - key else hidden + key
                                        layoutPrefs.edit().putStringSet("hidden", hidden).apply()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        }

        activeBinding?.let { binding ->
            val chip = RoundedCornerShape(12.dp)
            Row(
                Modifier
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .fillMaxWidth()
                    .clip(chip)
                    .background(c.sunken)
                    .border(1.dp, c.line, chip)
                    .clickable(role = Role.Button, onClick = onPickWorkspaceFolder)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("📂", fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Workspace folder — tap to change", "مجلد العمل — اضغط للتغيير"), fontSize = 10.5.sp, color = c.textSub)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(binding.treeUri, style = MonoStyle, fontSize = 10.sp, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text("✎", color = c.textSub, fontSize = 15.sp)
            }
        }

        if (onRoutines != null) {
            val tool = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 4.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(tool)
                    .background(c.sunken)
                    .border(1.dp, c.line, tool)
                    .clickable(role = Role.Button, onClick = onRoutines)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("Routines", "الروتينات"), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                Text("$routinesOn", fontSize = 13.sp, color = c.textSub, style = com.lamsa.agent.ui.theme.MonoStyle)
            }
        }

        if (onConnectors != null) {
            val tool = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 6.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(tool)
                    .background(c.surface)
                    .border(1.dp, c.line, tool)
                    .clickable(role = Role.Button, onClick = onConnectors)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(PuIcons.Folder, null, tint = c.accentText, modifier = Modifier.size(17.dp))
                Text(tr("Connections & MCP", "الموصلات وMCP"), Modifier.weight(1f), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                Icon(PuIcons.ChevronRight, null, tint = c.textSub, modifier = Modifier.size(15.dp))
            }
        }

        if (groups.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
                if ("projects" !in hidden) ProjectsSection(
                    projects = projects,
                    conversations = conversations,
                    current = current,
                    expandedId = expandedProjectId,
                    onToggle = { expandedProjectId = if (expandedProjectId == it.id) null else it.id },
                    onNewProject = onNewProject,
                    onOpenProject = onOpenProject,
                    onEditProject = onEditProject,
                    onStartChatInProject = onStartChatInProject,
                    onDelete = { deleteProjectTarget = it },
                    onAddSource = { target ->
                        addSourceTarget = target
                        sourceKind = ProjectRegistry.KIND_DOC
                        sourceLabel = ""
                        sourceDetail = ""
                    },
                    onRemoveSource = {
                        runCatching { AppGraph.projectRegistry.removeSource(it.id) }
                        projectsTick++
                    },
                    onSelect = { onSelect(it) },
                )
                Spacer(Modifier.height(16.dp))
                Text(tr("No chats yet", "لا توجد محادثات بعد"), Modifier.padding(horizontal = 8.dp), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
                Spacer(Modifier.height(4.dp))
                Text(tr("Chats pile up here once you ask for something.", "ستظهر محادثاتك هنا بمجرد بدء أي مهمة."), Modifier.padding(horizontal = 8.dp), fontSize = 13.sp, color = c.textSub)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                if ("projects" !in hidden) item(key = "projects") {
                    ProjectsSection(
                        projects = projects,
                        conversations = conversations,
                        current = current,
                        expandedId = expandedProjectId,
                        onToggle = { expandedProjectId = if (expandedProjectId == it.id) null else it.id },
                        onNewProject = onNewProject,
                        onOpenProject = onOpenProject,
                        onEditProject = onEditProject,
                        onStartChatInProject = onStartChatInProject,
                        onDelete = { deleteProjectTarget = it },
                        onAddSource = { target ->
                            addSourceTarget = target
                            sourceKind = ProjectRegistry.KIND_DOC
                            sourceLabel = ""
                            sourceDetail = ""
                        },
                        onRemoveSource = {
                            runCatching { AppGraph.projectRegistry.removeSource(it.id) }
                            projectsTick++
                        },
                        onSelect = { onSelect(it) },
                    )
                }
                for ((label, list) in groups) {
                    item(key = "sec-$label") {
                        Text(
                            label,
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSub,
                        )
                    }
                    items(list, key = { it.id }) { conv ->
                        val proj = conv.projectId?.let { pid -> projects.firstOrNull { it.id == pid } }
                        ConversationRow(
                            conv = conv,
                            projectName = proj?.name,
                            selected = conv.id == current,
                            time = conversationTime(conv.updatedAt, now, zone),
                            onClick = { onSelect(conv.id) },
                            onLongClick = { manageChatTarget = conv },
                            onMore = { manageChatTarget = conv },
                        )
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSoft))
        Row(
            Modifier
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 18.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onSettings)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(c.bubble), contentAlignment = Alignment.Center) {
                    Icon(PuIcons.Gear, null, tint = c.text2, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Settings", "الإعدادات"), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
                    Text(accountLine, fontSize = 12.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            val context = androidx.compose.ui.platform.LocalContext.current
            var languageOpen by remember { mutableStateOf(false) }
            DrawerRoundButton(PuIcons.Language, tr("Language", "اللغة")) { languageOpen = true }
            Spacer(Modifier.width(8.dp))
            DrawerRoundButton(
                if (theme == ThemeMode.DARK) PuIcons.Moon else PuIcons.Sun,
                tr("Theme", "السمة"),
            ) {
                val next = when (theme) {
                    ThemeMode.SYSTEM -> ThemeMode.DARK
                    ThemeMode.DARK -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.SYSTEM
                }
                onSetTheme(next)
                android.widget.Toast.makeText(
                    context,
                    when (next) {
                        ThemeMode.DARK -> tr("Dark mode", "الوضع الداكن")
                        ThemeMode.LIGHT -> tr("Light mode", "الوضع الفاتح")
                        ThemeMode.SYSTEM -> tr("Follow system", "اتّباع النظام")
                    },
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            if (languageOpen) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { languageOpen = false },
                    containerColor = c.surface,
                    shape = RoundedCornerShape(22.dp),
                    title = { Text(tr("Language", "اللغة"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
                    text = {
                        Column {
                            LanguageOption(tr("Arabic", "العربية"), Lang.arabic && !Lang.followSystem) {
                                Lang.setUiLanguage(context, true)
                                languageOpen = false
                            }
                            LanguageOption(tr("English", "الإنجليزية"), !Lang.arabic && !Lang.followSystem) {
                                Lang.setUiLanguage(context, false)
                                languageOpen = false
                            }
                            LanguageOption(tr("Follow system", "اتّباع النظام"), Lang.followSystem) {
                                Lang.setFollowSystem(context)
                                languageOpen = false
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { languageOpen = false }) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
                    },
                )
            }
        }
    }

    deleteProjectTarget?.let { project ->
        DeleteDialog(
            title = tr("Delete this project?", "حذف هذا المشروع؟"),
            body = tr(
                "“${project.name}” will be removed from the sidebar. Its folder and files are not touched.",
                "سيتم إزالة ‘${project.name}’ من الشريط الجانبي. لن يُمس المجلد ولا الملفات.",
            ),
            confirm = tr("Delete", "حذف"),
            onConfirm = {
                runCatching { AppGraph.projectRegistry.deleteProject(project.id) }
                if (expandedProjectId == project.id) expandedProjectId = null
                deleteProjectTarget = null
                projectsTick++
            },
            onDismiss = { deleteProjectTarget = null },
        )
    }

    addSourceTarget?.let { project ->
        val kindCycle = listOf(ProjectRegistry.KIND_DOC, ProjectRegistry.KIND_LINK, ProjectRegistry.KIND_REPO)
        AlertDialog(
            onDismissRequest = { addSourceTarget = null },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("Add source", "إضافة مصدر"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        kindCycle.forEach { kind ->
                            val selected = kind == sourceKind
                            Text(
                                if (kind == ProjectRegistry.KIND_DOC) tr("Doc", "مستند")
                                else if (kind == ProjectRegistry.KIND_LINK) tr("Link", "رابط")
                                else tr("Repo", "مستودع"),
                                fontSize = 12.5.sp,
                                color = if (selected) c.bg else c.text,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) c.accent else c.sunken)
                                    .clickable(role = Role.Button) { sourceKind = kind }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = sourceLabel,
                        onValueChange = { sourceLabel = it },
                        label = { Text(tr("Label", "الاسم"), fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = sourceDetail,
                        onValueChange = { sourceDetail = it },
                        label = {
                            Text(
                                if (sourceKind == ProjectRegistry.KIND_LINK) tr("URL", "الرابط")
                                else if (sourceKind == ProjectRegistry.KIND_REPO) tr("Repo URL or path", "رابط أو مسار المستودع")
                                else tr("File path", "مسار الملف"),
                                fontSize = 13.sp,
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (sourceLabel.isNotBlank() || sourceDetail.isNotBlank()) {
                        runCatching {
                            AppGraph.projectRegistry.addSource(project.id, sourceKind, sourceLabel, sourceDetail)
                        }
                        addSourceTarget = null
                        projectsTick++
                    }
                }) { Text(tr("Add", "إضافة"), color = c.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
            },
            dismissButton = {
                TextButton(onClick = { addSourceTarget = null }) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
            },
        )
    }

    manageChatTarget?.let { conv ->
        ChatCustomizeDialog(
            conversation = conv,
            projects = projects,
            onRename = { newName -> onRenameChat(conv.id, newName) },
            onSetPinned = { pinned -> onPinChat(conv.id, pinned) },
            onSetColors = { cardHex, badgeHex -> onCustomizeChat(conv.id, cardHex, badgeHex) },
            onSetProject = { projectId -> onAssignChatProject(conv.id, projectId) },
            onDeleteRequest = {
                manageChatTarget = null
                confirmDelete = conv
            },
            onDismiss = { manageChatTarget = null },
        )
    }

    confirmDelete?.let { conv ->
        DeleteDialog(
            title = tr("Delete this chat?", "هل تريد حذف هذه المحادثة؟"),
            body = tr("“${conv.title}” and all its messages will be deleted. This can't be undone.", "سيتم حذف ‘${conv.title}’ وكل رسائلها نهائياً ولا يمكن التراجع."),
            confirm = tr("Delete", "حذف"),
            onConfirm = {
                onDelete(conv.id)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

/** A 40dp round drawer control: one icon, one action (language, theme mode). */
@Composable
private fun DrawerRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = pu
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(c.bubble)
            .border(1.dp, c.line, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = c.text2, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = pu
    Text(
        label,
        fontSize = 15.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) c.accent else c.text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conv: Conversation,
    projectName: String?,
    selected: Boolean,
    time: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val c = pu
    val haptics = LocalHapticFeedback.current
    val customCardTint = conv.cardColorHex?.let { Color(it).copy(alpha = if (selected) 0.22f else 0.12f) }
    val customBadgeColor = conv.badgeColorHex?.let(::Color)
    val rowBg = customCardTint ?: if (selected) c.bubble else Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .then(
                if (conv.cardColorHex != null) {
                    Modifier.border(1.dp, Color(conv.cardColorHex).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                } else Modifier,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = tr("Customize chat", "تخصيص المحادثة"),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (customBadgeColor != null) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(customBadgeColor))
            Spacer(Modifier.width(8.dp))
        } else if (conv.isPinned) {
            Icon(PuIcons.BookmarkPin, null, tint = c.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (customBadgeColor != null && conv.isPinned) {
                    Icon(PuIcons.BookmarkPin, null, tint = customBadgeColor, modifier = Modifier.size(12.dp))
                }
                Text(
                    conv.title.ifBlank { tr("New chat", "محادثة جديدة") },
                    fontSize = 14.sp,
                    fontWeight = if (selected || conv.isPinned) FontWeight.SemiBold else FontWeight.Normal,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!projectName.isNullOrBlank()) {
                Text(
                    projectName,
                    fontSize = 10.5.sp,
                    color = customBadgeColor ?: c.accentText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(time, style = MonoStyle, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.textSub)
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PuIcons.More, tr("Customize chat", "تخصيص المحادثة"), tint = c.textSub, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun ProjectsSection(
    projects: List<SidebarProject>,
    conversations: List<Conversation>,
    current: Long?,
    expandedId: String?,
    onToggle: (SidebarProject) -> Unit,
    onNewProject: () -> Unit,
    onOpenProject: (SidebarProject) -> Unit,
    onEditProject: (SidebarProject) -> Unit,
    onStartChatInProject: (SidebarProject) -> Unit,
    onDelete: (SidebarProject) -> Unit,
    onAddSource: (SidebarProject) -> Unit,
    onRemoveSource: (ProjectSource) -> Unit,
    onSelect: (Long) -> Unit,
) {
    val c = pu
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tr("Projects", "المشاريع"),
                Modifier.weight(1f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = c.textSub,
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.accent.copy(alpha = 0.14f))
                    .border(1.dp, c.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onNewProject)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PuIcons.Plus, null, tint = c.accent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("New Project", "مشروع جديد"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
            }
        }
        if (projects.isEmpty()) {
            Text(
                tr("Create a project with custom instructions, sources & grouped chats.", "أنشئ مشروعاً بتعليمات مخصصة ومصادر ومحادثات منظمة."),
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                fontSize = 11.5.sp,
                color = c.textSub,
            )
        }
        projects.forEach { project ->
            val expanded = expandedId == project.id
            val rowShape = RoundedCornerShape(12.dp)
            val projColor = Color(project.colorHex)
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(if (expanded) c.bubble else Color.Transparent)
                        .clickable(role = Role.Button) { onToggle(project) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(projColor))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(project.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (project.path.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(project.path, style = MonoStyle, fontSize = 10.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else if (project.customInstructions.isNotBlank()) {
                            Text(project.customInstructions, fontSize = 10.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        "✎",
                        fontSize = 15.sp,
                        color = c.textSub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { onEditProject(project) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        "×",
                        fontSize = 18.sp,
                        color = c.textSub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { onDelete(project) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (expanded) {
                    val sources = runCatching { AppGraph.projectRegistry.sources(project.id) }.getOrDefault(emptyList())
                    val boundChatIds = runCatching {
                        ProjectRegistry.chatsUnder(project, AppGraph.chatBindings.allBindings())
                    }.getOrDefault(emptyList())
                    val projectChats = conversations.filter { it.projectId == project.id || it.id in boundChatIds }
                    Column(Modifier.padding(start = 22.dp, end = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (project.customInstructions.isNotBlank()) {
                            Text(
                                project.customInstructions,
                                fontSize = 11.5.sp,
                                color = c.text2,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(c.sunken)
                                    .padding(8.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "+ " + tr("New chat here", "محادثة بالمشروع"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onStartChatInProject(project) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                            Text(
                                tr("Explorer", "المستكشف"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.accentText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onOpenProject(project) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            tr("Sources", "المصادر"),
                            Modifier.padding(top = 4.dp, bottom = 2.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSub,
                        )
                        if (sources.isEmpty()) {
                            Text(tr("No sources yet", "لا مصادر بعد"), fontSize = 12.sp, color = c.textSub)
                        } else {
                            sources.forEach { source ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        when (source.kind) {
                                            ProjectRegistry.KIND_LINK -> "🔗"
                                            ProjectRegistry.KIND_REPO -> "📦"
                                            else -> "📄"
                                        },
                                        fontSize = 12.sp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(source.label, Modifier.weight(1f), fontSize = 13.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "×",
                                        fontSize = 16.sp,
                                        color = c.textSub,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(role = Role.Button) { onRemoveSource(source) }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            "+ " + tr("Add source", "إضافة مصدر"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onAddSource(project) }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Text(
                            tr("Project chats", "محادثات المشروع"),
                            Modifier.padding(top = 4.dp, bottom = 2.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSub,
                        )
                        if (projectChats.isEmpty()) {
                            Text(tr("Assign any chat to this project from its menu", "أضف أي محادثة للمشروع من قائمتها"), fontSize = 12.sp, color = c.textSub)
                        } else {
                            projectChats.forEach { pc ->
                                Text(
                                    pc.title.ifBlank { tr("Chat", "محادثة") },
                                    fontSize = 13.sp,
                                    color = if (pc.id == current) c.accent else c.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(role = Role.Button) { onSelect(pc.id) }
                                        .padding(horizontal = 4.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A plain confirmation dialog whose confirm action is drawn in the danger colour. */
@Composable
fun DeleteDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = pu
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = { Text(body, fontSize = 14.5.sp, lineHeight = 21.sp, color = c.text2) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirm, color = c.danger, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp) }
        },
    )
}

@Composable
private fun DrawerStatTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = pu
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape).background(c.surface).border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = c.accentText, modifier = Modifier.size(18.dp))
        Column {
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1)
            Text(title, fontSize = 10.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DrawerShortcut(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = pu
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape).background(c.sunken).border(1.dp, c.lineSoft, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = c.accentText, modifier = Modifier.size(17.dp))
        Text(label, fontSize = 11.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
