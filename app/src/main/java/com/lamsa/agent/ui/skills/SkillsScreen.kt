package com.lamsa.agent.ui.skills

import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.skills.LoadedSkill
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import com.lamsa.agent.skills.SkillInstaller
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.stringResource
import com.lamsa.agent.R

private data class SkillEntry(
    val glyph: String,
    val titleEn: String,
    val titleAr: String,
    val detailEn: String,
    val detailAr: String,
    val prompt: String,
    val tint: Color,
)

@Composable
fun SkillsScreen(onBack: () -> Unit, onChoose: (String) -> Boolean, modifier: Modifier = Modifier) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ar = Lang.arabic

    val primarySkillsDir = remember { File(context.filesDir, "lamsa_skills").apply { mkdirs() } }
    val mirrorSkillsDir = remember {
        runCatching {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Lamsa/skills")
        }.getOrNull()
    }
    val installer = remember { SkillInstaller(primarySkillsDir, mirrorSkillsDir, AppGraph.http) }

    var customSkills by remember { mutableStateOf<List<LoadedSkill>>(emptyList()) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    fun refreshSkills() {
        customSkills = installer.listInstalled()
        // Migrate skills installed by older app versions so slash commands see every on-disk SKILL.md.
        val vaultSlugs = GitHubSkillSourceRegistry.listInstalledSkills(context.filesDir).map { it.slug }.toSet()
        customSkills.filterNot { it.name in vaultSlugs }.forEach { skill ->
            runCatching {
                GitHubSkillSourceRegistry.createCustomSkill(
                    slug = skill.name,
                    title = skill.name,
                    description = skill.description,
                    instructions = skill.instructions,
                    appFilesRoot = context.filesDir,
                    sourceRepo = "legacy-local-import",
                )
            }
        }
    }

    fun installSkillIntoUnifiedVault(rawMarkdown: String): SkillInstaller.InstallResult {
        val installed = installer.installMarkdown(rawMarkdown)
        // Keep the legacy Skills screen and the live slash-command registry on the same installed skill.
        GitHubSkillSourceRegistry.createCustomSkill(
            slug = installed.skill.name,
            title = installed.skill.name,
            description = installed.skill.description,
            instructions = installed.skill.instructions,
            appFilesRoot = context.filesDir,
            sourceRepo = "local-import",
        )
        return installed
    }


    LaunchedEffect(Unit) {
        Lang.loadPersistedLocale(context)
        refreshSkills()
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    runCatching {
                        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
                        val res = installSkillIntoUnifiedVault(raw)
                        if (ar) "تم تثبيت المهارة «${res.skill.name}» بنجاح" else "Installed skill '${res.skill.name}'"
                    }.getOrElse { e ->
                        if (ar) "فشل استيراد المهارة: ${e.message}" else "Import failed: ${e.message}"
                    }
                }
                refreshSkills()
                statusBanner = msg
            }
        }
    }

    val skills = listOf(
        SkillEntry("⌘", "Software engineering", "هندسة البرمجيات", "Plan, build, debug and review projects", "تخطيط المشاريع وبناؤها وتصحيحها ومراجعتها", "Act as my software engineering assistant. Inspect the current project and its files before proposing or applying changes. Explain risks and verify every change.", Color(0xFF9B5CFF)),
        SkillEntry("▤", "Files & workspace", "الملفات ومساحة العمل", "Search, organize, edit and package files", "البحث عن الملفات وتنظيمها وتحريرها وتجميعها", "Help me inspect and organize my project files. Show exact paths and preview changes before destructive operations.", Color(0xFFE5A33B)),
        SkillEntry("◎", "Research & web", "البحث والويب", "Research sources and compare evidence", "البحث في المصادر ومقارنة الأدلة", "Research this topic using current, credible sources. Separate verified facts from inference and cite the evidence.", Color(0xFF38BDF8)),
        SkillEntry("✎", "Writing & content", "الكتابة وصناعة المحتوى", "Draft, refine and structure original content", "كتابة المحتوى وصقله وتنظيمه", "Help me create original, well-structured content. Match the intended audience and avoid generic filler or fabricated claims.", Color(0xFFB58AFF)),
        SkillEntry("▧", "Image understanding", "فهم الصور", "Read screenshots and extract visible details", "قراءة لقطات الشاشة واستخراج التفاصيل الظاهرة", "Analyze the image I provide. Describe only what is visible, distinguish uncertainty, and do not invent text or interface elements.", Color(0xFF45C78A)),
        SkillEntry("▣", "Device operations", "التحكم بالجهاز", "Operate Android with screen-state verification", "تنفيذ مهام Android مع التحقق من حالة الشاشة", "Help me complete the requested Android task. Inspect the current screen, identify exact controls, act one step at a time, and verify each important result before continuing.", Color(0xFF55A6E8)),
    )

    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(if (ar) "رجوع" else "Back", color = c.accent) }
            Spacer(Modifier.weight(1f))
            // Instant in-app AR | EN UI language toggle (does not change phone system locale)
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(999.dp))
                    .clickable { Lang.setUiLanguage(context, !ar) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (ar) "AR | EN" else "EN | AR",
                    color = c.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Text(if (ar) "مكتبة المهارات" else "Skills library", color = c.text, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text(
            text = if (ar) "مسارات عمل جاهزة مع دعم استيراد مهارات SKILL.md محلياً أو عبر رابط مباشر." else "Ready workflows plus instant local/URL SKILL.md import.",
            color = c.textSub,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )

        // Import from Device (SAF) & Download from HTTPS URL buttons
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val btnShape = RoundedCornerShape(14.dp)
            Box(
                Modifier
                    .weight(1f)
                    .clip(btnShape)
                    .background(c.accent.copy(alpha = 0.16f))
                    .border(1.dp, c.accent.copy(alpha = 0.45f), btnShape)
                    .clickable { filePicker.launch(arrayOf("text/*", "application/octet-stream")) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (ar) "+ استيراد من جهازي" else "+ Import File", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(btnShape)
                    .background(c.surface)
                    .border(1.dp, c.line, btnShape)
                    .clickable { showUrlDialog = true }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (ar) "↓ تحميل من رابط" else "↓ From URL", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        statusBanner?.let { banner ->
            Text(banner, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }

        // Installed Custom SKILL.md cards
        if (customSkills.isNotEmpty()) {
            Text(
                text = if (ar) "المهارات المثبّتة (${customSkills.size})" else "Installed Skills (${customSkills.size})",
                color = c.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            customSkills.forEach { custom ->
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(c.surface)
                        .border(1.dp, c.accent.copy(alpha = 0.4f), shape)
                        .clickable { onChoose("Apply skill '${custom.name}':\n${custom.instructions}") }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(custom.name, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            custom.description.ifBlank { custom.sourcePath },
                            color = c.textSub,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                    TextButton(
                        onClick = {
                            installer.deleteSkill(custom.name)
                            GitHubSkillSourceRegistry.deleteSkill(custom.name, context.filesDir)
                            refreshSkills()
                        },
                    ) {
                        Text(if (ar) "حذف" else "Delete", color = Color(0xFFFF6B8B), fontSize = 12.sp)
                    }
                }
            }
        }

        // Built-in Skills
        skills.forEach { skill ->
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.surface)
                    .border(1.dp, c.line, shape)
                    .clickable { onChoose(skill.prompt) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(skill.tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(skill.glyph, color = skill.tint, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (ar) skill.titleAr else skill.titleEn, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (ar) skill.detailAr else skill.detailEn, color = c.textSub, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Text("›", color = c.accent, fontSize = 24.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text(if (ar) "تحميل مهارة SKILL.md من رابط" else "Download SKILL.md from URL") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text(stringResource(R.string.skill_url_placeholder)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = urlInput.trim()
                        showUrlDialog = false
                        scope.launch {
                            val msg = withContext(Dispatchers.IO) {
                                runCatching {
                                    val raw = installer.downloadFromUrl(target)
                                    val res = installSkillIntoUnifiedVault(raw)
                                    if (ar) "تم تحميل وتثبيت «${res.skill.name}»" else "Downloaded & installed '${res.skill.name}'"
                                }.getOrElse { e ->
                                    if (ar) "فشل التحميل: ${e.message}" else "Download failed: ${e.message}"
                                }
                            }
                            refreshSkills()
                            statusBanner = msg
                        }
                    },
                ) {
                    Text(if (ar) "تثبيت" else "Install")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        )
    }
}
