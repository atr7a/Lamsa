package com.lamsa.agent.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.lamsa.agent.cards.CardSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * [ChatRepository] on SQLite (`chat.db`). Each write bumps [version], which makes every open flow re-query.
 * Deleting a conversation also deletes its attachment images from [attachmentsDir].
 */
class SqliteChatRepository(private val helper: ChatDb, private val attachmentsDir: File? = null) : ChatRepository {
    constructor(context: Context) : this(ChatDb.get(context), File(context.filesDir, AttachmentFiles.DIR))

    private val version = MutableStateFlow(0L)

    override fun conversations(): Flow<List<Conversation>> = version.map {
        helper.readableDatabase.query(
            "conversations",
            arrayOf("id", "title", "updated_at", "provider_mode", "model_id", "is_pinned", "card_color", "badge_color", "project_id"),
            null, null, null, null,
            "is_pinned DESC, updated_at DESC, id DESC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Conversation(
                            id = c.getLong(0),
                            title = c.getString(1),
                            updatedAt = c.getLong(2),
                            providerMode = c.getString(3),
                            modelId = c.getString(4),
                            isPinned = c.getInt(5) != 0,
                            cardColorHex = if (c.isNull(6)) null else c.getLong(6),
                            badgeColorHex = if (c.isNull(7)) null else c.getLong(7),
                            projectId = c.getString(8),
                        ),
                    )
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    override fun messages(conversationId: Long): Flow<List<ChatMessage>> = version.map {
        helper.readableDatabase.query(
            "messages",
            arrayOf("id", "conversation_id", "role", "text", "steps_json", "created_at", "cards_json", "attachments_json"),
            "conversation_id = ?", arrayOf(conversationId.toString()), null, null, "id ASC",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val (cards, extras) = CardsColumn.decode(c.getString(6))
                    add(
                        ChatMessage(
                            id = c.getLong(0),
                            conversationId = c.getLong(1),
                            role = MessageRole.valueOf(c.getString(2)),
                            text = c.getString(3),
                            steps = StepsCodec.decode(c.getString(4)),
                            createdAt = c.getLong(5),
                            cards = cards,
                            extras = extras,
                            attachments = AttachmentsColumn.decode(c.getString(7)),
                        ),
                    )
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun createConversation(title: String, providerMode: String?, modelId: String?): Long = write { db ->
        db.insertOrThrow("conversations", null, ContentValues().apply {
            put("title", title)
            put("updated_at", System.currentTimeMillis())
            providerMode?.let { put("provider_mode", it) }
            modelId?.let { put("model_id", it) }
        })
    }

    override suspend fun setModelSelection(conversationId: Long, providerMode: String?, modelId: String?) {
        write { db ->
            db.update(
                "conversations",
                ContentValues().apply {
                    if (providerMode == null) putNull("provider_mode") else put("provider_mode", providerMode)
                    if (modelId == null) putNull("model_id") else put("model_id", modelId)
                },
                "id = ?",
                arrayOf(conversationId.toString()),
            )
        }
    }

    override suspend fun addMessage(
        conversationId: Long,
        role: MessageRole,
        text: String,
        steps: List<StepLog>,
        cards: List<CardSpec>,
        extras: ReplyExtras,
        attachments: List<Attachment>,
        thirdParty: Boolean,
    ): Long =
        write { db ->
            // A message for a deleted (or unknown) conversation is dropped rather than left orphaned.
            val exists = db.rawQuery("SELECT 1 FROM conversations WHERE id = ?", arrayOf(conversationId.toString()))
                .use { it.moveToFirst() }
            if (!exists) return@write ChatRepository.NO_MESSAGE
            // The flag first, in the same transaction: third-party text is never stored in a clean conversation.
            if (thirdParty) {
                db.update("conversations", ContentValues().apply { put("third_party_seen", 1) }, "id = ?", arrayOf(conversationId.toString()))
            }
            val now = System.currentTimeMillis()
            val id = db.insertOrThrow("messages", null, ContentValues().apply {
                put("conversation_id", conversationId)
                put("role", role.name)
                put("text", text)
                put("steps_json", StepsCodec.encode(steps))
                put("created_at", now)
                CardsColumn.encode(cards, extras)?.let { put("cards_json", it) }
                AttachmentsColumn.encode(attachments)?.let { put("attachments_json", it) }
            })
            touch(db, conversationId, now)
            id
        }

    /** File names of every stored attachment image, for the startup sweep of unreferenced files. */
    suspend fun attachmentFiles(): Set<String> = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery("SELECT attachments_json FROM messages WHERE attachments_json IS NOT NULL", null).use { c ->
            buildSet {
                while (c.moveToNext()) {
                    for (a in AttachmentsColumn.decode(c.getString(0))) a.file?.let { add(File(it).name) }
                }
            }
        }
    }

    override suspend fun rename(conversationId: Long, title: String) {
        write { db ->
            db.update("conversations", ContentValues().apply { put("title", title) }, "id = ?", arrayOf(conversationId.toString()))
        }
    }

    override suspend fun setPinned(conversationId: Long, pinned: Boolean) {
        write { db ->
            db.update("conversations", ContentValues().apply { put("is_pinned", if (pinned) 1 else 0) }, "id = ?", arrayOf(conversationId.toString()))
        }
    }

    override suspend fun setCustomization(conversationId: Long, cardColorHex: Long?, badgeColorHex: Long?) {
        write { db ->
            db.update(
                "conversations",
                ContentValues().apply {
                    if (cardColorHex == null) putNull("card_color") else put("card_color", cardColorHex)
                    if (badgeColorHex == null) putNull("badge_color") else put("badge_color", badgeColorHex)
                },
                "id = ?",
                arrayOf(conversationId.toString()),
            )
        }
    }

    override suspend fun setProject(conversationId: Long, projectId: String?) {
        write { db ->
            db.update(
                "conversations",
                ContentValues().apply {
                    if (projectId.isNullOrBlank()) putNull("project_id") else put("project_id", projectId)
                },
                "id = ?",
                arrayOf(conversationId.toString()),
            )
        }
    }

    override suspend fun delete(conversationId: Long) {
        // One transaction: the conversation and its messages go together; their files go once the rows are gone.
        val files = write { db ->
            val attached = db.rawQuery(
                "SELECT attachments_json FROM messages WHERE conversation_id = ? AND attachments_json IS NOT NULL",
                arrayOf(conversationId.toString()),
            ).use { c -> buildList { while (c.moveToNext()) addAll(AttachmentsColumn.decode(c.getString(0))) } }
            db.delete("messages", "conversation_id = ?", arrayOf(conversationId.toString()))
            db.delete("conversations", "id = ?", arrayOf(conversationId.toString()))
            attached
        }
        attachmentsDir?.let { dir -> withContext(Dispatchers.IO) { AttachmentFiles.delete(files, dir) } }
    }

    /**
     * One atomic transaction: every conversation and message from the backup is inserted with its own id,
     * ordering and timestamps, or — if anything fails — the transaction rolls back and the database is left
     * exactly as it was. An id already on the phone is skipped untouched, so a restore never deletes or
     * overwrites current chats. Media attachment files are not in the backup; pointers whose file is gone
     * are dropped (and counted) rather than stored dead, text attachments survive in full.
     */
    override suspend fun importRestored(conversations: List<RestoredConversation>): ImportReport =
        withContext(Dispatchers.IO) {
            val db = helper.writableDatabase
            db.beginTransaction()
            val report = try {
                var imported = 0
                var messages = 0
                var skipped = 0
                var dropped = 0
                for (conversation in conversations) {
                    val exists = db.rawQuery(
                        "SELECT 1 FROM conversations WHERE id = ?", arrayOf(conversation.id.toString()),
                    ).use { it.moveToFirst() }
                    if (exists) {
                        skipped++
                        continue
                    }
                    db.insertOrThrow("conversations", null, ContentValues().apply {
                        put("id", conversation.id)
                        put("title", conversation.title)
                        put("updated_at", conversation.updatedAt)
                        put("third_party_seen", if (conversation.thirdPartySeen) 1 else 0)
                        conversation.providerMode?.let { put("provider_mode", it) }
                        conversation.modelId?.let { put("model_id", it) }
                    })
                    imported++
                    for (message in conversation.messages) {
                        val messageExists = db.rawQuery(
                            "SELECT 1 FROM messages WHERE id = ?", arrayOf(message.id.toString()),
                        ).use { it.moveToFirst() }
                        if (messageExists) continue
                        val kept = message.attachments.filter { a ->
                            if (a.file == null) true
                            else attachmentsDir != null && AttachmentFiles.resolve(a, attachmentsDir)?.isFile == true
                        }
                        dropped += message.attachments.size - kept.size
                        db.insertOrThrow("messages", null, ContentValues().apply {
                            put("id", message.id)
                            put("conversation_id", conversation.id)
                            put("role", message.role.name)
                            put("text", message.text)
                            put("steps_json", StepsCodec.encode(message.steps))
                            put("created_at", message.createdAt)
                            // Result cards and reply extras are UI run artifacts, not backup data: a restored
                            // message carries its text, steps and attachments only.
                            AttachmentsColumn.encode(kept)?.let { put("attachments_json", it) }
                        })
                        messages++
                    }
                }
                ImportReport(imported, messages, skipped, dropped)
            } catch (e: Exception) {
                // The transaction is not marked successful: everything above rolls back, nothing partial stays.
                ImportReport(0, 0, 0, 0, failed = true, reason = e.message ?: e.javaClass.simpleName)
            } finally {
                db.endTransaction()
            }
            if (!report.failed && (report.conversations > 0 || report.messages > 0)) version.update { it + 1 }
            report
        }

    override suspend fun thirdPartySeen(conversationId: Long): Boolean = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery(
            "SELECT third_party_seen FROM conversations WHERE id = ?",
            arrayOf(conversationId.toString()),
        ).use { c -> c.moveToFirst() && c.getInt(0) != 0 }
    }

    override suspend fun markThirdPartySeen(conversationId: Long) {
        write { db ->
            db.update("conversations", ContentValues().apply { put("third_party_seen", 1) }, "id = ?", arrayOf(conversationId.toString()))
        }
    }

    private suspend fun <T> write(block: (SQLiteDatabase) -> T): T = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        db.beginTransaction()
        val result = try {
            block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
        version.update { it + 1 }
        result
    }

    private fun touch(db: SQLiteDatabase, conversationId: Long, at: Long) {
        db.update("conversations", ContentValues().apply { put("updated_at", at) }, "id = ?", arrayOf(conversationId.toString()))
    }
}
