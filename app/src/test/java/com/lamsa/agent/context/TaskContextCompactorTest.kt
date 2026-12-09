package com.lamsa.agent.context

import com.lamsa.agent.core.ExecutionPath
import com.lamsa.agent.core.TaskLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskContextCompactorTest {

    private fun ledgerWithSteps(count: Int): TaskLedger {
        val ledger = TaskLedger("Book a flight to Tokyo")
        ledger.setSubtasks(listOf("search flights" to "options listed", "book cheapest" to "booking made"))
        ledger.updateSubtask(1, com.lamsa.agent.core.SubtaskStatus.DONE)
        ledger.recordNumericFact("price_jpy", "148000")
        repeat(count) { i ->
            ledger.recordStep("web_search", ExecutionPath.DIRECT_INTERNAL, "step $i result", succeeded = i % 5 != 0, durationMs = 10L)
        }
        return ledger
    }

    @Test
    fun `older steps collapse into a per-tool summary, recent steps stay verbatim`() {
        val result = TaskContextCompactor.compact(ledgerWithSteps(30), maxRecentSteps = 8)
        assertEquals(8, result.stepsKept)
        assertEquals(22, result.stepsSummarized)
        assertTrue(result.block.contains("Earlier steps (compacted, 22): web_search ×22"))
        assertTrue(result.block.contains("#30 [web_search/ok] step 29 result"))
        assertTrue(result.block.contains("price_jpy = 148000"))
        assertTrue(result.block.contains("[DONE] #1 search flights"))
        assertTrue(result.block.contains("Goal: Book a flight to Tokyo"))
        assertTrue(!result.block.contains("step 2 result"))
    }

    @Test
    fun `a short task is passed through without any compaction`() {
        val result = TaskContextCompactor.compact(ledgerWithSteps(3))
        assertEquals(3, result.stepsKept)
        assertEquals(0, result.stepsSummarized)
        assertTrue(!result.block.contains("Earlier steps"))
    }
}
