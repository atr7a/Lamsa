package com.lamsa.agent.ui.skills

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.ui.theme.LamsaNeonColors

enum class LamsaSkillCategory(val labelEn: String, val labelAr: String) {
    ALL("All", "الكل"),
    PRODUCTIVITY("Productivity", "الإنتاجية"),
    CODING("Coding", "البرمجة"),
    MEDIA("Vision & Media", "الوسائط"),
    SYSTEM("System & Network", "النظام"),
}

data class LamsaSkillCardModel(
    val capability: ToolCapability,
    val titleAr: String,
    val titleEn: String,
    val subtitleAr: String,
    val subtitleEn: String,
    val category: LamsaSkillCategory,
    val iconGlyph: String,
)

object LamsaSkillsCatalog {
    val all: List<LamsaSkillCardModel> = listOf(
        LamsaSkillCardModel(ToolCapability.LAN_HTTP, "الشبكة والراوتر (LAN)", "LAN & Router HTTP", "قراءة وتعديل الراوتر 192.168.1.1 وفحص Ping", "Direct router GET/POST, HTML tables & Ping", LamsaSkillCategory.SYSTEM, "🌐"),
        LamsaSkillCardModel(ToolCapability.WIFI_SCANNER, "ماسح قنوات Wi-Fi", "Wi-Fi Channel Scanner", "تحليل قنوات 1/6/11 وقوة الإشارة dBm", "Analyze 2.4 GHz channel congestion & dBm", LamsaSkillCategory.SYSTEM, "📶"),
        LamsaSkillCardModel(ToolCapability.FILE_WORKBENCH, "إدارة الملفات", "File Workbench", "ضغط وفك ZIP، بحث Regex، كشف التكرارات SHA-256", "Safe ZIP extract, Regex search & SHA-256 duplicates", LamsaSkillCategory.CODING, "📁"),
        LamsaSkillCardModel(ToolCapability.NOTIFICATION_BRAIN, "ذكاء الإشعارات", "Notification Brain", "تلخيص الإشعارات، استخراج OTP، والرد المباشر", "Summarize alerts, extract OTP & RemoteInput reply", LamsaSkillCategory.PRODUCTIVITY, "🔔"),
        LamsaSkillCardModel(ToolCapability.CLIPBOARD_MEMORY, "ذاكرة الحافظة", "Clipboard Memory", "قراءة وكتابة الحافظة مع سجل محلي وحجب الأسرار", "Read/write clipboard with redacted opt-in history", LamsaSkillCategory.PRODUCTIVITY, "📋"),
        LamsaSkillCardModel(ToolCapability.DIRECT_INTENT, "التنفيذ الفوري (Intents)", "Direct Intents", "فتح التطبيقات والإعدادات والاتصال بخطوة واحدة", "1-step apps, settings, dial, SMS & share", LamsaSkillCategory.SYSTEM, "⚡"),
        LamsaSkillCardModel(ToolCapability.ROUTINE_ENGINE, "محرك الروتين والأوضاع", "Routine Engine", "قواعد عربية وأوضاع نوم/تركيز/ألعاب/توفير طاقة", "Arabic rules & Sleep/Focus/Gaming/Power profiles", LamsaSkillCategory.PRODUCTIVITY, "⚙️"),
        LamsaSkillCardModel(ToolCapability.DEVICE_CONTEXT, "التحكم بالجهاز والطقس", "Device & Live Weather", "السطوع، الصوت، الكشاف، البطارية وطقس Open-Meteo", "Audio, brightness, torch, battery & Open-Meteo", LamsaSkillCategory.SYSTEM, "📱"),
        LamsaSkillCardModel(ToolCapability.FLOATING_VISION, "الرؤية العائمة والألعاب", "Floating Vision & OCR", "قراءة/ترجمة الشاشة، شبكة 0..1000 وتكبير 2x", "ML Kit OCR, 0..1000 grid, 2x zoom & game input", LamsaSkillCategory.MEDIA, "👁️"),
        LamsaSkillCardModel(ToolCapability.SHIZUKU_POWER, "طبقة قوة Shizuku", "Shizuku Power Layer", "أوامر نظام دقيقة بدون Root ولا Termux", "Optional Shizuku tap/swipe & shell allowlist", LamsaSkillCategory.CODING, "🛡️"),
    )

    fun filter(category: LamsaSkillCategory): List<LamsaSkillCardModel> =
        if (category == LamsaSkillCategory.ALL) all else all.filter { it.category == category }
}

@Composable
fun LamsaSkillsHubScreen(
    selectedCategory: LamsaSkillCategory,
    onSelectCategory: (LamsaSkillCategory) -> Unit,
    onOpenSkill: (LamsaSkillCardModel) -> Unit,
    arabic: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LamsaNeonColors.ObsidianBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (arabic) "المهارات (Skills)" else "Skills & Native Tools",
            color = LamsaNeonColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LamsaSkillCategory.entries) { cat ->
                val active = cat == selectedCategory
                val shape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .clip(shape)
                        .background(if (active) LamsaNeonColors.NeonViolet else LamsaNeonColors.GlassCard)
                        .border(1.dp, if (active) LamsaNeonColors.NeonLavender else LamsaNeonColors.GlassBorder, shape)
                        .clickable { onSelectCategory(cat) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (arabic) cat.labelAr else cat.labelEn,
                        color = LamsaNeonColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(LamsaSkillsCatalog.filter(selectedCategory), key = { it.capability.preferenceKey }) { item ->
                val shape = RoundedCornerShape(18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(LamsaNeonColors.GlassCard)
                        .border(1.dp, LamsaNeonColors.GlassBorder, shape)
                        .clickable { onOpenSkill(item) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.iconGlyph, fontSize = 22.sp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (arabic) item.titleAr else item.titleEn,
                            color = LamsaNeonColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (arabic) item.subtitleAr else item.subtitleEn,
                            color = LamsaNeonColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Text("›", color = LamsaNeonColors.NeonLavender, fontSize = 20.sp)
                }
            }
        }
    }
}
