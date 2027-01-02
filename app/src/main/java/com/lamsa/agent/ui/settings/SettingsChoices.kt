package com.lamsa.agent.ui.settings

import com.lamsa.agent.i18n.tr
import com.lamsa.agent.app.AssistAction
import com.lamsa.agent.app.ControlSpeed
import com.lamsa.agent.app.FontSize
import com.lamsa.agent.app.QuietHours
import com.lamsa.agent.app.ScreenContent
import com.lamsa.agent.app.UnfoldedLayout
import com.lamsa.agent.app.VoiceLanguage
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.PermissionMode
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.policy.ToolCapability

/** The settings that open a choice dialog. */
enum class Choice { RETENTION, ASSIST, SPEED, SUMMARY, QUIET, FONT, UNFOLDED, VOICE, SCREEN, AUTONOMY, PERMISSION }

val RETENTION_LABELS get() = listOf(30 to tr("30 days", "30 يوماً"), 90 to tr("90 days", "90 يوماً"), 365 to tr("1 year", "سنة واحدة"), 0 to tr("Forever", "دائماً"))
val ASSIST_LABELS get() = listOf(AssistAction.SUGGEST to tr("Ideas for this screen", "اقتراحات لهذه الشاشة"), AssistAction.TYPE to tr("Talk right away", "تحدث مباشرة"))
val SPEED_LABELS get() = listOf(ControlSpeed.FAST to tr("Fast", "سريع"), ControlSpeed.NORMAL to tr("Normal", "عادي"), ControlSpeed.SLOW to tr("Slow", "بطيء"))
val FONT_LABELS get() = listOf(FontSize.DEFAULT to tr("Default", "افتراضي"), FontSize.LARGE to tr("Large", "كبير"), FontSize.LARGEST to tr("Largest", "أكبر"))
val UNFOLDED_LABELS get() = listOf(UnfoldedLayout.SIDE_BY_SIDE to tr("Chat + result side by side", "المحادثة والنتائج جنباً إلى جنب"), UnfoldedLayout.CHAT_ONLY to tr("Chat only", "المحادثة فقط"))
val VOICE_LABELS get() = listOf(VoiceLanguage.ARABIC to "العربية", VoiceLanguage.ENGLISH to "English", VoiceLanguage.SYSTEM to tr("Device language", "لغة الجهاز"))
val SCREEN_LABELS get() = listOf(ScreenContent.ALL to tr("Everything", "الكل"), ScreenContent.TEXT_ONLY to tr("Text only", "نص فقط"))

val AUTO_SYNC_LABELS get() = listOf(
    "off" to tr("Off", "متوقف"),
    "google_drive" to tr("Google Drive (Lamsa Backups)", "Google Drive (Lamsa Backups)"),
    "github_gist" to tr("GitHub Private Gist", "GitHub Gist خاص"),
    "saf_local" to tr("SAF Encrypted Export", "ملف SAF مشفر"),
)

/** Daily summary times (minutes of the day); -1 = off. */
val SUMMARY_OPTIONS = listOf(-1, 7 * 60, 8 * 60, 12 * 60, 18 * 60, 20 * 60, 21 * 60, 22 * 60)

/** Quiet hours spans; the first is off. */
val QUIET_OPTIONS = listOf(
    QuietHours(on = false),
    QuietHours(true, 22 * 60, 7 * 60),
    QuietHours(true, 23 * 60, 7 * 60),
    QuietHours(true, 23 * 60, 6 * 60),
    QuietHours(true, 0, 8 * 60),
)

fun <T> label(options: List<Pair<T, String>>, value: T): String = options.firstOrNull { it.first == value }?.second.orEmpty()

private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

fun summaryLabel(minute: Int): String = if (minute < 0) tr("Off", "متوقف") else hhmm(minute)

fun quietLabel(q: QuietHours): String = if (!q.on) tr("Off", "متوقف") else "${hhmm(q.startMin)}–${hhmm(q.endMin)}"

val AUTONOMY_LEVEL_LABELS get() = listOf(
    AutonomyLevel.GUIDED to tr("Guided", "موجّه"),
    AutonomyLevel.AUTONOMOUS to tr("Autonomous", "مستقل"),
    AutonomyLevel.FULL_POWER_USER to tr("Full Power-User", "تحكم متقدم كامل"),
)

val PERMISSION_LEVEL_LABELS get() = listOf(
    PermissionMode.ASK_ALWAYS to tr("Ask always", "اسأل دائمًا"),
    PermissionMode.GUIDED to tr("Medium", "متوسط"),
    PermissionMode.ALLOW_THIS_TASK to tr("This task", "هذه المهمة"),
    PermissionMode.ALLOW_ALWAYS to tr("Full power", "صلاحيات كاملة"),
)

fun toolCapabilityTitle(tool: ToolCapability): String = when (tool) {
    ToolCapability.FILE_WORKBENCH -> tr("File workbench", "ورشة إدارة الملفات")
    ToolCapability.NOTIFICATION_BRAIN -> tr("Notification actions", "إجراءات الإشعارات")
    ToolCapability.CLIPBOARD_MEMORY -> tr("Clipboard memory", "ذاكرة الحافظة")
    ToolCapability.DIRECT_INTENT -> tr("Direct Android intents", "أوامر Android المباشرة")
    ToolCapability.ROUTINE_ENGINE -> tr("Routine automation", "أتمتة الروتينات")
    ToolCapability.DEVICE_CONTEXT -> tr("Device and live context", "سياق الجهاز المباشر")
    ToolCapability.FLOATING_VISION -> tr("Floating vision", "الرؤية العائمة")
    ToolCapability.SHIZUKU_POWER -> tr("Shizuku power tools", "أدوات Shizuku المتقدمة")
}

fun toolCapabilityDescription(tool: ToolCapability): String = when (tool) {
    ToolCapability.FILE_WORKBENCH -> tr("File operations remain scoped to granted storage access.", "تظل عمليات الملفات ضمن صلاحيات التخزين الممنوحة.")
    ToolCapability.NOTIFICATION_BRAIN -> tr("Notification access and replies require Android authorization.", "يتطلب الوصول للإشعارات والردود تفويض Android.")
    ToolCapability.CLIPBOARD_MEMORY -> tr("Clipboard history is opt-in and secret values must be redacted.", "سجل الحافظة اختياري ويجب حجب القيم السرية.")
    ToolCapability.DIRECT_INTENT -> tr("Launch approved Android activities without bypassing confirmation gates.", "فتح أنشطة Android المسموحة دون تجاوز بوابات التأكيد.")
    ToolCapability.ROUTINE_ENGINE -> tr("Scheduled actions remain subject to the same execution policy.", "تخضع الإجراءات المجدولة لسياسة التنفيذ نفسها.")
    ToolCapability.DEVICE_CONTEXT -> tr("Device and location details are collected only with their permissions.", "لا تُجمع تفاصيل الجهاز والموقع إلا بالأذونات اللازمة.")
    ToolCapability.FLOATING_VISION -> tr("Screen capture respects secure-window and Android restrictions.", "يحترم التقاط الشاشة قيود النوافذ الآمنة وAndroid.")
    ToolCapability.SHIZUKU_POWER -> tr("Requires a separately authorized Shizuku service; no root bypass.", "يتطلب خدمة Shizuku مفوضة بشكل مستقل؛ دون تجاوز Root.")
}

fun extendedCapabilityTitle(cap: ExtendedCapability): String = when (cap) {
    ExtendedCapability.WEATHER_OPEN_METEO -> tr("Live Weather (Open-Meteo)", "الطقس الحي (Open-Meteo)")
    ExtendedCapability.MEDIA_DOWNLOAD -> tr("Media & URL Downloader", "تنزيل الوسائط والملفات")
    ExtendedCapability.GOOGLE_DRIVE_MCP -> tr("Google Drive MCP", "تكامل Google Drive MCP")
    ExtendedCapability.DOCUMENT_FORMATS -> tr("Universal Documents (PDF/DOCX/XLSX)", "المستندات الشاملة (PDF/DOCX/XLSX)")
    ExtendedCapability.AUTO_SYNC -> tr("Encrypted Auto-Sync", "المزامنة المشفرة التلقائية")
    ExtendedCapability.NETWORK_VPN -> tr("DNS VPN (Network)", "شبكة VPN لنظام أسماء النطاقات (الشبكة)")
    ExtendedCapability.TELEGRAM_STORAGE -> tr("Telegram Vault", "خزنة Telegram")
    ExtendedCapability.TELEGRAM_AUTO_SYNC -> tr("Telegram automatic backup", "النسخ التلقائي إلى Telegram")
}

fun extendedCapabilityDescription(cap: ExtendedCapability): String = when (cap) {
    ExtendedCapability.WEATHER_OPEN_METEO -> tr("Fetch live Open-Meteo forecasts using validated coordinates (no API key required).", "جلب الطقس المباشر عبر Open-Meteo بإحداثيات مدققة دون مفتاح API.")
    ExtendedCapability.MEDIA_DOWNLOAD -> tr("Download media and direct URLs into Lamsa Downloads with filename sanitization and size caps.", "تنزيل الوسائط والروابط المباشرة مع تعقيم الأسماء وحدود الحجم.")
    ExtendedCapability.GOOGLE_DRIVE_MCP -> tr("Browse Drive folders, manage Lamsa Backups, and read/upload files.", "استعراض مجلدات Drive وإدارة مجلد Lamsa Backups وقراءة/رفع الملفات.")
    ExtendedCapability.DOCUMENT_FORMATS -> tr("Create and read PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT, and ZIP.", "إنشاء وقراءة ملفات PDF وDOCX وXLSX وCSV وJSON وMarkdown وHTML وZIP.")
    ExtendedCapability.AUTO_SYNC -> tr("Automatically sync AES-256-GCM encrypted backups and API key vaults across reinstalls.", "مزامنة النسخ الاحتياطية وخزنة المفاتيح بتشفير AES-256-GCM.")
    ExtendedCapability.NETWORK_VPN -> tr("Local DNS VPN with DoH resolution and ad-block; no traffic proxy, deny-by-default.", "شبكة VPN محلية لأسماء النطاقات مع DoH وحظر الإعلانات؛ دون وكيل حركة، محظورة افتراضيًا.")
    ExtendedCapability.TELEGRAM_STORAGE -> tr("Store encrypted Lamsa backups in your selected Telegram Vault channel.", "تخزين نسخ Lamsa المشفرة في قناة خزنة Telegram المحددة.")
    ExtendedCapability.TELEGRAM_AUTO_SYNC -> tr("Back up Lamsa data to Telegram automatically when enabled.", "نسخ بيانات Lamsa احتياطياً إلى Telegram تلقائياً عند التفعيل.")
}
