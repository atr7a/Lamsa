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

data class DirectIntentRequest(
    val action: String,
    val dataUri: String? = null,
    val packageName: String? = null,
    val extras: Map<String, String> = emptyMap(),
)

interface DirectIntentLauncher {
    fun launch(request: DirectIntentRequest): Result<String>
}

/**
 * First-party 1-step Android Intent launcher (apps, system settings, dial/SMS, URLs, share).
 * Eliminates multi-tap navigation through Settings or launchers.
 */
class DirectIntentTool(
    private val launcher: DirectIntentLauncher?,
    private val enabledProvider: () -> Boolean = { true },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "direct_intent_action",
            description = "Execute an immediate 1-step Android Intent: open a system settings screen (wifi, bluetooth, display, sound, battery, storage, accessibility, apps), open a URL, dial a number, compose SMS, or share text.",
            parameters = schema(
                required = listOf("kind"),
                props = mapOf(
                    "kind" to prop("string", "Action kind: settings | url | dial | sms | share | app"),
                    "target" to prop("string", "Settings key, URL, phone number, package name, or text to share"),
                    "body" to prop("string", "Optional message body for sms or subject for share"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Direct Intent capability is disabled in Lamsa Settings.", null, null, null)
        }
        val l = launcher ?: return ToolResult("ERROR: DirectIntentLauncher unavailable.", null, null, null)
        val kind = args["kind"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
            ?: return ToolResult("ERROR: kind is required", null, null, null)
        val target = args["target"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val body = args["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val req = buildRequest(kind, target, body)
            ?: return ToolResult("ERROR: unsupported direct intent kind='$kind' target='$target'", null, null, null)
        return l.launch(req).fold(
            onSuccess = { ToolResult("OK: $it", null, null, null) },
            onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
        )
    }

    companion object {
        private val SETTINGS_ACTIONS = mapOf(
            "wifi" to "android.settings.WIFI_SETTINGS",
            "bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
            "display" to "android.settings.DISPLAY_SETTINGS",
            "sound" to "android.settings.SOUND_SETTINGS",
            "battery" to "android.settings.BATTERY_SAVER_SETTINGS",
            "storage" to "android.settings.INTERNAL_STORAGE_SETTINGS",
            "accessibility" to "android.settings.ACCESSIBILITY_SETTINGS",
            "apps" to "android.settings.APPLICATION_SETTINGS",
            "location" to "android.settings.LOCATION_SOURCE_SETTINGS",
            "network" to "android.settings.WIRELESS_SETTINGS",
        )

        fun buildRequest(kind: String, target: String, body: String = ""): DirectIntentRequest? = when (kind) {
            "settings" -> {
                val action = SETTINGS_ACTIONS[target.lowercase()] ?: "android.settings.SETTINGS"
                DirectIntentRequest(action = action)
            }
            "url" -> {
                if (!target.startsWith("http://") && !target.startsWith("https://")) null
                else DirectIntentRequest(action = "android.intent.action.VIEW", dataUri = target)
            }
            "dial" -> {
                if (target.isBlank()) null
                else DirectIntentRequest(action = "android.intent.action.DIAL", dataUri = "tel:$target")
            }
            "sms" -> {
                if (target.isBlank()) null
                else DirectIntentRequest(
                    action = "android.intent.action.SENDTO",
                    dataUri = "smsto:$target",
                    extras = if (body.isNotBlank()) mapOf("sms_body" to body) else emptyMap(),
                )
            }
            "share" -> {
                if (target.isBlank()) null
                else DirectIntentRequest(
                    action = "android.intent.action.SEND",
                    extras = buildMap {
                        put("android.intent.extra.TEXT", target)
                        if (body.isNotBlank()) put("android.intent.extra.SUBJECT", body)
                    },
                )
            }
            "app" -> {
                if (target.isBlank()) null
                else DirectIntentRequest(action = "android.intent.action.MAIN", packageName = target)
            }
            else -> null
        }
    }
}
