package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

enum class LamsaProfile(val id: String, val labelEn: String, val labelAr: String, val actions: List<String>) {
    SLEEP(
        id = "sleep",
        labelEn = "Sleep",
        labelAr = "نوم",
        actions = listOf("dnd:on", "brightness:15%", "media_volume:10%"),
    ),
    FOCUS(
        id = "focus",
        labelEn = "Focus",
        labelAr = "تركيز",
        actions = listOf("dnd:priority", "notifications:quiet"),
    ),
    GAMING(
        id = "gaming",
        labelEn = "Gaming",
        labelAr = "ألعاب",
        actions = listOf("dnd:on", "brightness:80%", "media_volume:75%"),
    ),
    POWER_SAVER(
        id = "power_saver",
        labelEn = "Power Saver",
        labelAr = "توفير طاقة",
        actions = listOf("brightness:25%", "flashlight:off", "background_sync:low"),
    ),
}

data class ParsedAutomationRule(
    val triggerType: String,
    val triggerValue: String,
    val actionSummary: String,
)

/**
 * First-party Routine Engine supporting Arabic/English automation rules and 4 instant device profiles.
 */
class RoutineEngineTool(
    private val enabledProvider: () -> Boolean = { true },
    private val onActivateProfile: (LamsaProfile) -> String = { "Activated profile ${it.labelEn}: ${it.actions.joinToString(", ")}" },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "activate_profile",
            description = "Activate a built-in Lamsa device profile: sleep (نوم), focus (تركيز), gaming (ألعاب), or power_saver (توفير طاقة).",
            parameters = schema(
                required = listOf("profile"),
                props = mapOf("profile" to prop("string", "Profile name in English or Arabic")),
            ),
        ),
        ToolSpec(
            name = "parse_automation_rule",
            description = "Parse a natural-language Arabic or English automation rule (time, battery, wifi, or location -> action).",
            parameters = schema(
                required = listOf("rule_text"),
                props = mapOf("rule_text" to prop("string", "Natural-language automation rule")),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Routine Engine capability is disabled in Lamsa Settings.", null, null, null)
        }
        return when (name) {
            "activate_profile" -> {
                val raw = args["profile"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val profile = resolveProfile(raw)
                    ?: return ToolResult("ERROR: unknown profile '$raw'. Use sleep, focus, gaming, or power_saver.", null, null, null)
                ToolResult("OK: ${onActivateProfile(profile)}", null, null, null)
            }
            "parse_automation_rule" -> {
                val ruleText = args["rule_text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val parsed = parseRule(ruleText)
                    ?: return ToolResult("ERROR: could not parse rule from '$ruleText'", null, null, null)
                ToolResult("OK: trigger=${parsed.triggerType}(${parsed.triggerValue}) -> ${parsed.actionSummary}", null, null, null)
            }
            else -> ToolResult("ERROR: unknown tool $name", null, null, null)
        }
    }

    companion object {
        fun resolveProfile(input: String): LamsaProfile? {
            val q = input.trim().lowercase()
            return when {
                q in setOf("sleep", "نوم", "وضع النوم") -> LamsaProfile.SLEEP
                q in setOf("focus", "تركيز", "وضع التركيز") -> LamsaProfile.FOCUS
                q in setOf("gaming", "game", "ألعاب", "العاب", "وضع الألعاب") -> LamsaProfile.GAMING
                q in setOf("power_saver", "power", "battery", "توفير طاقة", "توفير الطاقة") -> LamsaProfile.POWER_SAVER
                else -> null
            }
        }

        fun parseRule(text: String): ParsedAutomationRule? {
            if (text.isBlank()) return null
            val lower = text.lowercase()
            val batteryMatch = Regex("""(\d{1,3})\s*%""").find(lower)
            val hhmmMatch = Regex("""\b(\d{1,2}:\d{2})\s*(am|pm|صباحا|صباحاً|مساء|مساءً)?\b""").find(lower)
            val ampmHourMatch = Regex("""\b(\d{1,2})\s*(am|pm)\b""").find(lower)
            val arabicHourMatch = Regex("""(?:الساعة|ساعة|عند)\s*(\d{1,2})(?::(\d{2}))?\s*(صباحا|صباحاً|مساء|مساءً|ليلا|ليلاً)?""").find(lower)
            return when {
                batteryMatch != null && (lower.contains("battery") || lower.contains("بطارية") || lower.contains("شحن")) ->
                    ParsedAutomationRule("battery", "${batteryMatch.groupValues[1]}%", text)
                hhmmMatch != null -> {
                    val suffix = hhmmMatch.groupValues[2].takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                    ParsedAutomationRule("time", "${hhmmMatch.groupValues[1]}$suffix", text)
                }
                ampmHourMatch != null -> {
                    val h = ampmHourMatch.groupValues[1].toIntOrNull() ?: 0
                    val mer = ampmHourMatch.groupValues[2]
                    val hour24 = when {
                        mer == "pm" && h in 1..11 -> h + 12
                        mer == "am" && h == 12 -> 0
                        else -> h
                    }
                    ParsedAutomationRule("time", "%02d:00".format(hour24), text)
                }
                arabicHourMatch != null -> {
                    val h = arabicHourMatch.groupValues[1].toIntOrNull() ?: 0
                    val min = arabicHourMatch.groupValues[2].ifBlank { "00" }
                    val mer = arabicHourMatch.groupValues[3]
                    val hour24 = when {
                        (mer.startsWith("مساء") || mer.startsWith("ليل")) && h in 1..11 -> h + 12
                        mer.startsWith("صباح") && h == 12 -> 0
                        else -> h
                    }
                    ParsedAutomationRule("time", "%02d:%s".format(hour24, min), text)
                }
                lower.contains("charging") || lower.contains("charger") || lower.contains("الشحن") || lower.contains("شاحن") ->
                    ParsedAutomationRule("power", "charging", text)
                lower.contains("headphone") || lower.contains("earphone") || lower.contains("bluetooth") || lower.contains("سماع") || lower.contains("بلوتوث") ->
                    ParsedAutomationRule("device", "audio_connected", text)
                lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("واي فاي") ->
                    ParsedAutomationRule("wifi", "connected", text)
                lower.contains("home") || lower.contains("work") || lower.contains("البيت") || lower.contains("المنزل") || lower.contains("العمل") ->
                    ParsedAutomationRule("location", "geofence", text)
                else -> null
            }
        }
    }
}
