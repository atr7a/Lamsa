package com.lamsa.agent.ui.skills

import android.net.Uri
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
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.R
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import com.lamsa.agent.skills.LoadedSkill
import com.lamsa.agent.skills.SkillInstaller
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.LamsaNeonColors
import com.lamsa.agent.ui.theme.PlexMono
import com.lamsa.agent.ui.theme.PuIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.ByteArrayOutputStream

private data class SkillEntry(
    val icon: ImageVector,
    val titleEn: String,
    val titleAr: String,
    val detailEn: String,
    val detailAr: String,
    val toolsBadge: String,
    val prompt: String,
    val tint: Color,
)

@Composable
fun SkillsScreen(onBack: () -> Unit, onChoose: (String) -> Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ar = Lang.arabic

    val primarySkillsDir = remember { GitHubSkillSourceRegistry.vaultDir(context.filesDir) }
    val installer = remember { SkillInstaller(primarySkillsDir, visibleMirrorRoot = null, http = AppGraph.http) }

    var customSkills by remember { mutableStateOf<List<LoadedSkill>>(emptyList()) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var previewSkill by remember { mutableStateOf<Pair<String, String>?>(null) }
    var skillQuery by remember { mutableStateOf("") }
    var skillScope by remember { mutableStateOf("all") }

    fun refreshSkills() {
        runCatching { GitHubSkillSourceRegistry.migrateLegacySkills(context.filesDir) }
        customSkills = installer.listInstalled()
    }

    fun installSkillIntoUnifiedVault(rawMarkdown: String): SkillInstaller.InstallResult {
        // Validate before writing; the registry's vault is the single runtime source of truth.
        val preview = installer.validateAndPreview(rawMarkdown)
        val installed = GitHubSkillSourceRegistry.importSkillMarkdown(
            rawMarkdown = rawMarkdown,
            slugHint = preview.skill.name,
            appFilesRoot = context.filesDir,
        )
        return SkillInstaller.InstallResult(
            skill = preview.skill.copy(sourcePath = installed.file.path),
            primaryPath = installed.file.path,
            mirrorPath = null,
        )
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
                        val resolver = context.contentResolver
                        val displayName = uri.lastPathSegment.orEmpty()
                        val mime = resolver.getType(uri).orEmpty()
                        val isZip = mime.equals("application/zip", ignoreCase = true) ||
                            displayName.endsWith(".zip", ignoreCase = true)
                        val imported = if (isZip) {
                            val temporary = File(context.cacheDir, "skill-import-${java.util.UUID.randomUUID()}.zip")
                            try {
                                val input = resolver.openInputStream(uri) ?: error("Could not open the selected archive.")
                                input.use { source ->
                                    temporary.outputStream().buffered().use { destination ->
                                        val buffer = ByteArray(8 * 1024)
                                        var total = 0L
                                        while (true) {
                                            val read = source.read(buffer)
                                            if (read < 0) break
                                            total += read
                                            require(total <= 4L * 1024L * 1024L) { "Skill ZIP exceeds the 4 MiB import limit." }
                                            destination.write(buffer, 0, read)
                                        }
                                    }
                                }
                                GitHubSkillSourceRegistry.importSkillArchive(temporary, context.filesDir)
                            } finally {
                                temporary.delete()
                            }
                        } else {
                            val input = resolver.openInputStream(uri) ?: error("Could not open the selected SKILL.md.")
                            val bytes = ByteArrayOutputStream(4096).use { output ->
                                input.use { source ->
                                    val buffer = ByteArray(8 * 1024)
                                    var total = 0
                                    while (true) {
                                        val read = source.read(buffer)
                                        if (read < 0) break
                                        total += read
                                        require(total <= 256 * 1024) { "SKILL.md exceeds the 256 KiB import limit." }
                                        output.write(buffer, 0, read)
                                    }
                                }
                                output.toByteArray()
                            }
                            val raw = String(bytes, Charsets.UTF_8)
                            installSkillIntoUnifiedVault(raw).let { result ->
                                GitHubSkillSourceRegistry.listInstalledSkills(context.filesDir)
                                    .firstOrNull { it.file.path == result.primaryPath }
                                    ?: error("The imported skill could not be verified in the vault.")
                            }
                        }
                        if (ar) "تم تثبيت المهارة «${imported.title}» بنجاح" else "Installed skill '${imported.title}'"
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
        SkillEntry(
            icon = PuIcons.Terminal,
            titleEn = "Software Engineering Agent",
            titleAr = "وكيل هندسة البرمجيات",
            detailEn = "Inspect codebase, plan surgical diffs, and verify changes",
            detailAr = "فحص المشروع، تخطيط التعديلات الجراحية، والتحقق من الكود",
            toolsBadge = "Patch · Grep · Git",
            prompt = "Act as my software engineering assistant. Inspect the current project and its files before proposing or applying changes. Explain risks and verify every change.",
            tint = Color(0xFFA855F7),
        ),
        SkillEntry(
            icon = PuIcons.Folder,
            titleEn = "Workspace & File Workbench",
            titleAr = "إدارة الملفات ومساحة العمل",
            detailEn = "Search, organize, compress ZIP, and detect SHA-256 duplicates",
            detailAr = "البحث، التنظيم، ضغط ZIP، وكشف التكرارات بالبصمة",
            toolsBadge = "Glob · ZIP · SHA-256",
            prompt = "Help me inspect and organize my project files. Show exact paths and preview changes before destructive operations.",
            tint = Color(0xFFF59E0B),
        ),
        SkillEntry(
            icon = PuIcons.Search,
            titleEn = "Deep Web & Docs Research",
            titleAr = "البحث العميق والوثائق",
            detailEn = "Cross-check live documentation and cite verified sources",
            detailAr = "استخراج الوثائق الحية ومقارنة الأدلة مع ذكر المصادر",
            toolsBadge = "WebFetch · Context7",
            prompt = "Research this topic using current, credible sources. Separate verified facts from inference and cite the evidence.",
            tint = Color(0xFF38BDF8),
        ),
        SkillEntry(
            icon = PuIcons.Lines,
            titleEn = "Technical Writing & Specs",
            titleAr = "الكتابة التقنية وصناعة المحتوى",
            detailEn = "Draft structured specs, PRs, and bilingual documentation",
            detailAr = "صياغة المواصفات، تقارير الأخطاء، والمحتوى المنظم",
            toolsBadge = "Markdown · DOCX · PDF",
            prompt = "Help me create original, well-structured content. Match the intended audience and avoid generic filler or fabricated claims.",
            tint = Color(0xFFC084FC),
        ),
        SkillEntry(
            icon = PuIcons.Camera,
            titleEn = "UI & Screenshot Inspector",
            titleAr = "فاحص الصور ولقطات الشاشة",
            detailEn = "Extract OCR text, UI bugs, and layout issues from screenshots",
            detailAr = "قراءة لقطات الشاشة واستخراج الأخطاء والتفاصيل الظاهرة",
            toolsBadge = "Vision · OCR · 0..1000",
            prompt = "Analyze the image I provide. Describe only what is visible, distinguish uncertainty, and do not invent text or interface elements.",
            tint = Color(0xFF34D399),
        ),
        SkillEntry(
            icon = PuIcons.Phone,
            titleEn = "Android Device Operator",
            titleAr = "التحكم الذكي بالجهاز",
            detailEn = "Execute Android actions with screen verification & risk guard",
            detailAr = "تنفيذ مهام أندرويد خطوة بخطوة مع فحص الأمان",
            toolsBadge = "Accessibility · Shizuku",
            prompt = "Help me complete the requested Android task. Inspect the current screen, identify exact controls, act one step at a time, and verify each important result before continuing.",
            tint = Color(0xFF60A5FA),
        ),
    )

    Column(
        modifier
            .fillMaxSize()
            .background(LamsaNeonColors.ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(PuIcons.Back, if (ar) "رجوع" else "Back", onBack, tint = LamsaNeonColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LamsaNeonColors.GlassCard)
                    .border(1.dp, LamsaNeonColors.GlassBorder, RoundedCornerShape(999.dp))
                    .clickable { Lang.setUiLanguage(context, !ar) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (ar) "AR | EN" else "EN | AR",
                    color = LamsaNeonColors.NeonLavender,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Text(
            if (ar) "مكتبة المهارات" else "Skills Library",
            color = LamsaNeonColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = if (ar) "مسارات عمل وكيل حقيقية مع دعم استيراد مهارات SKILL.md محلياً أو عبر رابط مباشر." else "Real agent workflows plus instant local/URL SKILL.md import.",
            color = LamsaNeonColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        OutlinedTextField(
            value = skillQuery,
            onValueChange = { skillQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(PuIcons.Search, contentDescription = null, tint = LamsaNeonColors.NeonLavender) },
            placeholder = { Text(if (ar) "ابحث عن مهارة أو أداة أو مجال" else "Search skills, tools or domains") },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = LamsaNeonColors.TextPrimary,
                unfocusedTextColor = LamsaNeonColors.TextPrimary,
                focusedBorderColor = LamsaNeonColors.NeonLavender,
                unfocusedBorderColor = LamsaNeonColors.GlassBorder,
                cursorColor = LamsaNeonColors.NeonLavender,
            ),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "all" to if (ar) "الكل" else "All",
                "installed" to if (ar) "المثبتة" else "Installed",
                "builtin" to if (ar) "المدمجة" else "Built-in",
            ).forEach { (key, label) ->
                val selected = skillScope == key
                val chip = RoundedCornerShape(999.dp)
                Box(
                    Modifier
                        .clip(chip)
                        .background(if (selected) LamsaNeonColors.NeonViolet.copy(alpha = 0.24f) else LamsaNeonColors.GlassCard)
                        .border(1.dp, if (selected) LamsaNeonColors.NeonLavender else LamsaNeonColors.GlassBorder, chip)
                        .clickable { skillScope = key }
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                ) {
                    Text(label, color = if (selected) LamsaNeonColors.NeonLavender else LamsaNeonColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val btnShape = RoundedCornerShape(14.dp)
            Box(
                Modifier
                    .weight(1f)
                    .clip(btnShape)
                    .background(LamsaNeonColors.NeonViolet.copy(alpha = 0.22f))
                    .border(1.dp, LamsaNeonColors.NeonLavender.copy(alpha = 0.55f), btnShape)
                    .clickable { filePicker.launch(arrayOf("text/*", "application/zip", "application/octet-stream")) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (ar) "+ استيراد من جهازي" else "+ Import File", color = LamsaNeonColors.NeonLavender, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(btnShape)
                    .background(LamsaNeonColors.GlassCard)
                    .border(1.dp, LamsaNeonColors.GlassBorder, btnShape)
                    .clickable { showUrlDialog = true }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (ar) "↓ تحميل من رابط" else "↓ From URL", color = LamsaNeonColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        statusBanner?.let { banner ->
            Text(banner, color = LamsaNeonColors.NeonLavender, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }

        val normalizedQuery = skillQuery.trim().lowercase()
        val filteredCustomSkills = customSkills.filter { skill ->
            skillScope != "builtin" && (
                normalizedQuery.isBlank() ||
                    skill.name.lowercase().contains(normalizedQuery) ||
                    skill.description.lowercase().contains(normalizedQuery) ||
                    skill.instructions.lowercase().contains(normalizedQuery)
                )
        }
        val filteredBuiltInSkills = skills.filter { skill ->
            skillScope != "installed" && (
                normalizedQuery.isBlank() ||
                    skill.titleEn.lowercase().contains(normalizedQuery) ||
                    skill.titleAr.contains(normalizedQuery) ||
                    skill.detailEn.lowercase().contains(normalizedQuery) ||
                    skill.detailAr.contains(normalizedQuery) ||
                    skill.toolsBadge.lowercase().contains(normalizedQuery)
                )
        }

        if (filteredCustomSkills.isNotEmpty()) {
            Text(
                text = if (ar) "المهارات المثبّتة (${filteredCustomSkills.size})" else "Installed Skills (${filteredCustomSkills.size})",
                color = LamsaNeonColors.NeonLavender,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            filteredCustomSkills.forEach { custom ->
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(LamsaNeonColors.GlassCard)
                        .border(1.dp, LamsaNeonColors.NeonViolet.copy(alpha = 0.45f), shape)
                        .clickable { previewSkill = custom.name to custom.instructions }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(LamsaNeonColors.NeonViolet.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PuIcons.Sparkle, contentDescription = null, tint = LamsaNeonColors.NeonLavender, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(custom.name, color = LamsaNeonColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            custom.description.ifBlank { if (ar) "مهارة SKILL.md مخصّصة" else "Custom SKILL.md workflow" },
                            color = LamsaNeonColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    var on by remember(custom.name) {
                        mutableStateOf(custom.name.lowercase() !in com.lamsa.agent.skills.SkillSwitches.off(context))
                    }
                    com.lamsa.agent.ui.theme.PuSwitch(
                        on,
                        { value ->
                            on = value
                            com.lamsa.agent.skills.SkillSwitches.set(context, custom.name, value)
                        },
                        custom.name,
                    )
                    TextButton(
                        onClick = {
                            GitHubSkillSourceRegistry.deleteSkill(custom.name, context.filesDir)
                            refreshSkills()
                        },
                    ) {
                        Text(if (ar) "حذف" else "Delete", color = Color(0xFFFF6B8B), fontSize = 12.sp)
                    }
                }
            }
        }

        Text(
            text = if (ar) "وكلاء المهارات المدمجون" else "Built-in Agent Workflows",
            color = LamsaNeonColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
        )

        if (filteredCustomSkills.isEmpty() && filteredBuiltInSkills.isEmpty()) {
            Text(
                if (ar) "لا توجد مهارات تطابق البحث" else "No skills match this search",
                color = LamsaNeonColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        }

        filteredBuiltInSkills.forEach { skill ->
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(LamsaNeonColors.GlassCard)
                    .border(1.dp, LamsaNeonColors.GlassBorder, shape)
                    .clickable { previewSkill = (if (ar) skill.titleAr else skill.titleEn) to skill.prompt }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(skill.tint.copy(alpha = 0.16f))
                        .border(1.dp, skill.tint.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(skill.icon, contentDescription = null, tint = skill.tint, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (ar) skill.titleAr else skill.titleEn, color = LamsaNeonColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (ar) skill.detailAr else skill.detailEn, color = LamsaNeonColors.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                    Text(
                        text = skill.toolsBadge,
                        color = skill.tint,
                        fontSize = 10.5.sp,
                        fontFamily = PlexMono,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(LamsaNeonColors.NeonViolet.copy(alpha = 0.22f))
                        .clickable { onChoose(skill.prompt) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(if (ar) "تشغيل" else "Run", color = LamsaNeonColors.NeonLavender, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    previewSkill?.let { (title, instructions) ->
        AlertDialog(
            onDismissRequest = { previewSkill = null },
            containerColor = LamsaNeonColors.GlassCard,
            shape = RoundedCornerShape(22.dp),
            title = { Text(title, color = LamsaNeonColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(instructions, color = LamsaNeonColors.TextSecondary, fontSize = 12.5.sp, lineHeight = 19.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    previewSkill = null
                    onChoose(instructions)
                }) {
                    Text(if (ar) "تفعيل في المحادثة" else "Activate in Chat", color = LamsaNeonColors.NeonLavender, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { previewSkill = null }) {
                    Text(if (ar) "إغلاق" else "Close", color = LamsaNeonColors.TextSecondary)
                }
            },
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            containerColor = LamsaNeonColors.GlassCard,
            shape = RoundedCornerShape(22.dp),
            title = { Text(if (ar) "تحميل مهارة SKILL.md من رابط" else "Download SKILL.md from URL", color = LamsaNeonColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text(stringResource(R.string.skill_url_placeholder), color = LamsaNeonColors.TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = LamsaNeonColors.TextPrimary,
                        unfocusedTextColor = LamsaNeonColors.TextPrimary,
                        focusedBorderColor = LamsaNeonColors.NeonLavender,
                        unfocusedBorderColor = LamsaNeonColors.GlassBorder,
                    ),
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
                    Text(if (ar) "تثبيت" else "Install", color = LamsaNeonColors.NeonLavender, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text(if (ar) "إلغاء" else "Cancel", color = LamsaNeonColors.TextSecondary)
                }
            },
        )
    }
}
