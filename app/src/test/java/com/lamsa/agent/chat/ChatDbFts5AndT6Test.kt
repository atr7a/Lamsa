package com.lamsa.agent.chat

import com.lamsa.agent.memory.HybridMemoryGuard
import com.lamsa.agent.memory.MemoryReviewStatus
import com.lamsa.agent.memory.MemorySaveOutcome
import com.lamsa.agent.models.LiveProviderDiscovery
import com.lamsa.agent.models.ProviderCatalog
import com.lamsa.agent.models.ProviderDiscoveryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.DriverManager

class ChatDbFts5AndT6Test {

    @Test
    fun `migration from v12 to v13 adds fts5 tables and preserves existing rows`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                // Simulate a v12 database by running migrations up to 12 using fresh create minus v13
                // Actually recreate minimal v12 memories + run full v12->v13 statements from ChatDbSchema
                stmt.execute(
                    "CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, kind TEXT NOT NULL, " +
                        "confidence TEXT NOT NULL, conversation_id INTEGER, origin TEXT, date TEXT, due TEXT, " +
                        "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, workspace_id INTEGER)",
                )
                stmt.execute(
                    "INSERT INTO memories (text, kind, confidence, created_at, updated_at) " +
                        "VALUES ('Prefers Arabic responses', 'PREFERENCE', 'SURE', 1, 1)",
                )
                for (sql in ChatDbSchema.migrations(12, 13)) {
                    stmt.execute(sql)
                }
                // Verify backfilled FTS5 memory query works
                stmt.executeQuery("SELECT rowid FROM memories_fts5 WHERE memories_fts5 MATCH 'Arabic'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
                // Verify library_files + FTS5 trigger works
                stmt.execute(
                    "INSERT INTO library_files (scope, name, path, summary, updated_at) " +
                        "VALUES ('global', 'spec.pdf', '/docs/spec.pdf', 'Lamsa wayfinder architecture', 2)",
                )
                stmt.executeQuery("SELECT rowid FROM library_files_fts WHERE library_files_fts MATCH 'wayfinder'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
                // Verify new review columns have backward-compatible defaults
                stmt.executeQuery("SELECT auto_saved, review_status FROM memories WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(0, rs.getInt(1))
                    assertEquals("confirmed", rs.getString(2))
                }
            }
        }
    }

    @Test
    fun `v12 to v13 migration succeeds without FTS5 statements on stock Android SQLite`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    "CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, kind TEXT NOT NULL, " +
                        "confidence TEXT NOT NULL, conversation_id INTEGER, origin TEXT, date TEXT, due TEXT, " +
                        "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, workspace_id INTEGER)",
                )
                stmt.execute(
                    "INSERT INTO memories (text, kind, confidence, created_at, updated_at) " +
                        "VALUES ('Prefers Arabic responses', 'PREFERENCE', 'SURE', 1, 1)",
                )
                val safeStatements = ChatDbSchema.migrations(12, 13).filterNot(ChatDbSchema::isFts5Statement)
                assertTrue(safeStatements.size < ChatDbSchema.migrations(12, 13).size)
                for (sql in safeStatements) {
                    stmt.execute(sql)
                }
                stmt.executeQuery("SELECT auto_saved, review_status FROM memories WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(0, rs.getInt(1))
                    assertEquals("confirmed", rs.getString(2))
                }
                stmt.execute(
                    "INSERT INTO library_files (scope, name, path, summary, updated_at) " +
                        "VALUES ('global', 'note.md', '/docs/note.md', 'No FTS5 required', 2)",
                )
                stmt.executeQuery("SELECT name FROM library_files WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("note.md", rs.getString(1))
                }
                assertFalse(ChatDbSchema.compactStatements(hasFts5 = false).any(ChatDbSchema::isFts5Statement))
            }
        }
    }

    @Test
    fun `hybrid memory guard blocks secrets and marks non-sensitive auto-saves reviewable`() {
        val blockedKey = HybridMemoryGuard.evaluateAutoSave("my openai key is sk-1234567890abcdef")
        assertEquals(MemorySaveOutcome.BLOCKED_SECRET, blockedKey.outcome)
        assertFalse(blockedKey.canUndo)

        val blockedPin = HybridMemoryGuard.evaluateAutoSave("رمز التحقق هو 482910")
        assertEquals(MemorySaveOutcome.BLOCKED_SECRET, blockedPin.outcome)

        val allowed = HybridMemoryGuard.evaluateAutoSave("User prefers dark neon-violet theme")
        assertEquals(MemorySaveOutcome.SAVED_AUTO_REVIEWABLE, allowed.outcome)
        assertEquals(MemoryReviewStatus.PENDING_REVIEW, allowed.reviewStatus)
        assertTrue(allowed.autoSaved)
        assertTrue(allowed.canUndo)
    }

    @Test
    fun `live provider discovery reports honest unknown available and unavailable states`() {
        val presets = listOf(ProviderCatalog.presets[0], ProviderCatalog.presets[1])
        var clock = 1000L
        val discovery = LiveProviderDiscovery(presets = presets, refreshIntervalMs = 10_000L) { clock }

        // Before first probe every provider is honestly unknown
        assertEquals(ProviderDiscoveryStatus.UNKNOWN, discovery.snapshot()[presets[0].id]?.status)

        val res = discovery.refreshIfDue { preset ->
            if (preset.id == presets[0].id) {
                Result.success(listOf("gpt-5", "gpt-5-mini"))
            } else {
                Result.failure(RuntimeException("Offline"))
            }
        }
        assertEquals(ProviderDiscoveryStatus.AVAILABLE, res[presets[0].id]?.status)
        assertEquals(listOf("gpt-5", "gpt-5-mini"), res[presets[0].id]?.models)
        assertEquals(ProviderDiscoveryStatus.UNAVAILABLE, res[presets[1].id]?.status)
        assertTrue(res[presets[1].id]?.models?.isEmpty() == true)
    }
}
