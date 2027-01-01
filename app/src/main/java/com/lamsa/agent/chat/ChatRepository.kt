package com.lamsa.agent.chat

import com.lamsa.agent.cards.CardSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicLong

/** Stored conversations. Flows re-emit after every write; [conversations] is newest-updated first. */
interface ChatRepository {
    fun conversations(): Flow<List<Conversation>>
    fun messages(conversationId: Long): Flow<List<ChatMessage>>
    suspend fun createConversation(title: String, providerMode: String? = null, modelId: String? = null): Long
    /** Save an explicit provider/model for this conversation; null clears it to inherit global defaults. */
    suspend fun setModelSelection(conversationId: Long, providerMode: String?, modelId: String?)
    /**
     * Returns the new message id, or [NO_MESSAGE] (nothing stored) when the conversation does not exist (e.g.
     * deleted). [thirdParty]: the message carries (or came from a run that read) text the user did not write; the
     * conversation's [thirdPartySeen] flag is then written in the same write, before the message.
     */
    suspend fun addMessage(
        conversationId: Long,
        role: MessageRole,
        text: String,
        steps: List<StepLog> = emptyList(),
        cards: List<CardSpec> = emptyList(),
        extras: ReplyExtras = ReplyExtras.NONE,
        attachments: List<Attachment> = emptyList(),
        thirdParty: Boolean = false,
    ): Long

    suspend fun rename(conversationId: Long, title: String)
    suspend fun setPinned(conversationId: Long, pinned: Boolean) {}
    suspend fun setCustomization(conversationId: Long, cardColorHex: Long?, badgeColorHex: Long?) {}
    suspend fun setProject(conversationId: Long, projectId: String?) {}
    /** Removes the conversation together with all of its messages and their attachment files. */
    suspend fun delete(conversationId: Long)

    /**
     * Whether a run of this conversation ever read text the user did not write: its history may carry
     * that text, so later runs start history-tainted. False for an unknown conversation.
     */
    suspend fun thirdPartySeen(conversationId: Long): Boolean

    /** Records [thirdPartySeen] for the conversation; it is never cleared. */
    suspend fun markThirdPartySeen(conversationId: Long)

    /**
     * Imports conversations from a backup, merging into what is already on the phone: an id that exists
     * locally is skipped untouched, so a restore can never delete or overwrite current chats. The default
     * goes through the regular write path (new ids are assigned); the SQLite implementation overrides it
     * with one atomic transaction that preserves the backup's conversation and message ids, ordering and
     * timestamps, so an interrupted import leaves the database exactly as it was.
     */
    suspend fun importRestored(conversations: List<RestoredConversation>): ImportReport {
        val existing = conversations().first().map { it.id }.toSet()
        var imported = 0
        var messages = 0
        var skipped = 0
        for (conversation in conversations) {
            if (conversation.id in existing) {
                skipped++
                continue
            }
            // The default path cannot choose the row id; only the SQLite implementation restores the
            // backup's ids, so this best-effort path appends the messages to the new conversation in order.
            val newId = createConversation(conversation.title, conversation.providerMode, conversation.modelId)
            if (newId == NO_MESSAGE) {
                skipped++
                continue
            }
            imported++
            for (message in conversation.messages) {
                val stored = addMessage(newId, message.role, message.text, message.steps, attachments = message.attachments)
                if (stored != NO_MESSAGE) messages++
            }
            if (conversation.thirdPartySeen) markThirdPartySeen(newId)
        }
        return ImportReport(conversations = imported, messages = messages, skippedConversations = skipped)
    }

    companion object {
        const val NO_MESSAGE = -1L
    }
}

/** One message to import back from a backup, exactly as it was stored. */
data class RestoredMessage(
    val id: Long,
    val role: MessageRole,
    val text: String,
    val steps: List<StepLog> = emptyList(),
    val createdAt: Long,
    val attachments: List<Attachment> = emptyList(),
)

/** One conversation to import back from a backup, with its own id, ordering and timestamps. */
data class RestoredConversation(
    val id: Long,
    val title: String,
    val updatedAt: Long,
    val thirdPartySeen: Boolean = false,
    val messages: List<RestoredMessage> = emptyList(),
    val providerMode: String? = null,
    val modelId: String? = null,
)

/** What a restore actually wrote, read back from the real writes — never an estimate. */
data class ImportReport(
    val conversations: Int,
    val messages: Int,
    val skippedConversations: Int,
    /** Attachments whose image/media file no longer exists on this phone (the files are not in the backup). */
    val droppedAttachments: Int = 0,
    val failed: Boolean = false,
    val reason: String? = null,
)

/** steps_json: a JSON array of step texts. A value that does not parse reads as no steps. */
object StepsCodec {
    private val serializer = ListSerializer(String.serializer())

    fun encode(steps: List<StepLog>): String {
        val array = org.json.JSONArray()
        for (step in steps) {
            array.put(
                org.json.JSONObject()
                    .put("text", step.text)
                    .put("state", step.state.name)
                    .put("startedAtMs", step.startedAtMs ?: org.json.JSONObject.NULL)
                    .put("endedAtMs", step.endedAtMs ?: org.json.JSONObject.NULL)
                    .put("output", step.output ?: org.json.JSONObject.NULL)
                    .put("source", step.source ?: org.json.JSONObject.NULL)
                    .put("toolName", step.toolName)
                    .put("id", step.id)
                    .put("domains", org.json.JSONArray(step.domains))
                    .put("links", org.json.JSONArray(step.links)),
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<StepLog> {
        if (raw.isNullOrEmpty()) return emptyList()
        return try {
            val array = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.opt(i)
                    if (item is String) add(StepLog(item))
                    else if (item is org.json.JSONObject) {
                        val state = runCatching { StepState.valueOf(item.optString("state", "PENDING")) }
                            .getOrDefault(StepState.PENDING)
                        add(
                            StepLog(
                                text = item.optString("text", ""),
                                state = state,
                                startedAtMs = item.optLong("startedAtMs").takeIf { item.has("startedAtMs") && !item.isNull("startedAtMs") },
                                endedAtMs = item.optLong("endedAtMs").takeIf { item.has("endedAtMs") && !item.isNull("endedAtMs") },
                                output = item.optString("output").takeIf { item.has("output") && !item.isNull("output") },
                                source = item.optString("source").takeIf { item.has("source") && !item.isNull("source") },
                                toolName = item.optString("toolName", ""),
                                id = item.optString("id", ""),
                                domains = jsonStringList(item.optJSONArray("domains")),
                                links = jsonStringList(item.optJSONArray("links")),
                            ),
                        )
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { Json.decodeFromString(serializer, raw).map { StepLog(it) } }.getOrDefault(emptyList())
        }
    }

    private fun jsonStringList(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).takeIf { it.isNotBlank() }
                if (value != null) add(value)
            }
        }
    }
}
