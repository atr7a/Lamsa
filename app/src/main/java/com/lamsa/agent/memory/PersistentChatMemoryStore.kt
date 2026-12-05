package com.lamsa.agent.memory

import com.lamsa.agent.core.DeepResearchOrchestrator
import org.json.JSONObject
import java.io.File

/**
 * Persistent Long-Term Conversation Memory store (append-only JSONL on disk).
 * Survives app restarts and automatically builds compacted context summaries for
 * [com.lamsa.agent.models.LamsaLiveLlmPlanner] so Lamsa remembers previous steps.
 */
class PersistentChatMemoryStore(private val storageFile: File) {

    data class MemoryTurn(
        val role: String,
        val content: String,
        val trace: String = "",
        val timestampMs: Long = System.currentTimeMillis(),
    )

    fun append(turn: MemoryTurn) {
        storageFile.parentFile?.mkdirs()
        val obj = JSONObject()
            .put("role", turn.role)
            .put("content", turn.content)
            .put("trace", turn.trace)
            .put("ts", turn.timestampMs)
        storageFile.appendText(obj.toString() + "\n", Charsets.UTF_8)
    }

    fun loadAll(limit: Int = 200): List<MemoryTurn> {
        if (!storageFile.exists() || !storageFile.isFile) return emptyList()
        return storageFile.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .takeLast(limit)
            .mapNotNull { line ->
                runCatching {
                    val obj = JSONObject(line)
                    MemoryTurn(
                        role = obj.optString("role", "user"),
                        content = obj.optString("content", ""),
                        trace = obj.optString("trace", ""),
                        timestampMs = obj.optLong("ts", 0L),
                    )
                }.getOrNull()
            }
    }

    /**
     * Compacts older conversation turns into a concise long-term summary so the model
     * retains multi-step continuity without overflowing the context window.
     */
    fun buildCompactedMemorySummary(recentKeepCount: Int = 6, maxChars: Int = 1_600): String {
        val all = loadAll()
        if (all.size <= recentKeepCount) return ""
        val older = all.dropLast(recentKeepCount)
        val raw = older.joinToString("\n") { t ->
            val prefix = if (t.role == "user") "User" else "Lamsa"
            "$prefix: ${t.content.replace('\n', ' ').take(180)}"
        }
        return DeepResearchOrchestrator.compactToolOutput(raw, maxChars).compactedText
    }

    fun clear() {
        if (storageFile.exists()) storageFile.delete()
    }
}
