package com.lamsa.agent.core

import com.lamsa.agent.chat.ChatDbSchema
import java.sql.DriverManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The checkpoint round-trip of [SqliteTaskLedgerStore] (WP-2): save, then load into a fresh ledger that
 * resumes from the last completed step. The SQL runs on plain SQLite, like the other schema tests.
 */
class TaskLedgerCheckpointTest {

    private fun freshConnection() = DriverManager.getConnection("jdbc:sqlite::memory:")

    @Test
    fun checkpointRoundTripRestoresGoalSubtasksStepsAndFacts() {
        val ledger = TaskLedger("buy a train ticket")
        ledger.setSubtasks(listOf("find the app" to "app is open", "pay" to "ticket issued"))
        ledger.updateSubtask(1, SubtaskStatus.DONE)
        ledger.updateSubtask(2, SubtaskStatus.IN_PROGRESS)
        ledger.recordStep("open_app", ExecutionPath.GUI_VISION, "opened Korail", succeeded = true, durationMs = 120)
        ledger.recordStep("type_query", ExecutionPath.GUI_VISION, "typed Seoul->Busan", succeeded = false, durationMs = 80)
        ledger.recordNumericFact("fare", "52000 KRW")

        val state = TaskLedgerCodec.encode(ledger.checkpoint())
        val restored = TaskLedger.fromCheckpoint(TaskLedgerCodec.decode(state))

        assertEquals(ledger.goal, restored.goal)
        // The interrupted subtask (was IN_PROGRESS) goes back to pending: it was not finished.
        assertEquals(
            listOf(1 to SubtaskStatus.DONE, 2 to SubtaskStatus.PENDING),
            restored.subtasksSnapshot().map { it.id to it.status },
        )
        assertEquals(ledger.stepsSnapshot(), restored.stepsSnapshot())
        assertEquals(mapOf("fare" to "52000 KRW"), restored.numericFactsSnapshot())
        // Resume point: the newest step that actually worked (the failed type_query does not count).
        assertEquals("open_app", restored.lastCompletedStep()?.toolName)
    }

    @Test
    fun lastCompletedStepSkipsFailedSteps() {
        val ledger = TaskLedger("goal")
        ledger.recordStep("a", ExecutionPath.DIRECT_INTERNAL, "ok", succeeded = true, durationMs = 1)
        ledger.recordStep("b", ExecutionPath.DIRECT_INTERNAL, "no", succeeded = false, durationMs = 1)
        assertEquals("a", ledger.lastCompletedStep()?.toolName)
    }

    @Test
    fun upsertAndLoadRoundTripOnSqlite() = runBlocking {
        java.lang.Class.forName("org.sqlite.JDBC")
        val connection = freshConnection()
        ChatDbSchema.create.forEach { connection.createStatement().execute(it) }

        val ledger = TaskLedger("resume me")
        ledger.setSubtasks(listOf("step one" to "done", "step two" to "pending"))
        ledger.updateSubtask(1, SubtaskStatus.DONE)
        ledger.recordStep("open", ExecutionPath.DIRECT_INTERNAL, "opened", succeeded = true, durationMs = 5)

        connection.prepareStatement(TaskLedgerSql.UPSERT).use { ps ->
            ps.setString(1, ledger.goal)
            ps.setString(2, TaskLedgerCodec.encode(ledger.checkpoint()))
            ps.setLong(3, 1_000L)
            ps.executeUpdate()
        }
        // A second save for the same goal replaces the row instead of duplicating it.
        connection.prepareStatement(TaskLedgerSql.UPSERT).use { ps ->
            ps.setString(1, ledger.goal)
            ps.setString(2, TaskLedgerCodec.encode(ledger.checkpoint()))
            ps.setLong(3, 2_000L)
            ps.executeUpdate()
        }

        val loaded = connection.prepareStatement(TaskLedgerSql.LOAD).use { ps ->
            ps.setString(1, ledger.goal)
            ps.executeQuery().use { rs ->
                assertTrue(rs.next())
                rs.getString(1)
            }
        }
        val restored = TaskLedger.fromCheckpoint(TaskLedgerCodec.decode(loaded))
        assertEquals("resume me", restored.goal)
        assertEquals(SubtaskStatus.DONE, restored.subtasksSnapshot()[0].status)
        assertEquals("open", restored.lastCompletedStep()?.toolName)

        connection.prepareStatement(TaskLedgerSql.CLEAR).use { ps ->
            ps.setString(1, ledger.goal)
            ps.executeUpdate()
        }
        val afterClear = connection.prepareStatement(TaskLedgerSql.LOAD).use { ps ->
            ps.setString(1, ledger.goal)
            ps.executeQuery().use { rs -> rs.next() }
        }
        assertTrue(!afterClear)
    }
}
