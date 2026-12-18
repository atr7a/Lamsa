package com.lamsa.agent.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.DriverManager

/**
 * v10/v11: workspace scoping and optional per-conversation model metadata (NULL = global user memory, non-null = a
 * project workspace's memory). Runs the real schema SQL on plain SQLite through JDBC, both paths:
 * a fresh install at the current version and an upgrade from v9.
 */
class ChatDbSchemaMigrationTest {

    private fun connection() = DriverManager.getConnection("jdbc:sqlite::memory:")

    private fun run(connection: java.sql.Connection, statements: List<String>) {
        for (sql in statements) connection.createStatement().use { it.execute(sql) }
    }

    @Test
    fun `a fresh install at v10 has the workspace_id column`() {
        connection().use { db ->
            run(db, ChatDbSchema.create)
            val columns = mutableListOf<String>()
            db.createStatement().use { s ->
                s.executeQuery("PRAGMA table_info(memories)").use { r ->
                    while (r.next()) columns.add(r.getString("name"))
                }
            }
            assertTrue("workspace_id" in columns)
            assertEquals(13, ChatDbSchema.VERSION)
        }
    }

    @Test
    fun `upgrading a v9 database adds workspace_id without touching existing rows`() {
        connection().use { db ->
            // A v9 database = the full create minus the v10 steps (steps only hold deltas from v2 up;
            // version 1 predates the base tables, so the app never upgrades from bare 1 through steps).
            run(db, ChatDbSchema.create - ChatDbSchema.migrations(9, 10).toSet())
            // A pre-v10 memory row exists exactly as the old schema stored it.
            db.createStatement().use { s ->
                s.execute(
                    "INSERT INTO memories (text, kind, confidence, created_at, updated_at) " +
                        "VALUES ('likes blue', 'ME', 'SURE', 1, 1)",
                )
            }
            run(db, ChatDbSchema.migrations(9, 10))

            val columns = mutableListOf<String>()
            db.createStatement().use { s ->
                s.executeQuery("PRAGMA table_info(memories)").use { r ->
                    while (r.next()) columns.add(r.getString("name"))
                }
            }
            assertTrue("workspace_id" in columns)

            // The old row survives with a NULL workspace (a global user memory).
            db.createStatement().use { s ->
                s.executeQuery("SELECT text, workspace_id FROM memories").use { r ->
                    assertTrue(r.next())
                    assertEquals("likes blue", r.getString(1))
                    assertEquals(null, r.getObject(2))
                    assertFalse(r.next())
                }
            }
        }
    }

    @Test
    fun `a project memory stores its workspace and dedup stays per scope`() {
        connection().use { db ->
            run(db, ChatDbSchema.create)
            db.createStatement().use { s ->
                s.execute(
                    "INSERT INTO memories (text, kind, confidence, created_at, updated_at, workspace_id) " +
                        "VALUES ('budget = 5000', 'TODO', 'SURE', 1, 1, 'ws-1')",
                )
                s.execute(
                    "INSERT INTO memories (text, kind, confidence, created_at, updated_at) " +
                        "VALUES ('budget = 5000', 'ME', 'SURE', 2, 2)",
                )
            }
            // Same words, different scopes: both rows exist, each with its own workspace scope.
            db.createStatement().use { s ->
                s.executeQuery("SELECT COUNT(*) FROM memories").use { r ->
                    r.next(); assertEquals(2, r.getInt(1))
                }
                s.executeQuery("SELECT workspace_id FROM memories WHERE updated_at = 1").use { r ->
                    r.next(); assertEquals("ws-1", r.getString(1))
                }
                s.executeQuery("SELECT workspace_id FROM memories WHERE updated_at = 2").use { r ->
                    r.next(); assertEquals(null, r.getObject(1))
                }
            }
        }
    }

    @Test
    fun `v11 adds nullable provider and model fields without changing old conversations`() {
        connection().use { db ->
            run(db, ChatDbSchema.create - ChatDbSchema.migrations(10, 11).toSet())
            db.createStatement().use { s ->
                s.execute("INSERT INTO conversations (title, updated_at) VALUES ('legacy chat', 42)")
            }
            run(db, ChatDbSchema.migrations(10, 11))
            val columns = mutableListOf<String>()
            db.createStatement().use { s ->
                s.executeQuery("PRAGMA table_info(conversations)").use { r ->
                    while (r.next()) columns.add(r.getString("name"))
                }
            }
            assertTrue("provider_mode" in columns)
            assertTrue("model_id" in columns)
            db.createStatement().use { s ->
                s.executeQuery("SELECT title, provider_mode, model_id FROM conversations").use { r ->
                    assertTrue(r.next())
                    assertEquals("legacy chat", r.getString(1))
                    assertEquals(null, r.getString(2))
                    assertEquals(null, r.getString(3))
                }
            }
        }
    }

    @Test
    fun `the migration map is complete and ordered from 1 to VERSION`() {
        // Every step from a fresh v1 install to the current version must exist (no missing rung).
        val statements = ChatDbSchema.migrations(1, ChatDbSchema.VERSION)
        assertTrue(statements.isNotEmpty())
        // Asking beyond the current version is refused, never silently wrong.
        try {
            ChatDbSchema.migrations(1, ChatDbSchema.VERSION + 1)
            throw AssertionError("expected require() to fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no migration"))
        }
    }

    @Test
    fun `v12 adds pinning, custom color, and project membership columns cleanly`() {
        connection().use { db ->
            run(db, ChatDbSchema.create - ChatDbSchema.migrations(11, 12).toSet())
            db.createStatement().use { s ->
                s.execute("INSERT INTO conversations (title, updated_at) VALUES ('v11 chat', 99)")
            }
            run(db, ChatDbSchema.migrations(11, 12))
            val columns = mutableListOf<String>()
            db.createStatement().use { s ->
                s.executeQuery("PRAGMA table_info(conversations)").use { r ->
                    while (r.next()) columns.add(r.getString("name"))
                }
            }
            assertTrue("is_pinned" in columns)
            assertTrue("card_color" in columns)
            assertTrue("badge_color" in columns)
            assertTrue("project_id" in columns)
            db.createStatement().use { s ->
                s.executeQuery("SELECT title, is_pinned, card_color, badge_color, project_id FROM conversations").use { r ->
                    assertTrue(r.next())
                    assertEquals("v11 chat", r.getString(1))
                    assertEquals(0, r.getInt(2))
                    assertEquals(null, r.getObject(3))
                    assertEquals(null, r.getObject(4))
                    assertEquals(null, r.getObject(5))
                }
            }
        }
    }
}
