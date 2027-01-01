package com.lamsa.agent.ui.chat

import com.lamsa.agent.core.RunEvent
import com.lamsa.agent.core.RunEventGroup
import com.lamsa.agent.core.RunEventKind
import com.lamsa.agent.core.RunEventStatus
import com.lamsa.agent.core.normalizeRunEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunEventTimelineTextTest {
    @Test
    fun arabicLabelsUseSingularAndPluralForms() {
        assertTrue(runEventGroupLabel(group(RunEventKind.BROWSE, 1), true).contains("قرأت صفحة واحدة"))
        assertTrue(runEventGroupLabel(group(RunEventKind.BROWSE, 2), true).contains("2 صفحات"))
        assertTrue(runEventGroupLabel(group(RunEventKind.TASK, 1), true).contains("مهمة واحدة"))
        assertTrue(runEventGroupLabel(group(RunEventKind.TASK, 2), true).contains("2 مهام"))

        val summary = runEventSummaryText(tools = 1, pages = 1, other = 2, arabic = true)
        assertTrue(summary.contains("أداة واحدة"))
        assertTrue(summary.contains("صفحة واحدة"))
        assertTrue(summary.contains("2 خطوات إضافية"))
    }

    @Test
    fun sameIdMergeKeepsRequestAndResponseMetadata() {
        val running = RunEvent(
            id = "tool-1",
            kind = RunEventKind.FILE,
            title = "Workspace file",
            status = RunEventStatus.RUNNING,
            request = "path=/tmp/portfolio.png",
            timestampMs = 1L,
        )
        val finished = running.copy(
            status = RunEventStatus.OK,
            output = "FILE: /tmp/portfolio.png",
            timestampMs = 2L,
        )
        val merged = normalizeRunEvents(listOf(running, finished)).single()

        assertEquals("path=/tmp/portfolio.png", merged.request)
        assertEquals("FILE: /tmp/portfolio.png", merged.output)
        assertEquals("/tmp/portfolio.png", runEventLocalImagePath(merged))
    }

    @Test
    fun unavailableMcpRowNamesTheConnector() {
        val event = RunEvent(
            id = "2-mcp__notion__search",
            kind = RunEventKind.MCP,
            title = "MCP connector",
            status = RunEventStatus.FAILED,
            output = "ERROR: connector unavailable",
            timestampMs = 1L,
        )
        assertTrue(runEventMcpUnavailable(event))
        assertEquals("notion", runEventConnectorName(event))
    }

    private fun group(kind: RunEventKind, count: Int): RunEventGroup = RunEventGroup(
        kind = kind,
        events = List(count) { index ->
            RunEvent(
                id = "$kind-$index",
                kind = kind,
                title = kind.name,
                status = RunEventStatus.OK,
                output = "output",
                timestampMs = index.toLong(),
            )
        },
    )
}
