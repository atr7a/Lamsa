package com.lamsa.agent.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12 empty-response recovery: after tools ran but the model's final reply came back empty, the run
 * must finish with a truthful summary built from the verified task ledger — never a fake success, and
 * never a failure when verified work exists. An empty ledger still counts as a failure (null).
 */
class TaskLedgerRecoveryTest {

    @Test
    fun emptyLedgerHasNoRecoverySummary() {
        assertNull(TaskLedger("goal").recoverySummary())
    }

    @Test
    fun summaryReportsCountsAndLastVerifiedStep() {
        val ledger = TaskLedger("send the report")
        ledger.recordStep("list_dir", ExecutionPath.DIRECT_INTERNAL, "Downloads: 3 entries", true, 12)
        ledger.recordStep("write_file", ExecutionPath.DIRECT_INTERNAL, "OK: report.md written", true, 40)
        ledger.recordStep("send_mail", ExecutionPath.DIRECT_INTERNAL, "ERROR: offline", false, 5)
        val summary = ledger.recoverySummary()
        assertTrue(summary!!.contains("2 of 3 executed steps succeeded"))
        assertTrue(summary.contains("1 failed"))
        assertTrue(summary.contains("write_file"))
        assertTrue(summary.contains("OK: report.md written"))
        assertFalse(summary.contains("send_mail"))
    }

    @Test
    fun summaryWithNoFailuresOmitsFailureClause() {
        val ledger = TaskLedger("goal")
        ledger.recordStep("read_file", ExecutionPath.DIRECT_INTERNAL, "OK: 12 lines", true, 7)
        val summary = ledger.recoverySummary()!!
        assertTrue(summary.contains("1 of 1 executed steps succeeded"))
        assertFalse(summary.contains("failed"))
        assertTrue(summary.contains("read_file"))
    }

    @Test
    fun failedOnlyLedgerStillReportsTruthfully() {
        val ledger = TaskLedger("goal")
        ledger.recordStep("archive", ExecutionPath.DIRECT_INTERNAL, "BLOCKED: no such folder", false, 3)
        val summary = ledger.recoverySummary()!!
        assertTrue(summary.contains("0 of 1 executed steps succeeded"))
        assertTrue(summary.contains("1 failed"))
        assertFalse(summary.contains("Last verified step"))
    }
}
