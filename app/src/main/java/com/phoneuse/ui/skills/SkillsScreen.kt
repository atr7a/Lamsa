package com.phoneuse.ui.skills

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.app.AppGraph
import com.phoneuse.i18n.Lang
import com.phoneuse.skills.Skill
import com.phoneuse.skills.SkillCategory
import com.phoneuse.skills.SkillDownload
import com.phoneuse.skills.SkillParser
import com.phoneuse.skills.SkillStore
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.launch
import java.io.File

private data class SkillEntry(val glyph: String, val title: String, val detail: String, val tint: Color, val skill: Skill, val mine: Boolean)

private fun t(en: String, ar: String) = if (Lang.arabic) ar else en

private fun label(category: SkillCategory) = when (category) {
    SkillCategory.PRODUCTIVITY -> t("Productivity", "الإنتاجية")
    SkillCategory.CODING -> t("Coding", "البرمجة")
    SkillCategory.MEDIA -> t("Media", "الوسائط")
    SkillCategory.SYSTEM -> t("System", "النظام")
}

private fun builtIn(glyph: String, tint: Long, name: String, category: SkillCategory, title: String, detail: String, instructions: String) =
    SkillEntry(glyph, title, detail, Color(tint), Skill(name, detail, category, instructions), false)

private fun builtIns() = listOf(
    builtIn("</>", 0xFFB58AFF, "software-engineering", SkillCategory.CODING, t("Coding & development", "البرمجة والتطوير"),
        t("Create, edit and run projects", "إنشاء وتعديل وتشغيل المشاريع"),
        "Act as my software engineering assistant. Inspect the project files before proposing changes, explain risks and verify every change."),
    builtIn("▤", 0xFFE5A33B, "file-management", SkillCategory.PRODUCTIVITY, t("File management", "إدارة الملفات"),
        t("Browse, create and organize files", "استعراض وإنشاء وتنظيم الملفات"),
        "Help me inspect and organize my files. Show exact paths and preview changes before anything destructive."),
    builtIn("◎", 0xFF38BDF8, "web-research", SkillCategory.PRODUCTIVITY, t("Browsing & research", "التصفح والبحث"),
        t("Search the web and summarize results", "البحث في الويب وتلخيص النتائج"),
        "Research this topic with current, credible sources. Separate verified facts from inference and cite the evidence."),
    builtIn("✎", 0xFFC084FC, "content-writing", SkillCategory.MEDIA, t("Content creation", "إنشاء المحتوى"),
        t("Write, edit and generate content", "كتابة وتحرير وتوليد المحتوى"),
        "Help me create original, well-structured content for my audience. Avoid filler and invented claims."),
    builtIn("▧", 0xFF45C78A, "image-analysis", SkillCategory.MEDIA, t("Image analysis", "تحليل الصور"),
        t("Understand images and extract details", "فهم الصور واستخراج المعلومات"),
        "Analyze the image I provide. Describe only what is visible, state uncertainty and never invent text."),
    builtIn("▣", 0xFF55A6E8, "device-control", SkillCategory.SYSTEM, t("Device control", "التحكم بالجهاز"),
        t("Carry out tasks on Android", "تنفيذ أوامر على نظام أندرويد"),
        "Complete my Android task. Read the current screen first, act one step at a time on exactly identified controls and verify each result."),
)

@Composable
fun SkillsScreen(
    onBack: () -> Unit,
    onChoose: (String) -> Boolean,
    onHome: () -> Unit,
    onChats: () -> Unit,
    onProjects: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    val context = LocalContext.current
    val store = remember { SkillStore(File(context.filesDir, "skills")) }
    var saved by remember { mutableStateOf(store.list()) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<SkillCategory?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }

    val entries = saved.map { SkillEntry("★", it.name, it.description, c.accent, it, true) } + builtIns()
    val shown = entries.filter {
        (category == null || it.skill.category == category) &&
            (query.isBlank() || it.title.contains(query.trim(), true) || it.detail.contains(query.trim(), true))
    }

    Column(modifier.fillMaxSize().background(c.bg)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(t("Back", "رجوع"), color = c.accent) }
                Text(t("Skills", "المهارات (Skills)"), Modifier.weight(1f), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = { adding = true },
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
                ) { Text(t("+ Add skill", "+ إضافة مهارة")) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t("Search", "بحث")) })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf<SkillCategory?>(null) + SkillCategory.entries).forEach { item ->
                    val on = item == category
                    Text(
                        item?.let { label(it) } ?: t("All", "الكل"),
                        Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) c.primary else c.surface)
                            .clickable { category = item }.padding(horizontal = 16.dp, vertical = 10.dp),
                        color = if (on) c.onPrimary else c.textSub,
                        fontSize = 13.sp,
                    )
                }
            }
            if (shown.isEmpty()) Text(t("No matching skills", "لا توجد مهارات مطابقة"), color = c.textSub, fontSize = 13.sp)
            shown.forEach { entry ->
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape)
                        .clickable {

                            onChoose(SkillParser.prompt(entry.skill))
                        }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(entry.tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Text(entry.glyph, color = entry.tint, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(entry.detail, color = c.textSub, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2)
                    }
                    if (entry.mine) {
                        TextButton(onClick = { deleting = entry.skill.name }) { Text(t("Delete", "حذف"), color = c.danger) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().padding(6.dp)) {
            NavItem("⌂", t("Home", "الرئيسية"), false, Modifier.weight(1f), onHome)
            NavItem("☰", t("Chats", "المحادثات"), false, Modifier.weight(1f), onChats)
            NavItem("▤", t("Projects", "المشاريع"), false, Modifier.weight(1f), onProjects)
            NavItem("▦", t("Skills", "المهارات"), true, Modifier.weight(1f), {})
            NavItem("⚙", t("Settings", "الإعدادات"), false, Modifier.weight(1f), onSettings)
        }
    }

    if (adding) {
        AddSkillDialog(
            busy = busy,
            onBusy = { busy = it },
            onSave = { text ->
                val ok = store.save(text) is SkillParser.Result.Ok
                if (ok) {
                    saved = store.list()
                    adding = false
                }
                ok
            },
            onDismiss = { adding = false },
        )
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(t("Delete skill?", "حذف المهارة؟")) },
            text = { Text(name) },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(name)
                    saved = store.list()
                    deleting = null
                }) { Text(t("Delete", "حذف"), color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("Cancel", "إلغاء")) } },
        )
    }
}

@Composable
private fun NavItem(glyph: String, title: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = pu
    val color = if (selected) c.accent else c.textSub
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (selected) c.accentSoft else Color.Transparent)
            .clickable(onClick = onClick).heightIn(min = 52.dp).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(glyph, color = color, fontSize = 18.sp)
        Text(title, color = color, fontSize = 11.sp, maxLines = 1)
    }
}

/** Paste or download a SKILL.md, read it in full, then save. */
@Composable
private fun AddSkillDialog(
    busy: Boolean,
    onBusy: (Boolean) -> Unit,
    onSave: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val c = pu
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable {
        mutableStateOf("---\nname: my-skill\ndescription: \ncategory: productivity\n---\n\n")
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Add skill", "إضافة مهارة")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(t("GitHub link to SKILL.md", "رابط SKILL.md من GitHub")) })
                TextButton(
                    enabled = !busy && link.isNotBlank(),
                    onClick = {
                        onBusy(true)
                        error = null
                        scope.launch {
                            val downloaded = try {
                                SkillDownload.fetch(AppGraph.http, link)
                            } finally {
                                onBusy(false)
                            }
                            if (downloaded == null) {
                                error = t("Couldn't download a skill from this link", "تعذّر تنزيل مهارة من هذا الرابط")
                            } else {
                                text = downloaded
                            }
                        }
                    },
                ) { Text(if (busy) t("Downloading…", "جارٍ التنزيل…") else t("Preview from link", "معاينة من الرابط")) }
                Text(
                    t("Read the whole text before saving. A skill from someone else can ask the agent to do unwanted things.",
                        "اقرأ النص كاملاً قبل الحفظ. قد تطلب مهارة من شخص آخر من الوكيل أشياء لا تريدها."),
                    color = c.textSub, fontSize = 12.sp,
                )
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp), label = { Text("SKILL.md") })
                error?.let { Text(it, color = c.danger, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (!onSave(text)) {
                    error = t("Needs a lowercase name (a-z, 0-9, -), a description and instructions",
                        "يلزم اسم بحروف إنجليزية صغيرة وأرقام وشرطة، ووصف، وتعليمات")
                }
            }) { Text(t("Save", "حفظ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel", "إلغاء")) } },
    )
}
