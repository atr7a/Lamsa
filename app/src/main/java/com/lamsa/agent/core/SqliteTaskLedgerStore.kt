package com.lamsa.agent.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.lamsa.agent.chat.ChatDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** The SQL of [SqliteTaskLedgerStore]; exercised on plain SQLite in the checkpoint tests. */
object TaskLedgerSql {
    const val UPSERT =
        "INSERT INTO task_ledger_checkpoints (goal, state_json, updated_at) VALUES (?, ?, ?) " +
            "ON CONFLICT(goal) DO UPDATE SET state_json = excluded.state_json, updated_at = excluded.updated_at"

    const val LOAD = "SELECT state_json FROM task_ledger_checkpoints WHERE goal = ?"

    const val CLEAR = "DELETE FROM task_ledger_checkpoints WHERE goal = ?"
}

/** The JSON codec of [TaskLedgerCheckpoint], shared by the store and the schema tests. */
object TaskLedgerCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(checkpoint: TaskLedgerCheckpoint): String =
        json.encodeToString(TaskLedgerCheckpoint.serializer(), checkpoint)

    fun decode(state: String): TaskLedgerCheckpoint =
        json.decodeFromString(TaskLedgerCheckpoint.serializer(), state)
}

/** Persists one [TaskLedger] per goal, so an interrupted long task resumes from its last completed step. */
interface TaskLedgerStore {
    suspend fun save(ledger: TaskLedger)

    /** The saved ledger for [goal], or null when none was saved (or it could not be read). */
    suspend fun load(goal: String): TaskLedger?

    suspend fun clear(goal: String)
}

class SqliteTaskLedgerStore(private val db: ChatDb) : TaskLedgerStore {

    constructor(context: Context) : this(ChatDb.get(context))

    override suspend fun save(ledger: TaskLedger) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("goal", ledger.goal)
            put("state_json", TaskLedgerCodec.encode(ledger.checkpoint()))
            put("updated_at", System.currentTimeMillis())
        }
        db.writable.insertWithOnConflict(
            "task_ledger_checkpoints", null, values, SQLiteDatabase.CONFLICT_REPLACE,
        )
        Unit
    }

    override suspend fun load(goal: String): TaskLedger? = withContext(Dispatchers.IO) {
        try {
            db.readable.rawQuery(TaskLedgerSql.LOAD, arrayOf(goal)).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val state = cursor.getString(0) ?: return@use null
                TaskLedger.fromCheckpoint(TaskLedgerCodec.decode(state))
            }
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun clear(goal: String) = withContext(Dispatchers.IO) {
        db.writable.execSQL(TaskLedgerSql.CLEAR, arrayOf(goal))
        Unit
    }
}
