package com.lamsa.agent.chat

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper

/**
 * The one open helper for `chat.db`, shared by conversations, memories, app tips and search, so a single
 * connection pool serves the file and every table upgrades together ([ChatDbSchema]).
 */
class ChatDb private constructor(context: Context) : SQLiteOpenHelper(context, NAME, null, ChatDbSchema.VERSION) {
    val readable: SQLiteDatabase get() = readableDatabase
    val writable: SQLiteDatabase get() = writableDatabase

    override fun onCreate(db: SQLiteDatabase) {
        execSchemaStatements(db, ChatDbSchema.create)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        execSchemaStatements(db, ChatDbSchema.migrations(oldVersion, newVersion))
    }

    private fun execSchemaStatements(db: SQLiteDatabase, statements: List<String>) {
        val fts5Available = hasFts5(db)
        for (sql in statements) {
            if (!fts5Available && ChatDbSchema.isFts5Statement(sql)) continue
            try {
                db.execSQL(sql)
            } catch (e: SQLiteException) {
                val msg = e.message.orEmpty().lowercase()
                val optionalFts5Failure = ChatDbSchema.isFts5Statement(sql) &&
                    (msg.contains("no such module: fts5") || msg.contains("no such table"))
                if (!optionalFts5Failure) throw e
            }
        }
    }

    companion object {
        const val NAME = "chat.db"

        @Volatile private var instance: ChatDb? = null

        fun get(context: Context): ChatDb =
            instance ?: synchronized(this) { instance ?: ChatDb(context.applicationContext).also { instance = it } }

        /** Safely probes whether the device's SQLite build includes the optional FTS5 module. */
        fun hasFts5(db: SQLiteDatabase): Boolean = try {
            db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS _lamsa_fts5_probe USING fts5(x)")
            db.execSQL("DROP TABLE IF EXISTS _lamsa_fts5_probe")
            true
        } catch (_: SQLiteException) {
            false
        }
    }
}
