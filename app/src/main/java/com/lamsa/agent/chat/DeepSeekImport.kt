package com.lamsa.agent.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest
import java.time.OffsetDateTime

/** Parses one DeepSeek data-export session (export_format_version 3). This is pure Kotlin for JVM tests. */
object DeepSeekImport {
    data class Session(val key: String, val pinned: Boolean, val conversation: RestoredConversation)

    private const val MAX_MESSAGES = 4096

    /** Imports the active message path first, then preserves each alternate leaf as its own conversation. */
    fun parse(raw: String): List<Session> {
        val root = Json.parseToJsonElement(raw) as? JsonObject ?: error("DeepSeek export must be a JSON object.")
        val uuid = root.text("id") ?: error("DeepSeek session has no id.")
        val title = root.text("title")?.ifBlank { null } ?: "Imported DeepSeek chat"
        val pinned = (root["pinned"] as? JsonPrimitive)?.booleanOrNull == true
        val updated = millis(root.text("updated_at")) ?: millis(root.text("inserted_at")) ?: 0L
        val nodes = (root["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: error("DeepSeek session has no messages array.")
        if (nodes.isEmpty()) return emptyList()
        val byId = nodes.mapNotNull { node -> node.text("id")?.let { it to node } }.toMap()
        val parents = nodes.mapNotNull { it.text("parent_id") }.toSet()
        val leaves = nodes.mapNotNull { it.text("id") }.filter { it !in parents }
        val current = root.text("current_message_id")?.takeIf { it in byId }
            ?: leaves.lastOrNull()
            ?: return emptyList()
        val active = path(current, byId)
        val activeIds = active.mapNotNull { it.text("id") }.toSet()
        val branches = listOf(current to active) + leaves
            .filter { it !in activeIds }
            .map { it to path(it, byId) }

        return branches.mapIndexedNotNull { index, (leaf, branchPath) ->
            val key = if (index == 0) uuid else "$uuid#$leaf"
            val id = stableId(key)
            val messages = branchPath.mapNotNull { message(it, updated) }
                .take(MAX_MESSAGES)
                .mapIndexed { messageIndex, item -> item.copy(id = id * MAX_MESSAGES + messageIndex) }
            if (messages.isEmpty()) return@mapIndexedNotNull null
            Session(
                key = key,
                pinned = pinned && index == 0,
                conversation = RestoredConversation(
                    id = id,
                    title = if (index == 0) title else "$title (branch ${index + 1})",
                    updatedAt = updated,
                    thirdPartySeen = true,
                    messages = messages,
                ),
            )
        }
    }

    private fun path(leaf: String, byId: Map<String, JsonObject>): List<JsonObject> {
        val seen = mutableSetOf<String>()
        val result = ArrayList<JsonObject>()
        var next: String? = leaf
        while (next != null && seen.add(next)) {
            val node = byId[next] ?: break
            result += node
            next = node.text("parent_id")
        }
        result.reverse()
        return result
    }

    private fun message(node: JsonObject, fallback: Long): RestoredMessage? {
        val role = when (node.text("role")?.uppercase()) {
            "USER", "HUMAN" -> MessageRole.USER
            "ASSISTANT", "AI", "MODEL" -> MessageRole.ASSISTANT
            else -> return null
        }
        val fragments = (node["fragments"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val parts = fragments.mapNotNull { fragment ->
            when (fragment.text("type")?.uppercase()) {
                "REQUEST", "RESPONSE" -> fragment.text("content")?.ifBlank { null }
                "FILE" -> (fragment["files"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonObject)?.text("file_name") }
                    ?.distinct()?.joinToString("\n") { "[Attachment: $it]" }?.ifBlank { null }
                else -> null // Deliberately omit private thinking and search traces.
            }
        }
        if (parts.isEmpty()) return null
        return RestoredMessage(
            id = 0,
            role = role,
            text = parts.joinToString("\n\n"),
            createdAt = millis(node.text("inserted_at")) ?: fallback,
        )
    }

    /** Stable positive 40-bit ID; message IDs are allocated above it in a fixed range. */
    fun stableId(key: String): Long {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 5) value = (value shl 8) or (hash[i].toLong() and 0xff)
        return value or (1L shl 39)
    }

    private fun millis(iso: String?): Long? =
        iso?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

    private fun JsonObject.text(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull
}
