package com.lamsa.agent.security

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class AuditCategory {
    TOOL,
    TERMINAL,
    FILE,
    GIT,
    NETWORK,
    APPROVAL,
    SECURITY,
}

@Serializable
data class AuditEntry(
    val timestampMs: Long,
    val category: AuditCategory,
    val action: String,
    val target: String,
    val outcome: String,
    val details: String = "",
)

/**
 * Append-only local audit log in JSONL format. Every field is automatically passed through
 * [SecretRedactor.redact] before persisting to disk.
 */
class AuditLog(
    private val file: File? = null,
    private val maxInMemory: Int = 500,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val memoryEntries = ArrayDeque<AuditEntry>()

    @Synchronized
    fun record(
        category: AuditCategory,
        action: String,
        target: String,
        outcome: String,
        details: String = "",
    ): AuditEntry {
        val entry = AuditEntry(
            timestampMs = now(),
            category = category,
            action = SecretRedactor.redact(action),
            target = SecretRedactor.redact(target),
            outcome = SecretRedactor.redact(outcome),
            details = SecretRedactor.redact(details.take(1000)),
        )
        if (memoryEntries.size >= maxInMemory) memoryEntries.removeFirst()
        memoryEntries.addLast(entry)
        file?.let { f ->
            f.parentFile?.mkdirs()
            f.appendText(json.encodeToString(entry) + "\n")
        }
        return entry
    }

    @Synchronized
    fun recent(limit: Int = 100): List<AuditEntry> {
        val fromDisk = file?.takeIf { it.isFile }?.readLines()?.takeLast(limit)?.mapNotNull { line ->
            runCatching { json.decodeFromString<AuditEntry>(line) }.getOrNull()
        }
        return if (fromDisk != null && fromDisk.isNotEmpty()) fromDisk else memoryEntries.toList().takeLast(limit)
    }

    @Synchronized
    fun exportJsonl(): String = recent(maxInMemory).joinToString("\n") { json.encodeToString(it) }

    @Synchronized
    fun clear() {
        memoryEntries.clear()
        file?.takeIf { it.exists() }?.writeText("")
    }
}
