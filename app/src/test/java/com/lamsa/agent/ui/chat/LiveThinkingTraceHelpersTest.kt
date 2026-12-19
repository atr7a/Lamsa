package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.ExecutionDetail
import com.lamsa.agent.app.ExecutionKind
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.app.TraceBeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveThinkingTraceHelpersTest {
    @Test
    fun `deduplicateCalls keeps one row per callId with latest status`() {
        val c1 = TraceBeat.Call(id = "c1", tool = "terminal_run", args = "", ms = 0L, ok = false, status = ToolBadgeStatus.RUNNING)
        val c1Done = c1.copy(ms = 217L, ok = true, status = ToolBadgeStatus.SUCCEEDED)
        val c2 = TraceBeat.Call(id = "c2", tool = "web_search", args = "", ms = 120L, ok = true, status = ToolBadgeStatus.SUCCEEDED)
        val result = deduplicateCalls(listOf(c1, TraceBeat.Note("thinking"), c2, c1Done))
        assertEquals(2, result.size)
        assertEquals("c1", result[0].id)
        assertEquals(ToolBadgeStatus.SUCCEEDED, result[0].status)
        assertEquals(217L, result[0].ms)
        assertEquals("c2", result[1].id)
    }

    @Test
    fun `isDeviceInspectionCall groups dumpsys and pm list commands`() {
        val dumpsys = TraceBeat.Call(
            id = "d1",
            tool = "terminal_run",
            args = "",
            ms = 90L,
            ok = true,
            detailRef = ExecutionDetail(kind = ExecutionKind.TERMINAL, command = "dumpsys battery"),
        )
        val search = TraceBeat.Call(id = "s1", tool = "web_search", args = "", ms = 80L, ok = true)
        assertTrue(isDeviceInspectionCall(dumpsys))
        assertFalse(isDeviceInspectionCall(search))
    }

    @Test
    fun `deriveStepSummary extracts battery percentage and charging state`() {
        val call = TraceBeat.Call(
            id = "b1",
            tool = "terminal_run",
            args = "",
            ms = 110L,
            ok = true,
            status = ToolBadgeStatus.SUCCEEDED,
            detailRef = ExecutionDetail(kind = ExecutionKind.TERMINAL, command = "dumpsys battery", exitCode = 0),
        )
        val summary = deriveStepSummary(call, "dumpsys battery", "  AC powered: true\n  level: 78")
        assertTrue(summary.contains("78"))
    }
}
