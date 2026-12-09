package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.i18n.tr
import androidx.compose.foundation.ExperimentalFoundationApi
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
    theme: ThemeMode = ThemeMode.SYSTEM,
    onSetTheme: (ThemeMode) -> Unit = {},
    modifier: Modifier = Modifier,
    /** The board's "루틴 n" tool button; [routinesOn] is how many are switched on. */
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
    onPickWorkspaceFolder: () -> Unit = {},
) {
    val c = pu
    var confirmDelete by remember { mutableStateOf<Conversation?>(null) }
    val now = remember(conversations) { System.currentTimeMillis() }
    val zone = remember { ZoneId.systemDefault() }
    val groups = remember(conversations, now) { groupConversations(conversations, now, zone) }
    var projectsTick by remember { mutableStateOf(0) }
    val projects = remember(projectsTick) { runCatching { AppGraph.projectRegistry.projects() }.getOrDefault(emptyList()) }
    var expandedProjectId by remember { mutableStateOf<String?>(null) }
    var deleteProjectTarget by remember { mutableStateOf<SidebarProject?>(null) }
    var addSourceTarget by remember { mutableStateOf<SidebarProject?>(null) }
    var sourceKind by remember { mutableStateOf(ProjectRegistry.KIND_DOC) }
    var sourceLabel by remember { mutableStateOf("") }
    var sourceDetail by remember { mutableStateOf("") }
    val activeBinding = remember(current, projectsTick) {
        runCatching { current?.let { AppGraph.chatBindings.getBinding(it) } }.getOrNull()
    }
    fun refreshProjects() = { projectsTick++ }

    Column(modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.systemBars)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.lamsa_mark), contentDescription = "Lamsa", modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.brand_full_name), fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = c.text)
                Text(stringResource(R.string.drawer_workspace_caption), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp, color = c.accent)
            }
            val pill = RoundedCornerShape(20.dp)
            Row(
                Modifier
                    .height(40.dp)
                    .clip(pill)
                    .background(c.surface)
                    .border(1.dp, c.line, pill)
                    .clickable(role = Role.Button, onClick = onNewChat)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PuIcons.Plus, null, tint = c.text, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("New chat", "새 대화"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.text)
            }
        }

        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(48.dp)
                .clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = 0.12f))
                .border(1.dp, c.accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onSkills).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("✦", color = c.accent, fontSize = 19.sp)
            Spacer(Modifier.width(10.dp))
            Text(tr("Skills library", "기술 라이브러리"), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text("›", color = c.accent, fontSize = 20.sp)
        }

        if (onWorkspace != null) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val navItems = listOfNotNull(
                    onWorkspace?.let { tr("Project Explorer", "مستكشف المشاريع") to it },
                    onTerminal?.let { tr("Terminal", "الطرفية") to it },
                    onDiffReview?.let { tr("Diff Review", "مراجعة التعديلات") to it },
                    onTaskQueue?.let { tr("Task Queue", "قائمة المهام") to it },
                    onArtifacts?.let { tr("Build Artifacts", "مخرجات البناء") to it },
                    onAuditLog?.let { tr("Audit Log", "سجل التدقيق") to it },
                )
                navItems.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { (label, action) ->
                            Text(
                                label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.sunken)
                                    .border(1.dp, c.line, RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button, onClick = action)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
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
                Text(tr("Routines", "루틴"), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                Text("$routinesOn", fontSize = 13.sp, color = c.textSub, style = com.lamsa.agent.ui.theme.MonoStyle)
            }
        }

        if (groups.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp)) {
                if (projects.isNotEmpty()) {
                    ProjectsSection(
                        projects = projects,
                        conversations = conversations,
                        current = current,
                        expandedId = expandedProjectId,
                        onToggle = { expandedProjectId = if (expandedProjectId == it.id) null else it.id },
                        onNewProject = onNewProject,
                        onOpenProject = onOpenProject,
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
                }
                Text(tr("No chats yet", "아직 대화가 없어요"), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
                Spacer(Modifier.height(4.dp))
                Text(tr("Chats pile up here once you ask for something.", "할 일을 말하면 여기에 쌓여요."), fontSize = 13.sp, color = c.textSub)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                if (projects.isNotEmpty()) {
                    item(key = "projects") {
                    ProjectsSection(
                        projects = projects,
                        conversations = conversations,
                        current = current,
                        expandedId = expandedProjectId,
                        onToggle = { expandedProjectId = if (expandedProjectId == it.id) null else it.id },
                        onNewProject = onNewProject,
                        onOpenProject = onOpenProject,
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
                        ConversationRow(
                            conv,
                            selected = conv.id == current,
                            time = conversationTime(conv.updatedAt, now, zone),
                            onClick = { onSelect(conv.id) },
                            onLongClick = { confirmDelete = conv },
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
                    Text(tr("Settings", "설정"), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
                    Text(accountLine, fontSize = 12.5.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            val context = androidx.compose.ui.platform.LocalContext.current
            var languageOpen by remember { mutableStateOf(false) }
            DrawerRoundButton(PuIcons.Language, tr("Language", "언어")) { languageOpen = true }
            Spacer(Modifier.width(8.dp))
            DrawerRoundButton(
                if (theme == ThemeMode.DARK) PuIcons.Moon else PuIcons.Sun,
                tr("Theme", "메모지"),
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
                        ThemeMode.DARK -> tr("Dark mode", "어두운 모드")
                        ThemeMode.LIGHT -> tr("Light mode", "반짝은 모드")
                        ThemeMode.SYSTEM -> tr("Follow system", "시스템 따르기")
                    },
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            if (languageOpen) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { languageOpen = false },
                    containerColor = c.surface,
                    shape = RoundedCornerShape(22.dp),
                    title = { Text(tr("Language", "언어"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
                    text = {
                        Column {
                            LanguageOption(tr("Arabic", "아랍어"), Lang.arabic && !Lang.followSystem) {
                                Lang.setUiLanguage(context, true)
                                languageOpen = false
                            }
                            LanguageOption(tr("English", "영어"), !Lang.arabic && !Lang.followSystem) {
                                Lang.setUiLanguage(context, false)
                                languageOpen = false
                            }
                            LanguageOption(tr("Follow system", "시스템 따르기"), Lang.followSystem) {
                                Lang.setFollowSystem(context)
                                languageOpen = false
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { languageOpen = false }) { Text(tr("Cancel", "취소"), color = c.text, fontSize = 15.sp) }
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

    confirmDelete?.let { conv ->
        DeleteDialog(
            title = tr("Delete this chat?", "대화를 지울까요?"),
            body = tr("“${conv.title}” and all its messages will be deleted. This can't be undone.", "‘${conv.title}’ 대화와 메시지가 모두 지워져요. 되돌릴 수 없어요."),
            confirm = tr("Delete", "삭제"),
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
private fun ConversationRow(conv: Conversation, selected: Boolean, time: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = pu
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.bubble else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = tr("Delete chat", "대화 삭제"),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            conv.title.ifBlank { tr("New chat", "새 대화") },
            Modifier.weight(1f),
            fontSize = 14.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Text(time, style = MonoStyle, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.textSub)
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
    onDelete: (SidebarProject) -> Unit,
    onAddSource: (SidebarProject) -> Unit,
    onRemoveSource: (ProjectSource) -> Unit,
    onSelect: (Long) -> Unit,
) {
    val c = pu
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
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
        projects.forEach { project ->
            val expanded = expandedId == project.id
            val rowShape = RoundedCornerShape(12.dp)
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
                    Text(if (expanded) "▾" else "▸", fontSize = 13.sp, color = c.textSub)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(project.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(project.path, style = MonoStyle, fontSize = 10.sp, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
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
                    val chatIds = runCatching {
                        ProjectRegistry.chatsUnder(project, AppGraph.chatBindings.allBindings())
                    }.getOrDefault(emptyList())
                    Column(Modifier.padding(start = 22.dp, end = 12.dp, bottom = 8.dp)) {
                        Text(
                            tr("Open in explorer", "فتح في المستكشف"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onOpenProject(project) }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Text(
                            tr("Sources", "المصادر"),
                            Modifier.padding(top = 6.dp, bottom = 2.dp),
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
                                            ProjectRegistry.KIND_REPO -> "📅"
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
                            tr("Previous chats", "المحادثات السابقة"),
                            Modifier.padding(top = 6.dp, bottom = 2.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSub,
                        )
                        val titles = conversations.associate { it.id to it.title }
                        if (chatIds.isEmpty()) {
                            Text(tr("Chats bound to this folder appear here", "المحادثات المرتبطة بهذا المجلد تظهر هنا"), fontSize = 12.sp, color = c.textSub)
                        } else {
                            chatIds.forEach { id ->
                                Text(
                                    titles[id] ?: tr("Chat", "محادثة"),
                                    fontSize = 13.sp,
                                    color = if (id == current) c.accent else c.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(role = Role.Button) { onSelect(id) }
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
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "취소"), color = c.text, fontSize = 15.sp) }
        },
    )
}
