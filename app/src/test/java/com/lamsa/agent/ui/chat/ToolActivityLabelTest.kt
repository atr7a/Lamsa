package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ToolActivityLabelTest {
    @Test
    fun `workspace and terminal tool identifiers become understandable labels`() {
        val label = toolActivityLabel("workspace_create_project")
        assertEquals("Create project", label)
        assertFalse(label.contains("workspace_"))
        assertEquals("Run terminal command", toolActivityLabel("terminal_run"))
    }

    @Test
    fun `mcp provider prefixes are not exposed as tool names`() {
        assertEquals("Search the web", toolActivityLabel("mcp__search__web_search"))
    }
}
