package com.lamsa.agent.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList

@Serializable
data class EpisodicMemoryItem(
    val id: Long,
    val chatId: Long,
    val text: String,
    val tags: List<String> = emptyList(),
    val createdAtMs: Long,
)

@Serializable
data class AuditLogEntry(
    val timestampMs: Long,
    val toolName: String,
    val outcome: String,
    val durationMs: Long,
)

/**
 * Cross-chat episodic memory store with top-3 auto-recall, JSON export, bulk delete,
 * and JSONL audit log export.
 */
class CrossChatEpisodicStore {
    private val items = CopyOnWriteArrayList<EpisodicMemoryItem>()
    private val auditEntries = CopyOnWriteArrayList<AuditLogEntry>()
    private var nextId = 0L
    private val json = Json { prettyPrint = false; encodeDefaults = true }

    fun add(chatId: Long, text: String, tags: List<String> = emptyList(), createdAtMs: Long = System.currentTimeMillis()): EpisodicMemoryItem {
        val item = EpisodicMemoryItem(++nextId, chatId, text.trim(), tags, createdAtMs)
        items.add(item)
        return item
    }

    /** Auto-recalls the top [limit] (default 3) most relevant memories across all previous chats. */
    fun autoRecall(query: String, excludeChatId: Long? = null, limit: Int = 3): List<EpisodicMemoryItem> {
        val tokens = query.lowercase()
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.length >= 2 }
            .toSet()
        if (tokens.isEmpty()) return emptyList()
        return items
            .asSequence()
            .filter { excludeChatId == null || it.chatId != excludeChatId }
            .map { item ->
                val haystack = (item.text + " " + item.tags.joinToString(" ")).lowercase()
                val score = tokens.count { tok -> haystack.contains(tok) }
                item to score
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<EpisodicMemoryItem, Int>> { it.second }.thenByDescending { it.first.createdAtMs })
            .take(limit.coerceIn(1, 10))
            .map { it.first }
            .toList()
    }

    fun exportMemoriesJson(): String = json.encodeToString(items.toList())

    fun bulkDeleteAll(): Int {
        val count = items.size
        items.clear()
        return count
    }

    fun recordAudit(toolName: String, outcome: String, durationMs: Long, timestampMs: Long = System.currentTimeMillis()) {
        auditEntries += AuditLogEntry(timestampMs, toolName, outcome, durationMs)
    }

    fun exportAuditJsonl(): String =
        auditEntries.joinToString("\n") { json.encodeToString(it) }

    fun size(): Int = items.size
}
