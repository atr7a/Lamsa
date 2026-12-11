package com.lamsa.agent.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import com.lamsa.agent.chat.ImportReport
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.chat.StepLog as StepsLog
import com.lamsa.agent.chat.RestoredConversation
import com.lamsa.agent.chat.RestoredMessage

/**
 * The conversations part of the encrypted backup, with its own small schema version inside the unchanged
 * `formatVersion = 1` bundle (the envelope and crypto never changed, so old backups stay readable):
 *
 * - Schema 2 (current): `{"schema":2,"conversations":[...]}` with every message (id, role, text, steps,
 *   created_at, attachments), so a restore puts the real chats back, not just their titles.
 * - Schema 1 (older backups): a bare JSON array of `{id,title,updatedAt}` — an index only. Old backups
 *   still restore as empty titled conversations; their message bodies were never in the file.
 *
 * Anything else decodes as [ConversationBackupResult.unsupported] and is reported honestly instead of
 * silently ignored.
 */
object ConversationBackup {
    const val SCHEMA = 2

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class BackupMessage(
        val id: Long,
        val role: String,
        val text: String,
        val steps: List<String> = emptyList(),
        val createdAt: Long,
        val attachmentsJson: String? = null,
    )

    @Serializable
    data class BackupConversation(
        val id: Long,
        val title: String,
        val updatedAt: Long,
        val thirdPartySeen: Boolean = false,
        val messages: List<BackupMessage> = emptyList(),
        val providerMode: String? = null,
        val modelId: String? = null,
    )

    @Serializable
    private data class LegacyConversation(val id: Long, val title: String, val updatedAt: Long)

    /** What decoding a backup's conversations payload produced; [conversations] is null unless it parsed. */
    data class ConversationBackupResult(
        val conversations: List<BackupConversation>?,
        val legacy: Boolean = false,
        val unsupportedReason: String? = null,
    ) {
        val ok: Boolean get() = conversations != null
    }

    fun encode(conversations: List<BackupConversation>): String {
        val payload = JsonObject(
            mapOf(
                "schema" to kotlinx.serialization.json.JsonPrimitive(SCHEMA),
                "conversations" to json.encodeToJsonElement(ListSerializer(BackupConversation.serializer()), conversations),
            ),
        )
        return json.encodeToString(JsonObject.serializer(), payload)
    }

    fun decode(raw: String): ConversationBackupResult {
        if (raw.isBlank()) return ConversationBackupResult(emptyList())
        val element = try {
            json.parseToJsonElement(raw)
        } catch (e: SerializationException) {
            return ConversationBackupResult(null, unsupportedReason = "unreadable conversations payload")
        } catch (e: IllegalArgumentException) {
            return ConversationBackupResult(null, unsupportedReason = "unreadable conversations payload")
        }
        return when (element) {
            is JsonArray ->
                // Schema 1: the conversation index only.
                try {
                    ConversationBackupResult(
                        json.decodeFromString(ListSerializer(LegacyConversation.serializer()), raw)
                            .map { BackupConversation(it.id, it.title, it.updatedAt) },
                        legacy = true,
                    )
                } catch (e: Exception) {
                    ConversationBackupResult(null, unsupportedReason = "unreadable conversations payload")
                }
            is JsonObject -> {
                val schema = element["schema"]?.jsonPrimitive?.longOrNull
                if (schema == null) {
                    ConversationBackupResult(null, unsupportedReason = "conversations payload has no schema version")
                } else if (schema > SCHEMA) {
                    ConversationBackupResult(
                        null,
                        unsupportedReason = "backup was written by a newer Lamsa (schema $schema > $SCHEMA)",
                    )
                } else {
                    val array = element["conversations"] as? JsonArray
                        ?: return ConversationBackupResult(null, unsupportedReason = "conversations payload has no conversation list")
                    try {
                        ConversationBackupResult(
                            json.decodeFromString(ListSerializer(BackupConversation.serializer()), array.toString()),
                        )
                    } catch (e: Exception) {
                        ConversationBackupResult(null, unsupportedReason = "unreadable conversations payload")
                    }
                }
            }
            else -> ConversationBackupResult(null, unsupportedReason = "unreadable conversations payload")
        }
    }

    /** Backup rows to the repository's restore format, attachments re-parsed from their stored JSON. */
    fun toRestored(conversations: List<BackupConversation>): List<RestoredConversation> =
        conversations.map { conversation ->
            RestoredConversation(
                id = conversation.id,
                title = conversation.title,
                updatedAt = conversation.updatedAt,
                thirdPartySeen = conversation.thirdPartySeen,
                providerMode = conversation.providerMode,
                modelId = conversation.modelId,
                messages = conversation.messages.map { message ->
                    RestoredMessage(
                        id = message.id,
                        role = runCatching { MessageRole.valueOf(message.role) }.getOrDefault(MessageRole.USER),
                        text = message.text,
                        steps = message.steps.map { StepsLog(it) },
                        createdAt = message.createdAt,
                        attachments = message.attachmentsJson?.let { raw ->
                            runCatching { com.lamsa.agent.chat.AttachmentsColumn.decode(raw) }.getOrDefault(emptyList())
                        }.orEmpty(),
                    )
                },
                providerMode = conversation.providerMode,
                modelId = conversation.modelId,
            )
        }

    /** One-line summary of a restore result, exactly what happened — used verbatim in the UI message. */
    fun importSummary(report: ImportReport, legacy: Boolean): String {
        if (report.failed) return "conversations import failed and was rolled back (${report.reason})"
        val base = "${report.conversations} conversation(s) with ${report.messages} message(s) imported" +
            if (report.skippedConversations > 0) ", ${report.skippedConversations} already on this phone and left untouched" else ""
        val dropped = if (report.droppedAttachments > 0) ", ${report.droppedAttachments} attachment file(s) not in the backup" else ""
        val note = if (legacy) " (older backup format: titles only, message bodies were never stored)" else ""
        return base + dropped + note
    }
}
