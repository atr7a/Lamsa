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

data class ActiveNotificationItem(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAtMs: Long,
    val canDirectReply: Boolean = false,
)

interface NotificationBrainSource {
    fun listActive(): List<ActiveNotificationItem>
    fun directReply(notificationKey: String, replyText: String): Result<String>
    fun dismiss(notificationKey: String): Boolean
}

/**
 * First-party Notification Brain: summarizes active notifications, extracts OTP verification codes,
 * and sends direct replies via Android RemoteInput without opening the messaging app.
 */
class NotificationBrainTool(
    private val source: NotificationBrainSource?,
    private val enabledProvider: () -> Boolean = { true },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "notification_brain_summary",
            description = "Summarize active Android notifications, optionally extracting the latest OTP verification code.",
            parameters = schema(
                props = mapOf(
                    "mode" to prop("string", "summary | otp (default summary)"),
                ),
            ),
        ),
        ToolSpec(
            name = "notification_direct_reply",
            description = "Reply directly to a notification using Android RemoteInput without opening the app.",
            parameters = schema(
                required = listOf("key", "reply_text"),
                props = mapOf(
                    "key" to prop("string", "Notification key from notification_brain_summary"),
                    "reply_text" to prop("string", "Reply message to send"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Notification Brain capability is disabled in Lamsa Settings.", null, null, null)
        }
        val src = source ?: return ToolResult("ERROR: Notification access is not enabled.", null, null, null)
        return when (name) {
            "notification_brain_summary" -> {
                val mode = args["mode"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: "summary"
                val items = src.listActive().sortedByDescending { it.postedAtMs }
                if (mode == "otp") {
                    val otp = items.firstNotNullOfOrNull { item ->
                        extractOtp("${item.title} ${item.text}")?.let { code -> item to code }
                    }
                    if (otp == null) {
                        ToolResult("No OTP verification code found in active notifications.", null, null, null)
                    } else {
                        ToolResult("OTP: ${otp.second} (from ${otp.first.title} / ${otp.first.packageName})", null, null, null)
                    }
                } else {
                    if (items.isEmpty()) {
                        ToolResult("(no active notifications)", null, null, null)
                    } else {
                        val out = items.take(25).joinToString("\n") { n ->
                            val replyTag = if (n.canDirectReply) " [direct_reply]" else ""
                            "- [${n.key}] ${n.packageName} | ${n.title}: ${n.text}$replyTag"
                        }
                        ToolResult(out, null, null, null)
                    }
                }
            }
            "notification_direct_reply" -> {
                val key = args["key"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return ToolResult("ERROR: key is required", null, null, null)
                val replyText = args["reply_text"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return ToolResult("ERROR: reply_text is required", null, null, null)
                src.directReply(key, replyText).fold(
                    onSuccess = { ToolResult("OK: $it", null, null, null) },
                    onFailure = { ToolResult("ERROR: ${it.message}", null, null, null) },
                )
            }
            else -> ToolResult("ERROR: unknown tool $name", null, null, null)
        }
    }

    companion object {
        private val OTP_KEYWORD_PATTERN = Regex(
            """(?i)(?:otp|code|verification|passcode|pin|رمز|التحقق|التأكيد|كود)\D{0,20}(\d{4,8})\b""",
        )
        private val LEADING_OTP_PATTERN = Regex(
            """(?i)\b(\d{4,8})\s+(?:is your|هو رمز|رمز التحقق)""",
        )

        fun extractOtp(text: String): String? =
            OTP_KEYWORD_PATTERN.find(text)?.groupValues?.getOrNull(1)
                ?: LEADING_OTP_PATTERN.find(text)?.groupValues?.getOrNull(1)
    }
}
