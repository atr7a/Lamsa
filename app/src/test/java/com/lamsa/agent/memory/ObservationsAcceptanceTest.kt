package com.lamsa.agent.memory

import com.lamsa.agent.chat.ChatDbSchema
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.screen.CompressedScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

class ObservationsAcceptanceTest {
    @Test
    fun deterministicCaptureBatchesUsefulResultsAndSkipsNoise() = runTest {
        val repository = FakeObservationRepository()
        val service = ObservationService(repository, { "Lamsa" }, { "session-1" }, { "Fix the timeline" })
        service.captureBatch(
            listOf(
                ToolObservationEvent("write", mapOf("path" to "app/Main.kt"), "created Main.kt", true),
                ToolObservationEvent("read", mapOf("path" to "app/Main.kt"), "numbered source lines", true),
                ToolObservationEvent("edit", mapOf("path" to "RunEvent.kt"), "fixed duplicate rows", true),
                ToolObservationEvent("apply_patch", mapOf("path" to "SovereignLoop.kt"), "decision: choose Kotlin because it is native", true),
                ToolObservationEvent("webfetch", mapOf("url" to "https://example.com"), "HTTP 403", false),
                ToolObservationEvent("webfetch", mapOf("url" to "https://example.com"), "HTTP 403", false),
            ),
        )

        assertEquals(4, repository.rows.size)
        assertEquals(
            listOf(ObservationType.CHANGE, ObservationType.DISCOVERY, ObservationType.BUGFIX, ObservationType.DECISION),
            repository.rows.map { it.type },
        )
        assertTrue(repository.rows.all { it.sessionId == "session-1" && it.project == "Lamsa" })
        val summary = service.sessionSummary()
        assertTrue(summary.contains("Request: Fix the timeline"))
        assertTrue(summary.contains("Investigated:"))
        assertTrue(summary.contains("Learned:"))
        assertTrue(summary.contains("Completed:"))
        assertTrue(summary.contains("Next Steps:"))
    }

    @Test
    fun sqliteFts5SupportsSearchTimelineGetRecentAndSessionSummary() = runTest {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { statement ->
                ChatDbSchema.create.forEach { statement.execute(it) }
            }
            val repository = JdbcObservationRepository(connection)
            val first = repository.add(
                ObservationInput("s1", "Lamsa", ObservationType.DECISION, "Use Kotlin tools", "Chose Kotlin for the agent runtime", "app/Main.kt", 1000L),
            )
            val second = repository.add(
                ObservationInput("s1", "Lamsa", ObservationType.BUGFIX, "Fixed timeline merge", "Merged RunEvent rows by id", "RunEventAdapters.kt", 2000L),
            )
            repository.add(
                ObservationInput("s1", "Lamsa", ObservationType.DISCOVERY, "Discovered parser", "Found the real parser failure", "Parser.kt", 3000L),
            )
            repository.add(
                ObservationInput("s2", "Other", ObservationType.DISCOVERY, "Other project note", "Must not leak", "Other.kt", 4000L),
            )

            val hits = repository.search("timeline", "Lamsa", null, 10)
            assertEquals(listOf(second), hits.map { it.id })
            assertEquals("Fixed timeline merge", hits.single().title)
            assertEquals(listOf(first), repository.search("Kotlin", "Lamsa", ObservationType.DECISION, 10).map { it.id })

            val timeline = repository.timeline(second, before = 1, after = 1)
            assertEquals(3, timeline.size)
            assertEquals(second, timeline[1].id)
            assertEquals(2, repository.get(listOf(first, second)).size)
            assertTrue(repository.get(listOf(first)).single().facts.contains("Chose Kotlin"))

            val recent = repository.recent("Lamsa", 5)
            assertTrue(recent.none { it.project == "Other" })
            val service = ObservationService(repository, { "Lamsa" }, { "s1" }, { "Fix the timeline" })
            val summary = service.sessionSummary()
            assertTrue(summary.contains("Request: Fix the timeline"))
            assertTrue(summary.contains("Discovered parser"))
            assertTrue(summary.contains("Fixed timeline merge"))
            assertTrue(!summary.contains("Other project note"))
        }
    }

    @Test
    fun observationToolsProvideProgressiveDisclosureAndSummary() = runTest {
        val repository = FakeObservationRepository()
        val service = ObservationService(repository, { "Lamsa" }, { "s1" }, { "Fix the timeline" })
        service.captureBatch(
            listOf(
                ToolObservationEvent("read", mapOf("path" to "Parser.kt"), "found the parser failure", true),
                ToolObservationEvent("edit", mapOf("path" to "RunEvent.kt"), "fixed duplicate timeline rows", true),
            ),
        )
        val module = ObservationToolModule(repository, service)
        val context = object : ToolContext {
            override val screen: CompressedScreen? = null
            override suspend fun settled(head: String, afterTool: String?, launched: String?): ToolResult =
                ToolResult(head, null, null, null)
        }

        val search = module.run(
            "mem_search",
            buildJsonObject { put("query", "timeline") },
            context,
        )
        assertTrue(search.output.contains("RunEvent.kt"))
        assertTrue(!search.output.contains("duplicate timeline rows"))
        val id = repository.rows.single { it.type == ObservationType.BUGFIX }.id
        val timeline = module.run(
            "mem_timeline",
            buildJsonObject { put("observationId", id) },
            context,
        )
        assertTrue(timeline.output.contains("duplicate timeline rows"))
        val full = module.run(
            "mem_get",
            buildJsonObject { putJsonArray("ids") { add(JsonPrimitive(id)) } },
            context,
        )
        assertTrue(full.output.contains("fixed duplicate timeline rows"))
        val summary = module.run("mem_summary", buildJsonObject { }, context)
        assertTrue(summary.output.contains("Request: Fix the timeline"))
        assertTrue(summary.output.contains("Next Steps:"))
    }

    @Test
    fun memGetDeclaresAnIntegerArray() {
        val repository = FakeObservationRepository()
        val service = ObservationService(repository, { "Lamsa" }, { "s1" })
        val module = ObservationToolModule(repository, service)
        val get = module.specs.single { it.name == "mem_get" }
        val ids = get.parameters.getValue("properties").let { properties ->
            (properties as kotlinx.serialization.json.JsonObject).getValue("ids")
        }
        assertEquals("array", (ids as kotlinx.serialization.json.JsonObject).getValue("type").jsonPrimitiveContent())
        val args = buildJsonObject { putJsonArray("ids") { add(JsonPrimitive(1)); add(JsonPrimitive(2)) } }
        assertTrue(args.getValue("ids") is kotlinx.serialization.json.JsonArray)
        assertTrue(module.specs.any { it.name == "mem_summary" })
    }

    private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveContent(): String =
        (this as kotlinx.serialization.json.JsonPrimitive).content

    private class FakeObservationRepository : ObservationRepository {
        val rows = mutableListOf<Observation>()
        private var nextId = 1L

        override suspend fun add(input: ObservationInput): Long {
            val row = Observation(nextId++, input.sessionId, input.project, input.type, input.title, input.facts, input.files, input.createdAt)
            rows += row
            return row.id
        }

        override suspend fun search(query: String, project: String?, type: ObservationType?, limit: Int): List<ObservationSummary> =
            rows.asSequence()
                .filter { project == null || it.project == project }
                .filter { type == null || it.type == type }
                .filter { query.isBlank() || it.title.contains(query, true) || it.facts.contains(query, true) }
                .sortedByDescending { it.createdAt }
                .take(limit)
                .map { ObservationSummary(it.id, it.project, it.type, it.title) }
                .toList()

        override suspend fun timeline(observationId: Long, before: Int, after: Int): List<Observation> {
            val target = rows.firstOrNull { it.id == observationId } ?: return emptyList()
            val sessionRows = rows.filter { it.sessionId == target.sessionId && it.project == target.project }
            val index = sessionRows.indexOfFirst { it.id == observationId }
            return sessionRows.subList((index - before).coerceAtLeast(0), (index + after + 1).coerceAtMost(sessionRows.size))
        }

        override suspend fun get(ids: List<Long>): List<Observation> = ids.mapNotNull { id -> rows.firstOrNull { it.id == id } }

        override suspend fun recent(project: String?, limit: Int): List<ObservationSummary> =
            rows.filter { project == null || it.project == project }
                .sortedByDescending { it.createdAt }
                .take(limit)
                .map { ObservationSummary(it.id, it.project, it.type, it.title) }

        override suspend fun session(sessionId: String): List<Observation> = rows.filter { it.sessionId == sessionId }
    }

    private class JdbcObservationRepository(private val connection: Connection) : ObservationRepository {
        override suspend fun add(input: ObservationInput): Long {
            connection.prepareStatement(
                "INSERT INTO observations(session_id, project, type, title, facts, files, created_at) VALUES(?,?,?,?,?,?,?)",
            ).use { statement ->
                statement.setString(1, input.sessionId)
                statement.setString(2, input.project)
                statement.setString(3, input.type.wire)
                statement.setString(4, input.title)
                statement.setString(5, input.facts)
                statement.setString(6, input.files)
                statement.setLong(7, input.createdAt)
                statement.executeUpdate()
            }
            return connection.createStatement().use { statement ->
                statement.executeQuery("SELECT last_insert_rowid()").use { result ->
                    result.next()
                    result.getLong(1)
                }
            }
        }

        override suspend fun addAll(inputs: List<ObservationInput>) {
            val autoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                inputs.forEach { add(it) }
                connection.commit()
            } catch (error: Throwable) {
                connection.rollback()
                throw error
            } finally {
                connection.autoCommit = autoCommit
            }
        }

        override suspend fun search(query: String, project: String?, type: ObservationType?, limit: Int): List<ObservationSummary> {
            if (query.isBlank()) return recent(project, limit)
            val where = buildList {
                if (!project.isNullOrBlank()) add("o.project = ?")
                if (type != null) add("o.type = ?")
            }
            val suffix = if (where.isEmpty()) "" else " AND ${where.joinToString(" AND ")}"
            val args = mutableListOf<String>()
            args += query.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" AND ") { "\"$it\"" }
            if (!project.isNullOrBlank()) args += project
            if (type != null) args += type.wire
            args += limit.toString()
            return query(
                "SELECT o.id, o.project, o.type, o.title FROM observations o WHERE o.id IN " +
                    "(SELECT rowid FROM observations_fts WHERE observations_fts MATCH ?) $suffix " +
                    "ORDER BY o.created_at DESC, o.id DESC LIMIT ?",
                args,
            ) { result ->
                ObservationSummary(result.getLong(1), result.getString(2), ObservationType.fromWire(result.getString(3))!!, result.getString(4))
            }
        }

        override suspend fun timeline(observationId: Long, before: Int, after: Int): List<Observation> {
            val target = get(listOf(observationId)).firstOrNull() ?: return emptyList()
            val rows = query(
                "SELECT ${columns()} FROM observations o WHERE o.session_id = ? AND o.project = ? ORDER BY o.created_at, o.id",
                listOf(target.sessionId, target.project),
            ) { observation(it) }
            val index = rows.indexOfFirst { it.id == target.id }
            return rows.subList((index - before).coerceAtLeast(0), (index + after + 1).coerceAtMost(rows.size))
        }

        override suspend fun get(ids: List<Long>): List<Observation> {
            if (ids.isEmpty()) return emptyList()
            val placeholders = ids.joinToString(",") { "?" }
            val rows = query("SELECT ${columns()} FROM observations o WHERE o.id IN ($placeholders)", ids.map { it.toString() }) { observation(it) }
            val byId = rows.associateBy { it.id }
            return ids.mapNotNull { byId[it] }
        }

        override suspend fun recent(project: String?, limit: Int): List<ObservationSummary> {
            val where = if (project.isNullOrBlank()) "" else " WHERE o.project = ?"
            val args = mutableListOf<String>()
            if (!project.isNullOrBlank()) args += project
            args += limit.toString()
            return query(
                "SELECT o.id, o.project, o.type, o.title FROM observations o $where ORDER BY o.created_at DESC, o.id DESC LIMIT ?",
                args,
            ) { result -> ObservationSummary(result.getLong(1), result.getString(2), ObservationType.fromWire(result.getString(3))!!, result.getString(4)) }
        }

        override suspend fun session(sessionId: String): List<Observation> = query(
            "SELECT ${columns()} FROM observations o WHERE o.session_id = ? ORDER BY o.created_at, o.id",
            listOf(sessionId),
        ) { observation(it) }

        private fun columns() = "o.id, o.session_id, o.project, o.type, o.title, o.facts, o.files, o.created_at"

        private fun <T> query(sql: String, args: List<String>, row: (java.sql.ResultSet) -> T): List<T> =
            connection.prepareStatement(sql).use { statement ->
                args.forEachIndexed { index, value -> statement.setString(index + 1, value) }
                statement.executeQuery().use { result ->
                    buildList { while (result.next()) add(row(result)) }
                }
            }

        private fun observation(result: java.sql.ResultSet) = Observation(
            result.getLong(1), result.getString(2), result.getString(3),
            ObservationType.fromWire(result.getString(4))!!, result.getString(5), result.getString(6),
            result.getString(7), result.getLong(8),
        )
    }
}
