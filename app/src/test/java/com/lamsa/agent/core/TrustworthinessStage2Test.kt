package com.lamsa.agent.core

import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelTurn
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.screen.ScreenSnapshot
import com.lamsa.agent.policy.GrantScope
import com.lamsa.agent.policy.PermissionTier
import com.lamsa.agent.policy.ScopedDecision
import com.lamsa.agent.policy.ScopedPermissionStore
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripts the calls in [turns] in order, repeating the last one; records every input the loop sent. */
private class ScriptedClient(private val turns: MutableList<ModelTurn>) : ModelClient {
    val inputs = mutableListOf<List<InputItem>>()

    override suspend fun next(
        instructions: String,
        input: List<InputItem>,
        tools: List<com.lamsa.agent.model.ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelTurn {
        inputs += input.toList()
        return turns.removeFirstOrNull() ?: turns.lastOrNull() ?: ModelTurn(null, emptyList(), null)
    }
}

private fun ledgerExecutor() = ToolExecutor(
    FakeDeviceController(listOf(ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
    FakeUserGate(),
)

private fun call(name: String, args: String = "{}") = ModelTurn(null, listOf(InputItem.FunctionCall("c-$name-$args", name, args)), null)

/** Counts saves; the SQL path itself is covered by TaskLedgerCheckpointTest. */
private class CountingLedgerStore : TaskLedgerStore {
    var saves = 0
    var last: TaskLedger? = null
    override suspend fun save(ledger: TaskLedger) {
        saves++
        last = ledger
    }

    override suspend fun load(goal: String): TaskLedger? = null
    override suspend fun clear(goal: String) {}
}

class TrustworthinessStage2Test {

    @Test
    fun `every executed tool step lands in the task ledger with checkpoints`() = runTest {
        val turns = (1..100).map { i -> call("list_apps", """{"query":"q$i"}""") } + call("finish", """{"summary":"done"}""")
        val client = ScriptedClient(turns.toMutableList())
        val ledger = TaskLedger("price survey")
        val store = CountingLedgerStore()

        val events = AgentLoop(client, ledgerExecutor(), SteeringQueue(), instructions = "test", taskLedger = ledger, ledgerStore = store)
            .run(history = emptyList(), message = "survey prices", observeFirst = false)
            .toList()

        assertTrue(events.last() is AgentEvent.Finished)
        assertEquals("all 100 tool steps plus nothing else", 100, ledger.stepsSnapshot().size)
        assertEquals(100, ledger.stepsSnapshot().count { it.toolName == "list_apps" })
        assertTrue("periodic checkpoints were saved", store.saves >= 19)
        assertEquals("the final checkpoint is the full ledger", 100, store.last?.stepsSnapshot()?.size)
        assertTrue(ledger.renderContextBlock().contains("Goal: price survey"))
    }

    @Test
    fun `a resumed ledger keeps its steps and pending subtasks`() {
        val first = TaskLedger("long task")
        first.setSubtasks(listOf("step a" to "a done", "step b" to "b done"))
        first.updateSubtask(1, SubtaskStatus.DONE)
        first.updateSubtask(2, SubtaskStatus.IN_PROGRESS)
        first.recordStep("list_apps", ExecutionPath.DIRECT_INTERNAL, "listed", true, 10)
        first.recordNumericFact("price", "199.99")

        val resumed = TaskLedger.fromCheckpoint(first.checkpoint())

        assertEquals(SubtaskStatus.DONE, resumed.subtasksSnapshot()[0].status)
        assertEquals("an interrupted subtask goes back to pending", SubtaskStatus.PENDING, resumed.subtasksSnapshot()[1].status)
        assertEquals(1, resumed.stepsSnapshot().size)
        assertEquals("199.99", resumed.numericFactsSnapshot()["price"])
    }

    @Test
    fun `doom loop blocks the third identical call in the real loop`() = runTest {
        val client = ScriptedClient(
            mutableListOf(
                call("list_apps", """{"query":"same"}"""),
                call("list_apps", """{"query":"same"}"""),
                call("list_apps", """{"query":"same"}"""),
                call("finish", """{"summary":"gave up honestly"}"""),
            ),
        )

        val events = AgentLoop(client, ledgerExecutor(), SteeringQueue(), instructions = "test")
            .run(history = emptyList(), message = "loop test", observeFirst = false)
            .toList()

        assertTrue(events.last() is AgentEvent.Finished)
        val blocked = client.inputs
            .filterIsInstance<List<InputItem>>()
            .flatten()
            .filterIsInstance<InputItem.FunctionOutput>()
            .any { it.output.startsWith("BLOCKED: Doom-loop detected") }
        assertTrue("the repeated call must be blocked inside the run loop", blocked)
    }

    @Test
    fun `scoped grants allow within scope and never money security delete send or shell`() {
        var now = 1_000L
        val store = ScopedPermissionStore(clock = { now })

        assertEquals(ScopedDecision.ASK, store.effectiveDecision("files"))

        store.grant("files", PermissionTier.ALLOW_ALWAYS, folderPath = "/sdcard/Download", ttlMs = 60_000)
        assertEquals(
            ScopedDecision.ALLOW,
            store.effectiveDecision("files", folderPath = "/sdcard/Download"),
        )
        assertEquals(
            "another folder stays ask-first",
            ScopedDecision.ASK,
            store.effectiveDecision("files", folderPath = "/sdcard/DCIM"),
        )

        store.grant("files", PermissionTier.ALLOW_ALWAYS)
        assertTrue(store.autoAllows(RiskCategory.CHANGE, "files", "file_write"))
        assertFalse("money always asks", store.autoAllows(RiskCategory.MONEY, "files", "file_write"))
        assertFalse("security always asks", store.autoAllows(RiskCategory.SECURITY, "files", "file_write"))
        assertFalse("delete always asks", store.autoAllows(RiskCategory.DELETE, "files", "file_write"))
        assertFalse("sending always asks", store.autoAllows(RiskCategory.SEND, "files", "file_write"))
        assertFalse("a shell never inherits a scoped allow", store.autoAllows(RiskCategory.CHANGE, "files", "terminal_run"))
        assertEquals(ScopedDecision.ASK, store.effectiveDecision("files", toolName = "terminal_run"))

        store.grant("temp", PermissionTier.ALLOW_ALWAYS, ttlMs = 60_000)
        now += 61_000
        assertEquals("an expired grant stops applying", ScopedDecision.ASK, store.effectiveDecision("temp"))
    }

    @Test
    fun `task scoped grants end with the task and deny beats allow`() {
        var now = 0L
        val store = ScopedPermissionStore(clock = { now })

        store.grant("mcp_drive", PermissionTier.ALLOW_THIS_TASK, projectId = "p1")
        assertEquals(ScopedDecision.ALLOW, store.effectiveDecision("mcp_drive", projectId = "p1"))
        assertEquals("another project is not covered", ScopedDecision.ASK, store.effectiveDecision("mcp_drive", projectId = "p2"))

        store.endTask()
        assertEquals("a task grant dies with its task", ScopedDecision.ASK, store.effectiveDecision("mcp_drive", projectId = "p1"))

        store.grant("web", PermissionTier.ALLOW_ALWAYS)
        store.grant("web", PermissionTier.DENY)
        assertEquals(ScopedDecision.DENY, store.effectiveDecision("web"))
        store.revoke("web")
        assertEquals(ScopedDecision.ASK, store.effectiveDecision("web"))
    }
}
