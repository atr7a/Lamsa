package com.lamsa.agent.core

import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelTurn
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.screen.ScreenSnapshot
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripts turns in order, repeating the last one forever, and records every input the loop sent. */
private class ScriptedModel(private val turns: MutableList<ModelTurn>) : ModelClient {
    var calls = 0
        private set
    val inputs = mutableListOf<List<InputItem>>()

    override suspend fun next(
        instructions: String,
        input: List<InputItem>,
        tools: List<ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelTurn {
        calls++
        inputs += input.toList()
        return turns.removeFirstOrNull() ?: turns.lastOrNull() ?: ModelTurn(null, emptyList(), null)
    }
}

private fun model(text: String) = ScriptedModel(mutableListOf(ModelTurn(text, emptyList(), null)))

private fun executor() = ToolExecutor(
    FakeDeviceController(listOf(ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
    FakeUserGate(),
)

private suspend fun runOnce(model: ModelClient, ledger: TaskLedger?, store: TaskLedgerStore? = null) =
    AgentLoop(model, executor(), SteeringQueue(), instructions = "test", taskLedger = ledger, ledgerStore = store)
        .run(history = emptyList(), message = "continue", observeFirst = false)
        .toList()

private fun resumedLedger(): TaskLedger = TaskLedger.fromCheckpoint(
    TaskLedgerCheckpoint(
        goal = "research then write the report",
        subtasks = listOf(
            SubtaskEntry(1, "research", "sources found", SubtaskStatus.DONE),
            SubtaskEntry(2, "write the report", "file exists", SubtaskStatus.PENDING),
        ),
        steps = listOf(ExecutedStepRecord(1, "search_files", ExecutionPath.DIRECT_INTERNAL, "found 3 sources", true, 120)),
        numericFacts = mapOf("source_count" to "3"),
    ),
)

/** Directive §13-A: PLAN/BUILD orchestration — resume context, plan persistence, Task ID reuse. */
class OrchestrationPlanBuildTest {

    @Test
    fun resumedLedgerIsGivenBackToTheModelOnTheFirstCall() = runTest {
        val m = model("continuing from the ledger")
        runOnce(m, resumedLedger())

        assertEquals(1, m.calls)
        val block = m.inputs[0].filterIsInstance<InputItem.DeveloperText>()
            .singleOrNull { it.text.contains(RESUMED_LEDGER_HEADER) }
        assertNotNull("the restored ledger must be injected, not dropped", block)
        block!!
        assertTrue(block.text.contains("research then write the report"))
        assertTrue(block.text.contains("[DONE] #1 research"))
        assertTrue(block.text.contains("found 3 sources"))
        assertTrue(block.text.contains("source_count = 3"))
        assertTrue(block.text.contains("[PENDING] #2 write the report"))
    }

    @Test
    fun freshLedgerInjectsNothingSoThePromptCacheStaysClean() = runTest {
        val m = model("fresh run")
        runOnce(m, TaskLedger("new goal"))

        assertEquals(1, m.calls)
        assertNull(m.inputs[0].filterIsInstance<InputItem.DeveloperText>()
            .singleOrNull { it.text.contains(RESUMED_LEDGER_HEADER) })
    }

    @Test
    fun planRunPersistsSubtasksIntoTheStoreForTheSameTaskId() = runTest {
        val ledger = TaskLedger("backup photos then compress them")
        val store = RecordingStore()
        val saved = PlanPersistence.persistPlan(ledger.goal, ledger, store)

        assertEquals(2, saved)
        assertEquals(2, ledger.subtasksSnapshot().size)
        assertEquals(SubtaskStatus.PENDING, ledger.subtasksSnapshot()[0].status)
        assertEquals("backup photos", ledger.subtasksSnapshot()[0].description)
        assertTrue(store.saved.containsKey(ledger.goal))
        assertEquals(ledger.checkpoint(), store.saved[ledger.goal]!!.checkpoint())
    }

    @Test
    fun planPersistenceNeverOverwritesAnExistingPlanOrSavesBlankGoals() = runTest {
        val ledger = resumedLedger()
        val store = RecordingStore()
        assertEquals(0, PlanPersistence.persistPlan("another goal", ledger, store))
        assertTrue(store.saved.isEmpty())
        assertEquals(2, ledger.subtasksSnapshot().size)

        val blank = TaskLedger("   ")
        assertEquals(0, PlanPersistence.persistPlan(blank.goal, blank, store))
        assertTrue(blank.subtasksSnapshot().isEmpty())
    }

    @Test
    fun buildResumesTheSameGoalKeyedLedgerWithCompletedWorkKept() = runTest {
        val first = TaskLedger("research then write the report")
        val store = RecordingStore()
        PlanPersistence.persistPlan(first.goal, first, store)
        first.recordStep("search_files", ExecutionPath.DIRECT_INTERNAL, "found 3 sources", true, 120)
        first.updateSubtask(1, SubtaskStatus.DONE)
        store.save(first)

        val restored = store.load("research then write the report")
        assertNotNull("BUILD must retrieve the exact saved plan by Task ID (goal text)", restored)
        restored!!
        assertEquals(first.subtasksSnapshot(), restored.subtasksSnapshot())
        assertEquals(1, restored.stepsSnapshot().size)
        assertEquals(SubtaskStatus.DONE, restored.subtasksSnapshot()[0].status)
        assertNull(store.load("a different task"))
    }

    @Test
    fun interruptedRunResumesWithInProgressBackToPendingAndNoCompletedStepRepeated() = runTest {
        val checkpoint = TaskLedgerCheckpoint(
            goal = "backup photos then compress them",
            subtasks = listOf(
                SubtaskEntry(1, "backup photos", "copies exist", SubtaskStatus.DONE),
                SubtaskEntry(2, "compress them", "archive exists", SubtaskStatus.IN_PROGRESS),
            ),
            steps = listOf(
                ExecutedStepRecord(1, "copy_file", ExecutionPath.DIRECT_INTERNAL, "copied 5 photos", true, 90),
                ExecutedStepRecord(2, "archive", ExecutionPath.DIRECT_INTERNAL, "interrupted", false, 40),
            ),
        )
        val restored = TaskLedger.fromCheckpoint(checkpoint)

        assertEquals(SubtaskStatus.PENDING, restored.subtasksSnapshot()[1].status)
        assertEquals(SubtaskStatus.DONE, restored.subtasksSnapshot()[0].status)
        assertEquals(2, restored.stepsSnapshot().size)
        assertTrue(restored.subtasksSnapshot()[0].status != SubtaskStatus.IN_PROGRESS)

        val m = model("resuming")
        runOnce(m, restored)
        val block = m.inputs[0].filterIsInstance<InputItem.DeveloperText>()
            .single { it.text.contains(RESUMED_LEDGER_HEADER) }
        assertTrue(block.text.contains("[PENDING] #2 compress them"))
        assertTrue(block.text.contains("copied 5 photos"))
    }
}

/** In-memory [TaskLedgerStore] mirroring the goal-keyed contract of [SqliteTaskLedgerStore]. */
private class RecordingStore : TaskLedgerStore {
    val saved = LinkedHashMap<String, TaskLedger>()

    override suspend fun save(ledger: TaskLedger) {
        saved[ledger.goal] = TaskLedger.fromCheckpoint(ledger.checkpoint())
    }

    override suspend fun load(goal: String): TaskLedger? = saved[goal]

    override suspend fun clear(goal: String) {
        saved.remove(goal)
    }
}
