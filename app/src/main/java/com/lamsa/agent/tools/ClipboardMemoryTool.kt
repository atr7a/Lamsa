package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

data class ClipboardEntry(
    val id: Long,
    val text: String,
    val createdAtMs: Long,
    val redacted: Boolean,
)

interface ClipboardPort {
    fun read(): String?
    fun write(text: String)
}

interface ClipboardHistoryStore {
    fun record(text: String, createdAtMs: Long, redacted: Boolean): ClipboardEntry
    fun search(query: String?, limit: Int = 20): List<ClipboardEntry>
    fun clear()
}

class InMemoryClipboardHistoryStore : ClipboardHistoryStore {
    private val items = CopyOnWriteArrayList<ClipboardEntry>()
    private var nextId = 0L

    override fun record(text: String, createdAtMs: Long, redacted: Boolean): ClipboardEntry {
        val entry = ClipboardEntry(++nextId, text, createdAtMs, redacted)
        items.add(0, entry)
        return entry
    }

    override fun search(query: String?, limit: Int): List<ClipboardEntry> {
        val q = query?.trim().orEmpty()
        return items
            .filter { q.isEmpty() || it.text.contains(q, ignoreCase = true) }
            .take(limit.coerceIn(1, 100))
    }

    override fun clear() {
        items.clear()
    }
}

/**
 * First-party clipboard reader/writer with opt-in local history and automatic secret redaction.
 */
class ClipboardMemoryTool(
    private val port: ClipboardPort?,
    private val historyStore: ClipboardHistoryStore = InMemoryClipboardHistoryStore(),
    private val enabledProvider: () -> Boolean = { true },
    private val historyOptInProvider: () -> Boolean = { false },
    private val nowMs: () -> Long = System::currentTimeMillis,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "clipboard_read",
            description = "Read the current Android clipboard text (redacting passwords, API keys, and OTPs when storing opt-in history).",
            parameters = schema(),
        ),
        ToolSpec(
            name = "clipboard_write",
            description = "Write text directly to the Android clipboard.",
            parameters = schema(
                required = listOf("text"),
                props = mapOf("text" to prop("string", "Text to copy to the clipboard")),
            ),
        ),
        ToolSpec(
            name = "clipboard_history",
            description = "Search the user's opt-in local clipboard history.",
            parameters = schema(
                props = mapOf(
                    "query" to prop("string", "Optional search substring"),
                    "limit" to prop("integer", "Maximum entries to return (default 10)"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Clipboard capability is disabled in Lamsa Settings.", null, null, null)
        }
        val p = port ?: return ToolResult("ERROR: Clipboard service unavailable.", null, null, null)
        return when (name) {
            "clipboard_read" -> {
                val raw = p.read().orEmpty()
                if (raw.isBlank()) {
                    ToolResult("(clipboard is empty)", null, null, null)
                } else {
                    if (historyOptInProvider()) {
                        val (safe, wasRedacted) = redactSecrets(raw)
                        historyStore.record(safe, nowMs(), wasRedacted)
                    }
                    ToolResult(raw, null, null, null)
                }
            }
            "clipboard_write" -> {
                val text = args["text"]?.jsonPrimitive?.contentOrNull
                    ?: return ToolResult("ERROR: text is required", null, null, null)
                p.write(text)
                if (historyOptInProvider()) {
                    val (safe, wasRedacted) = redactSecrets(text)
                    historyStore.record(safe, nowMs(), wasRedacted)
                }
                ToolResult("OK: copied ${text.length} chars to clipboard.", null, null, null)
            }
            "clipboard_history" -> {
                if (!historyOptInProvider()) {
                    return ToolResult("BLOCKED: Clipboard history is opt-in and currently disabled in Settings.", null, null, null)
                }
                val q = args["query"]?.jsonPrimitive?.contentOrNull
                val limit = args["limit"]?.jsonPrimitive?.intOrNull ?: 10
                val entries = historyStore.search(q, limit)
                if (entries.isEmpty()) {
                    ToolResult("(no matching clipboard history)", null, null, null)
                } else {
                    val out = entries.joinToString("\n") { "#${it.id}: ${it.text}" }
                    ToolResult(out, null, null, null)
                }
            }
            else -> ToolResult("ERROR: unknown tool $name", null, null, null)
        }
    }

    companion object {
        private val SECRET_PATTERNS = listOf(
            Regex("""(?i)(sk-[A-Za-z0-9_-]{16,})"""),
            Regex("""(?i)(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})"""),
            Regex("""(?i)(password|passwd|pwd|secret|token|api[_-]?key)\s*[:=]\s*\S+"""),
            Regex("""(?i)\b(?:otp|code|verification|رمز التحقق|رمز التأكيد)\s*[:#-]?\s*\d{4,8}\b"""),
        )

        fun redactSecrets(input: String): Pair<String, Boolean> {
            var current = input
            var redacted = false
            for (pattern in SECRET_PATTERNS) {
                if (pattern.containsMatchIn(current)) {
                    current = pattern.replace(current, "[REDACTED]")
                    redacted = true
                }
            }
            return current to redacted
        }
    }
}
