package com.lamsa.agent.memory

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidObservationRepository(private val db: SQLiteDatabase) : ObservationRepository {
    override suspend fun add(input: ObservationInput): Long = withContext(Dispatchers.IO) {
        insert(input)
    }

    override suspend fun addAll(inputs: List<ObservationInput>) = withContext(Dispatchers.IO) {
        if (inputs.isEmpty()) return@withContext
        db.beginTransaction()
        try {
            inputs.forEach { insert(it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun search(
        query: String,
        project: String?,
        type: ObservationType?,
        limit: Int,
    ): List<ObservationSummary> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext recent(project, limit)
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!project.isNullOrBlank()) {
            where += "project = ?"
            args += project
        }
        if (type != null) {
            where += "type = ?"
            args += type.wire
        }
        val suffix = where.joinToString(" AND ") { "o.$it" }.let { if (it.isBlank()) "" else " AND $it" }
        val sql = "SELECT $SUMMARY_COLUMNS FROM observations o WHERE o.id IN " +
            "(SELECT rowid FROM observations_fts WHERE observations_fts MATCH ?) $suffix " +
            "ORDER BY o.created_at DESC, o.id DESC LIMIT ?"
        try {
            readSummaries(sql, arrayOf(ftsQuery(cleanQuery), *args.toTypedArray(), limit.toString()))
        } catch (_: SQLiteException) {
            readSummaries(
                "SELECT $SUMMARY_COLUMNS FROM observations o WHERE (o.title LIKE ? OR o.facts LIKE ? OR o.files LIKE ?)$suffix " +
                    "ORDER BY o.created_at DESC, o.id DESC LIMIT ?",
                arrayOf("%$cleanQuery%", "%$cleanQuery%", "%$cleanQuery%", *args.toTypedArray(), limit.toString()),
            )
        }
    }

    override suspend fun timeline(observationId: Long, before: Int, after: Int): List<Observation> = withContext(Dispatchers.IO) {
        val target = get(listOf(observationId)).firstOrNull() ?: return@withContext emptyList()
        val rows = readObservations(
            "SELECT $COLUMNS FROM observations o WHERE o.session_id = ? AND o.project = ? ORDER BY o.created_at, o.id",
            arrayOf(target.sessionId, target.project),
        )
        val index = rows.indexOfFirst { it.id == target.id }
        if (index < 0) return@withContext emptyList()
        val from = (index - before.coerceIn(0, 20)).coerceAtLeast(0)
        val to = (index + after.coerceIn(0, 20) + 1).coerceAtMost(rows.size)
        rows.subList(from, to)
    }

    override suspend fun get(ids: List<Long>): List<Observation> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val placeholders = ids.joinToString(",") { "?" }
        val rows = readObservations(
            "SELECT $COLUMNS FROM observations o WHERE o.id IN ($placeholders)",
            ids.map { it.toString() }.toTypedArray(),
        )
        val byId = rows.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }

    override suspend fun recent(project: String?, limit: Int): List<ObservationSummary> = withContext(Dispatchers.IO) {
        if (project.isNullOrBlank()) {
            readSummaries(
                "SELECT $SUMMARY_COLUMNS FROM observations o ORDER BY o.created_at DESC, o.id DESC LIMIT ?",
                arrayOf(limit.toString()),
            )
        } else {
            readSummaries(
                "SELECT $SUMMARY_COLUMNS FROM observations o WHERE o.project = ? ORDER BY o.created_at DESC, o.id DESC LIMIT ?",
                arrayOf(project, limit.toString()),
            )
        }
    }

    override suspend fun session(sessionId: String): List<Observation> = withContext(Dispatchers.IO) {
        readObservations(
            "SELECT $COLUMNS FROM observations o WHERE o.session_id = ? ORDER BY o.created_at, o.id",
            arrayOf(sessionId),
        )
    }

    private fun insert(input: ObservationInput): Long {
        val values = ContentValues().apply {
            put("session_id", input.sessionId)
            put("project", input.project)
            put("type", input.type.wire)
            put("title", input.title)
            put("facts", input.facts)
            put("files", input.files)
            put("created_at", input.createdAt)
        }
        return db.insertOrThrow("observations", null, values)
    }

    private fun readSummaries(sql: String, args: Array<String>): List<ObservationSummary> = db.rawQuery(sql, args).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ObservationSummary(
                        id = cursor.getLong(0),
                        project = cursor.getString(1),
                        type = ObservationType.fromWire(cursor.getString(2)) ?: ObservationType.CHANGE,
                        title = cursor.getString(3),
                    ),
                )
            }
        }
    }

    private fun readObservations(sql: String, args: Array<String>): List<Observation> = db.rawQuery(sql, args).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Observation(
                        id = cursor.getLong(0),
                        sessionId = cursor.getString(1),
                        project = cursor.getString(2),
                        type = ObservationType.fromWire(cursor.getString(3)) ?: ObservationType.CHANGE,
                        title = cursor.getString(4),
                        facts = cursor.getString(5),
                        files = cursor.getString(6),
                        createdAt = cursor.getLong(7),
                    ),
                )
            }
        }
    }

    private fun ftsQuery(query: String): String = query.trim().split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .joinToString(" AND ") { "\"${it.replace("\"", "\"\"")}\"" }

    private companion object {
        const val SUMMARY_COLUMNS = "o.id, o.project, o.type, o.title"
        const val COLUMNS = "o.id, o.session_id, o.project, o.type, o.title, o.facts, o.files, o.created_at"
    }
}
