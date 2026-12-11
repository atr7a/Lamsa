package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.chat.StepLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stage-3 remainder: domain pane classification over the real tool stream. */
class LiveDomainsTest {

    private fun badge(
        toolName: String,
        source: String = "Lamsa",
        status: ToolBadgeStatus = ToolBadgeStatus.SUCCEEDED,
        ts: Long = 0L,
    ) = LiveToolBadgeEvent(
        id = "$toolName-$ts",
        toolName = toolName,
        source = source,
        status = status,
        timestampMs = ts,
    )

    @Test
    fun `terminal pane takes the terminal and coding runtime tools`() {
        assertEquals(LiveDomain.TERMINAL, LiveDomains.classify("terminal_run", "Lamsa"))
        assertEquals(LiveDomain.TERMINAL, LiveDomains.classify("shizuku_exec", "Lamsa"))
        assertEquals(LiveDomain.TERMINAL, LiveDomains.classify("git_commit", "Lamsa"))
        assertEquals(LiveDomain.TERMINAL, LiveDomains.classify("workspace_create_project", "Lamsa"))
        assertEquals(LiveDomain.TERMINAL, LiveDomains.classify("artifact_build_zip", "Lamsa"))
    }

    @Test
    fun `browser pane takes web search and web fetch only`() {
        assertEquals(LiveDomain.WEB, LiveDomains.classify("web_search", "Lamsa"))
        assertEquals(LiveDomain.WEB, LiveDomains.classify("code_web_fetch_markdown", "Lamsa"))
        assertEquals(LiveDomain.ANDROID, LiveDomains.classify("open_uri", "Lamsa"))
    }

    @Test
    fun `files pane takes the real file tools`() {
        for (name in listOf("file_info", "list_dir", "search_files", "mkdir", "copy_file", "move_files", "rename_file", "trash_files")) {
            assertEquals(name, LiveDomain.FILES, LiveDomains.classify(name, "Lamsa"))
        }
    }

    @Test
    fun `mcp source wins over the name`() {
        assertEquals(LiveDomain.MCP, LiveDomains.classify("terminal_run", "MCP · acme"))
        assertEquals(LiveDomain.MCP, LiveDomains.classify("whatever_tool", "MCP · home"))
    }

    @Test
    fun `android pane covers screen and phone actions and run management goes nowhere`() {
        assertEquals(LiveDomain.ANDROID, LiveDomains.classify("tap", "Lamsa"))
        assertEquals(LiveDomain.ANDROID, LiveDomains.classify("send_sms", "Lamsa"))
        assertEquals(LiveDomain.ANDROID, LiveDomains.classify("set_alarm", "Lamsa"))
        assertNull(LiveDomains.classify("finish", "Lamsa"))
        assertNull(LiveDomains.classify("ask_user", "Lamsa"))
        assertNull(LiveDomains.classify("batch", "Lamsa"))
    }

    @Test
    fun `finalEvents keeps only the last event per call id in time order`() {
        val events = listOf(
            badge("tap", ts = 10L).copy(id = "c1", status = ToolBadgeStatus.RUNNING),
            badge("list_dir", ts = 20L).copy(id = "c2", status = ToolBadgeStatus.RUNNING),
            badge("tap", ts = 30L).copy(id = "c1", status = ToolBadgeStatus.SUCCEEDED),
            badge("list_dir", ts = 40L).copy(id = "c2", status = ToolBadgeStatus.FAILED),
        )
        val finals = LiveDomains.finalEvents(events)
        assertEquals(listOf("tap", "list_dir"), finals.map { it.toolName })
        assertEquals(ToolBadgeStatus.SUCCEEDED, finals[0].status)
        assertEquals(ToolBadgeStatus.FAILED, finals[1].status)
    }

    @Test
    fun `visible panes always include timeline and only show active domains`() {
        val badges = listOf(
            badge("terminal_run").copy(id = "t1", timestampMs = 1L),
            badge("terminal_run").copy(id = "t1", timestampMs = 2L),
            badge("web_search").copy(id = "w1", timestampMs = 3L),
        )
        val panes = LiveDomains.visiblePanes(listOf(StepLog("working")), badges)
        assertEquals(listOf(LiveDomain.TIMELINE, LiveDomain.TERMINAL, LiveDomain.WEB), panes)
        // Only the final (non-running dedup) counts: one terminal event, one web event.
        assertEquals(1, LiveDomains.badgesFor(LiveDomain.TERMINAL, badges).size)
    }

    @Test
    fun `timeline is the only pane when nothing else ran`() {
        val panes = LiveDomains.visiblePanes(listOf(StepLog("reading the screen")), emptyList())
        assertEquals(listOf(LiveDomain.TIMELINE), panes)
    }

    @Test
    fun `blocked and failed statuses are preserved for honest colors`() {
        val badges = listOf(badge("shizuku_exec", status = ToolBadgeStatus.BLOCKED).copy(id = "s1"))
        assertTrue(LiveDomains.badgesFor(LiveDomain.TERMINAL, badges).single().status == ToolBadgeStatus.BLOCKED)
    }
}
