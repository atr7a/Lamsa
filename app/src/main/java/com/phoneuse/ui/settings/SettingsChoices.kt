package com.phoneuse.ui.settings

import com.phoneuse.i18n.tr
import com.phoneuse.app.AssistAction
import com.phoneuse.app.ControlSpeed
import com.phoneuse.app.FontSize
import com.phoneuse.app.QuietHours
import com.phoneuse.app.ScreenContent
import com.phoneuse.app.UnfoldedLayout
import com.phoneuse.app.VoiceLanguage
import com.phoneuse.agent.policy.AutonomyLevel
import com.phoneuse.agent.policy.ToolCapability

/** The settings that open a choice dialog. */
enum class Choice { RETENTION, ASSIST, SPEED, SUMMARY, QUIET, FONT, UNFOLDED, VOICE, SCREEN, AUTONOMY }

val RETENTION_LABELS get() = listOf(30 to tr("30 days", "30일"), 90 to tr("90 days", "90일"), 365 to tr("1 year", "1년"), 0 to tr("Forever", "무기한"))
val ASSIST_LABELS get() = listOf(AssistAction.SUGGEST to tr("Ideas for this screen", "이 화면으로 할 일"), AssistAction.TYPE to tr("Talk right away", "바로 말하기"))
val SPEED_LABELS get() = listOf(ControlSpeed.FAST to tr("Fast", "빠르게"), ControlSpeed.NORMAL to tr("Normal", "보통"), ControlSpeed.SLOW to tr("Slow", "천천히"))
val FONT_LABELS get() = listOf(FontSize.DEFAULT to tr("Default", "기본"), FontSize.LARGE to tr("Large", "크게"), FontSize.LARGEST to tr("Largest", "아주 크게"))
val UNFOLDED_LABELS get() = listOf(UnfoldedLayout.SIDE_BY_SIDE to tr("Chat + result side by side", "대화 + 결과 나란히"), UnfoldedLayout.CHAT_ONLY to tr("Chat only", "대화만"))
val VOICE_LABELS get() = listOf(VoiceLanguage.KOREAN to "한국어", VoiceLanguage.ARABIC to "العربية", VoiceLanguage.ENGLISH to "English", VoiceLanguage.SYSTEM to tr("Device language", "기기 언어"))
val SCREEN_LABELS get() = listOf(ScreenContent.ALL to tr("Everything", "전부"), ScreenContent.TEXT_ONLY to tr("Text only", "글자만"))

/** "오늘 요약 받기" times (minutes of the day); -1 = off. */
val SUMMARY_OPTIONS = listOf(-1, 7 * 60, 8 * 60, 12 * 60, 18 * 60, 20 * 60, 21 * 60, 22 * 60)

/** "방해하지 않는 시간" spans; the first is off. */
val QUIET_OPTIONS = listOf(
    QuietHours(on = false),
    QuietHours(true, 22 * 60, 7 * 60),
    QuietHours(true, 23 * 60, 7 * 60),
    QuietHours(true, 23 * 60, 6 * 60),
    QuietHours(true, 0, 8 * 60),
)

fun <T> label(options: List<Pair<T, String>>, value: T): String = options.firstOrNull { it.first == value }?.second.orEmpty()

private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

fun summaryLabel(minute: Int): String = if (minute < 0) tr("Off", "끄기") else hhmm(minute)

/** "23:00–07:00", or "끄기". */
fun quietLabel(q: QuietHours): String = if (!q.on) tr("Off", "끄기") else "${hhmm(q.startMin)}–${hhmm(q.endMin)}"

val AUTONOMY_LEVEL_LABELS get() = listOf(
    AutonomyLevel.GUIDED to tr("Guided", "موجّه"),
    AutonomyLevel.AUTONOMOUS to tr("Autonomous", "مستقل"),
    AutonomyLevel.FULL_POWER_USER to tr("Full Power-User", "تحكم متقدم كامل"),
)

fun toolCapabilityTitle(tool: ToolCapability): String = when (tool) {
    ToolCapability.LAN_HTTP -> tr("LAN router access", "الوصول إلى الراوتر المحلي")
    ToolCapability.WIFI_SCANNER -> tr("Wi-Fi diagnostics", "تشخيص Wi-Fi")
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
    ToolCapability.LAN_HTTP -> tr("Local network HTTP access; router authentication remains user-controlled.", "اتصال HTTP بالشبكة المحلية؛ تبقى مصادقة الراوتر تحت تحكمك.")
    ToolCapability.WIFI_SCANNER -> tr("Read Wi-Fi details and scan only when Android permits it.", "قراءة تفاصيل Wi-Fi والمسح ضمن أذونات Android.")
    ToolCapability.FILE_WORKBENCH -> tr("File operations remain scoped to granted storage access.", "تظل عمليات الملفات ضمن صلاحيات التخزين الممنوحة.")
    ToolCapability.NOTIFICATION_BRAIN -> tr("Notification access and replies require Android authorization.", "يتطلب الوصول للإشعارات والردود تفويض Android.")
    ToolCapability.CLIPBOARD_MEMORY -> tr("Clipboard history is opt-in and secret values must be redacted.", "سجل الحافظة اختياري ويجب حجب القيم السرية.")
    ToolCapability.DIRECT_INTENT -> tr("Launch approved Android activities without bypassing confirmation gates.", "فتح أنشطة Android المسموحة دون تجاوز بوابات التأكيد.")
    ToolCapability.ROUTINE_ENGINE -> tr("Scheduled actions remain subject to the same execution policy.", "تخضع الإجراءات المجدولة لسياسة التنفيذ نفسها.")
    ToolCapability.DEVICE_CONTEXT -> tr("Device and location details are collected only with their permissions.", "لا تُجمع تفاصيل الجهاز والموقع إلا بالأذونات اللازمة.")
    ToolCapability.FLOATING_VISION -> tr("Screen capture respects secure-window and Android restrictions.", "يحترم التقاط الشاشة قيود النوافذ الآمنة وAndroid.")
    ToolCapability.SHIZUKU_POWER -> tr("Requires a separately authorized Shizuku service; no root bypass.", "يتطلب خدمة Shizuku مفوضة بشكل مستقل؛ دون تجاوز Root.")
}
