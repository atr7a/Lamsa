package com.lamsa.agent.chat

/**
 * Schema of the chat database as plain SQL, so creation and upgrades are testable without a device.
 * To add a version: bump [VERSION], add its statements to [steps] and, when they also suit a fresh install, to
 * [create] (as v3 does), so a new and an upgraded database end up with the same schema.
 */
object ChatDbSchema {
    const val VERSION = 14

    /** Version 2 as created: conversations and messages, with cards_json. */
    private val v2: List<String> = listOf(
        "CREATE TABLE conversations (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, " +
            "updated_at INTEGER NOT NULL)",
        "CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, conversation_id INTEGER NOT NULL, " +
            "role TEXT NOT NULL, text TEXT NOT NULL, steps_json TEXT NOT NULL, created_at INTEGER NOT NULL, " +
            "cards_json TEXT)",
        "CREATE INDEX idx_messages_conversation ON messages(conversation_id)",
    )

    /**
     * v3: user memories, app tips, and full-text indexes. The FTS4 tables hold only text, keyed by the row id
     * of their source table (docid), and triggers keep them in step. The default tokenizer keeps Hangul inside
     * words, so lookups use prefix terms (see MemoryText.ftsQuery). Existing messages are indexed once here.
     */
    private val v3: List<String> = listOf(
        "CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, kind TEXT NOT NULL, " +
            "confidence TEXT NOT NULL, conversation_id INTEGER, origin TEXT, date TEXT, due TEXT, " +
            "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE INDEX idx_memories_updated ON memories(updated_at)",
        "CREATE VIRTUAL TABLE memories_fts USING fts4(text)",
        "CREATE TRIGGER memories_fts_insert AFTER INSERT ON memories BEGIN " +
            "INSERT INTO memories_fts(docid, text) VALUES (new.id, new.text); END",
        "CREATE TRIGGER memories_fts_update AFTER UPDATE OF text ON memories BEGIN " +
            "UPDATE memories_fts SET text = new.text WHERE docid = old.id; END",
        "CREATE TRIGGER memories_fts_delete AFTER DELETE ON memories BEGIN " +
            "DELETE FROM memories_fts WHERE docid = old.id; END",
        "CREATE VIRTUAL TABLE messages_fts USING fts4(text)",
        "CREATE TRIGGER messages_fts_insert AFTER INSERT ON messages BEGIN " +
            "INSERT INTO messages_fts(docid, text) VALUES (new.id, new.text); END",
        "CREATE TRIGGER messages_fts_update AFTER UPDATE OF text ON messages BEGIN " +
            "UPDATE messages_fts SET text = new.text WHERE docid = old.id; END",
        "CREATE TRIGGER messages_fts_delete AFTER DELETE ON messages BEGIN " +
            "DELETE FROM messages_fts WHERE docid = old.id; END",
        "INSERT INTO messages_fts(docid, text) SELECT id, text FROM messages",
        "CREATE TABLE app_tips (id INTEGER PRIMARY KEY AUTOINCREMENT, package TEXT NOT NULL, task TEXT NOT NULL, " +
            "steps TEXT NOT NULL, created_at INTEGER NOT NULL)",
        "CREATE INDEX idx_app_tips_package ON app_tips(package)",
    )

    /** v4: what the user attached to a message ([AttachmentsColumn]; NULL = none). */
    private val v4: List<String> = listOf("ALTER TABLE messages ADD COLUMN attachments_json TEXT")

    /**
     * v5: the notification history (NotificationStore): only key, app, title, text and time, kept 7 days.
     * The key is the system's notification key, so an updated notification replaces its row.
     */
    private val v5: List<String> = listOf(
        "CREATE TABLE notifications (key TEXT PRIMARY KEY, package TEXT NOT NULL, app_label TEXT NOT NULL, " +
            "title TEXT NOT NULL, text TEXT NOT NULL, posted_at INTEGER NOT NULL, is_group INTEGER NOT NULL DEFAULT 0)",
        "CREATE INDEX idx_notifications_posted ON notifications(posted_at)",
    )

    /**
     * v6: whether a conversation ever read third-party text (ChatRepository.thirdPartySeen), and when a
     */
    private val v6: List<String> = listOf(
        "ALTER TABLE conversations ADD COLUMN third_party_seen INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE notifications ADD COLUMN removed_at INTEGER",
    )

    /**
     * v7: conversations from before the flag existed may carry screen, notification or web text in their
     * history, so every existing one counts as having read third-party text. A fresh install has none.
     */
    private val v7: List<String> = listOf("UPDATE conversations SET third_party_seen = 1")

    /**
     * v8: what the model understood of each notification (NotificationUnderstanding), the payments and parcels those
     * notices add up to, and the daily count of analysis calls. Facts follow their notification's 7 days; money events
     * keep no notification text and last 90 days.
     */
    private val v8: List<String> = listOf(
        "CREATE TABLE notification_facts (key TEXT PRIMARY KEY, posted_at INTEGER NOT NULL, status TEXT NOT NULL, " +
            "ready_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, kind TEXT, amount INTEGER, currency TEXT, " +
            "merchant TEXT, instrument TEXT, sender TEXT, needs_reply INTEGER, summary TEXT, money_event INTEGER, " +
            "parcel_id INTEGER, model TEXT, analyzed_at INTEGER)",
        "CREATE INDEX idx_facts_status ON notification_facts(status, ready_at)",
        "CREATE TABLE money_events (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, amount INTEGER NOT NULL, " +
            "currency TEXT NOT NULL, merchant TEXT, instrument TEXT, first_at INTEGER NOT NULL, last_at INTEGER NOT NULL, " +
            "source_count INTEGER NOT NULL, cancelled_amount INTEGER NOT NULL DEFAULT 0, refund_of INTEGER)",
        "CREATE INDEX idx_money_events_first ON money_events(first_at)",
        "CREATE TABLE parcels (id INTEGER PRIMARY KEY AUTOINCREMENT, carrier TEXT, tracking TEXT, item_hint TEXT, " +
            "stage TEXT NOT NULL, first_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, delivered_at INTEGER)",
        "CREATE TABLE understand_calls (day TEXT PRIMARY KEY, n INTEGER NOT NULL, last_at INTEGER NOT NULL)",
    )

    /** On upgrade only: notifications from the last 48 hours wait for analysis, older ones are skipped. */
    private val v8Seed: List<String> = listOf(
        "INSERT INTO notification_facts (key, posted_at, status, ready_at) SELECT key, posted_at, " +
            "CASE WHEN posted_at >= CAST(strftime('%s','now') AS INTEGER) * 1000 - 172800000 THEN 'pending' ELSE 'skipped' END, 0 " +
            "FROM notifications",
    )

    /**
     * v9: where an interrupted long task left off (SqliteTaskLedgerStore): one row per goal, holding the
     * serialized TaskLedger checkpoint (subtasks, steps, numeric facts) so a task resumes from its last
     * completed step instead of starting over.
     */
    private val v9: List<String> = listOf(
        "CREATE TABLE task_ledger_checkpoints (goal TEXT PRIMARY KEY, state_json TEXT NOT NULL, " +
            "updated_at INTEGER NOT NULL)",
    )

    /**
     * v10: project workspaces (stage 5). A memory may belong to a project workspace: NULL is a global user
     * memory, a workspace id is a project memory that only that workspace's context ever retrieves.
     */
    private val v10: List<String> = listOf(
        "ALTER TABLE memories ADD COLUMN workspace_id INTEGER",
        "CREATE INDEX idx_memories_workspace ON memories(workspace_id)",
    )

    /**
     * v11: optional provider/model selection per conversation. NULL means inherit the user's current default,
     * preserving the historical behavior for every existing chat and old backup.
     */
    private val v11: List<String> = listOf(
        "ALTER TABLE conversations ADD COLUMN provider_mode TEXT",
        "ALTER TABLE conversations ADD COLUMN model_id TEXT",
    )

    /**
     * v12: pinned chats, per-chat custom colors (card & badge), and explicit sidebar project membership.
     */
    private val v12: List<String> = listOf(
        "ALTER TABLE conversations ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE conversations ADD COLUMN card_color INTEGER",
        "ALTER TABLE conversations ADD COLUMN badge_color INTEGER",
        "ALTER TABLE conversations ADD COLUMN project_id TEXT",
    )

    /**
     * v13 (T6): additive FTS5 library and memory indexing plus hybrid memory review columns.
     * Existing v12 tables and FTS4 indexes remain untouched for compatibility.
     */
    private val v13: List<String> = listOf(
        "ALTER TABLE memories ADD COLUMN auto_saved INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE memories ADD COLUMN review_status TEXT NOT NULL DEFAULT 'confirmed'",
        "CREATE TABLE IF NOT EXISTS library_files (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "scope TEXT NOT NULL DEFAULT 'global', " +
            "project_id TEXT, " +
            "name TEXT NOT NULL, " +
            "path TEXT NOT NULL, " +
            "mime_type TEXT NOT NULL DEFAULT 'application/octet-stream', " +
            "summary TEXT NOT NULL DEFAULT '', " +
            "size_bytes INTEGER NOT NULL DEFAULT 0, " +
            "updated_at INTEGER NOT NULL, " +
            "synced_at INTEGER)",
        "CREATE INDEX IF NOT EXISTS idx_library_files_scope ON library_files(scope, project_id)",
        "CREATE INDEX IF NOT EXISTS idx_library_files_updated ON library_files(updated_at)",
        "CREATE VIRTUAL TABLE IF NOT EXISTS library_files_fts USING fts5(name, summary, path, content='library_files', content_rowid='id')",
        "CREATE TRIGGER IF NOT EXISTS library_files_fts_ai AFTER INSERT ON library_files BEGIN " +
            "INSERT INTO library_files_fts(rowid, name, summary, path) VALUES (new.id, new.name, new.summary, new.path); END",
        "CREATE TRIGGER IF NOT EXISTS library_files_fts_ad AFTER DELETE ON library_files BEGIN " +
            "INSERT INTO library_files_fts(library_files_fts, rowid, name, summary, path) VALUES ('delete', old.id, old.name, old.summary, old.path); END",
        "CREATE TRIGGER IF NOT EXISTS library_files_fts_au AFTER UPDATE OF name, summary, path ON library_files BEGIN " +
            "INSERT INTO library_files_fts(library_files_fts, rowid, name, summary, path) VALUES ('delete', old.id, old.name, old.summary, old.path); " +
            "INSERT INTO library_files_fts(rowid, name, summary, path) VALUES (new.id, new.name, new.summary, new.path); END",
        "CREATE VIRTUAL TABLE IF NOT EXISTS memories_fts5 USING fts5(text, kind, content='memories', content_rowid='id')",
        "CREATE TRIGGER IF NOT EXISTS memories_fts5_ai AFTER INSERT ON memories BEGIN " +
            "INSERT INTO memories_fts5(rowid, text, kind) VALUES (new.id, new.text, new.kind); END",
        "CREATE TRIGGER IF NOT EXISTS memories_fts5_ad AFTER DELETE ON memories BEGIN " +
            "INSERT INTO memories_fts5(memories_fts5, rowid, text, kind) VALUES ('delete', old.id, old.text, old.kind); END",
        "CREATE TRIGGER IF NOT EXISTS memories_fts5_au AFTER UPDATE OF text, kind ON memories BEGIN " +
            "INSERT INTO memories_fts5(memories_fts5, rowid, text, kind) VALUES ('delete', old.id, old.text, old.kind); " +
            "INSERT INTO memories_fts5(rowid, text, kind) VALUES (new.id, new.text, new.kind); END",
        "INSERT INTO memories_fts5(rowid, text, kind) SELECT id, text, kind FROM memories",
    )

    private val v14: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS observations (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, project TEXT NOT NULL, " +
            "type TEXT NOT NULL, title TEXT NOT NULL, facts TEXT NOT NULL, files TEXT NOT NULL, created_at INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS idx_observations_project ON observations(project, created_at)",
        "CREATE INDEX IF NOT EXISTS idx_observations_session ON observations(session_id, created_at)",
        "CREATE VIRTUAL TABLE IF NOT EXISTS observations_fts USING fts5(title, facts, files, content='observations', content_rowid='id')",
        "CREATE TRIGGER IF NOT EXISTS observations_fts_ai AFTER INSERT ON observations BEGIN " +
            "INSERT INTO observations_fts(rowid, title, facts, files) VALUES (new.id, new.title, new.facts, new.files); END",
        "CREATE TRIGGER IF NOT EXISTS observations_fts_ad AFTER DELETE ON observations BEGIN " +
            "INSERT INTO observations_fts(observations_fts, rowid, title, facts, files) VALUES ('delete', old.id, old.title, old.facts, old.files); END",
        "CREATE TRIGGER IF NOT EXISTS observations_fts_au AFTER UPDATE OF title, facts, files ON observations BEGIN " +
            "INSERT INTO observations_fts(observations_fts, rowid, title, facts, files) VALUES ('delete', old.id, old.title, old.facts, old.files); " +
            "INSERT INTO observations_fts(rowid, title, facts, files) VALUES (new.id, new.title, new.facts, new.files); END",
    )

    /** The current schema, for a fresh install: the same statements an upgrade runs, so both end up equal. */
    val create: List<String> = v2 + v3 + v4 + v5 + v6 + v7 + v8 + v9 + v10 + v11 + v12 + v13 + v14

    /**
     * leaves them, then rebuilds the file so freed pages holding old text are gone. Run outside a transaction.
     */
    val compact: List<String> = listOf(
        "INSERT INTO messages_fts(messages_fts) VALUES('optimize')",
        "INSERT INTO memories_fts(memories_fts) VALUES('optimize')",
        "INSERT INTO memories_fts5(memories_fts5) VALUES('optimize')",
        "INSERT INTO library_files_fts(library_files_fts) VALUES('optimize')",
        "INSERT INTO observations_fts(observations_fts) VALUES('optimize')",
        "VACUUM",
    )

    /** Statements that upgrade version N-1 to N, keyed by N. */
    private val steps: Map<Int, List<String>> = mapOf(
        // v2: result cards stored with the assistant message (NULL = none).
        2 to listOf("ALTER TABLE messages ADD COLUMN cards_json TEXT"),
        3 to v3,
        4 to v4,
        5 to v5,
        6 to v6,
        7 to v7,
        8 to v8 + v8Seed,
        9 to v9,
        10 to v10,
        11 to v11,
        12 to v12,
        13 to v13,
        14 to v14,
    )

    /** True when [sql] requires the optional SQLite FTS5 module or references FTS5 virtual tables. */
    fun isFts5Statement(sql: String): Boolean {
        val lower = sql.lowercase()
        return lower.contains("fts5") || lower.contains("library_files_fts") || lower.contains("observations_fts")
    }

    /** Compact statements filtered safely when the device SQLite build lacks FTS5. */
    fun compactStatements(hasFts5: Boolean): List<String> =
        if (hasFts5) compact else compact.filterNot(::isFts5Statement)

    /** The statements that take a database from [from] to [to], in order. */
    fun migrations(from: Int, to: Int): List<String> {
        require(from in 1..to && to <= VERSION) { "no migration from $from to $to" }
        return (from + 1..to).flatMap { steps[it] ?: error("missing migration to $it") }
    }
}
