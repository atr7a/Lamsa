package com.lamsa.agent.core

enum class ExecutionPath {
    /** Priority 1: Immediate 1-step native Kotlin tool / Android API / Intent (zero screen taps). */
    DIRECT_INTERNAL,
    /** Priority 2: Jump directly via Intent / Deep Link, then perform a single confirmation tap. */
    HYBRID_INTENT_PLUS_TAP,
    /** Priority 3 (last resort): Visual / Accessibility screen automation for games, Canvas, or closed apps. */
    GUI_VISION,
}

data class RoutingDecision(
    val path: ExecutionPath,
    val selectedTools: List<String>,
    val rationale: String,
)

/**
 * Direct-First vs. Screen-Tap decision engine and Dynamic Tool Filter.
 * Ensures Lamsa uses native 1-step Kotlin tools before ever touching GUI/screen automation,
 * and injects only the 2-4 most relevant tool families per turn.
 */
object ExecutionDecisionRouter {

    fun route(userRequest: String, availableTools: Collection<String>): RoutingDecision {
        val q = userRequest.lowercase()
        val available = availableTools.toSet()

        fun pick(vararg preferred: String): List<String> =
            preferred.filter { it in available }.ifEmpty { preferred.toList() }

        return when {
            matchesAny(q, "192.168.", "10.0.", "router", "راوتر", "مودم", "modem", "ping", "http://", "lan") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("lan_http_request", "lan_ping", "wifi_scan_channels"),
                    rationale = "Use LanHttpTool directly instead of opening a browser for LAN/router tasks.",
                )

            matchesAny(q, "wifi", "wi-fi", "واي فاي", "الوايفاي", "channel", "قناة", "ssid", "gateway", "signal", "إشارة") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("wifi_scan_channels", "lan_ping", "device_status"),
                    rationale = "Use WifiScannerTool directly to inspect Wi-Fi metrics and channel congestion.",
                )

            matchesAny(q, "clipboard", "الحافظة", "نسخ", "لصق", "copied", "paste") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("clipboard_read", "clipboard_write", "clipboard_history"),
                    rationale = "Use ClipboardMemoryTool directly for clipboard read/write/history.",
                )

            matchesAny(q, "zip", "unzip", "extract", "regex", "duplicate", "مكرر", "ضغط", "فك ضغط", "ملف", "مجلد", "folder", "file") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("list_dir", "search_files", "move_files", "copy_file", "rename_file", "trash_files"),
                    rationale = "Use FileWorkbench directly instead of opening a file manager app.",
                )

            matchesAny(q, "flashlight", "كشاف", "volume", "صوت", "brightness", "سطوع", "alarm", "منبه", "timer", "مؤقت", "call", "اتصل", "sms", "رسالة") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("flashlight", "set_volume", "set_alarm", "set_timer", "call", "send_sms", "device_status"),
                    rationale = "Use native Device/Phone tools in 1 step instead of navigating Settings.",
                )

            matchesAny(q, "notification", "إشعار", "اشعار", "otp", "رمز التحقق", "reply", "رد على") ->
                RoutingDecision(
                    path = ExecutionPath.DIRECT_INTERNAL,
                    selectedTools = pick("notifications_recent", "dismiss_notifications", "sms_search"),
                    rationale = "Use Notification tools directly instead of opening messaging apps.",
                )

            matchesAny(q, "open ", "افتح ", "settings", "إعدادات", "map", "خريطة", "route", "طريق") ->
                RoutingDecision(
                    path = ExecutionPath.HYBRID_INTENT_PLUS_TAP,
                    selectedTools = pick("open_app", "open_uri", "open_route", "tap"),
                    rationale = "Jump directly via Intent first, then tap only if a final confirmation is needed.",
                )

            else ->
                RoutingDecision(
                    path = ExecutionPath.GUI_VISION,
                    selectedTools = pick("get_screen", "tap", "type_text", "scroll", "screenshot"),
                    rationale = "Fall back to Accessibility/Vision screen control for interactive apps or games.",
                )
        }
    }

    private fun matchesAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }
}
