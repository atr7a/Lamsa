package com.lamsa.agent.core

import com.lamsa.agent.app.TurnIntent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryIntentTest {
    @Test
    fun searchIntentExcludesMutationAndPhoneTools() {
        assertTrue(ToolRegistry.allows(TurnIntent.SEARCH, "websearch"))
        assertTrue(ToolRegistry.allows(TurnIntent.SEARCH, "webfetch"))
        assertFalse(ToolRegistry.allows(TurnIntent.SEARCH, "workspace_write"))
        assertFalse(ToolRegistry.allows(TurnIntent.SEARCH, "tap"))
    }

    @Test
    fun buildAndPhoneIntentsHaveSeparateToolSets() {
        assertTrue(ToolRegistry.allows(TurnIntent.BUILD, "workspace_read"))
        assertTrue(ToolRegistry.allows(TurnIntent.BUILD, "workspace_write"))
        assertTrue(ToolRegistry.allows(TurnIntent.BUILD, "download_url"))
        assertFalse(ToolRegistry.allows(TurnIntent.BUILD, "webfetch"))
        assertTrue(ToolRegistry.allows(TurnIntent.PHONE, "get_screen"))
        assertTrue(ToolRegistry.allows(TurnIntent.PHONE, "tap"))
        assertFalse(ToolRegistry.allows(TurnIntent.PHONE, "workspace_write"))
    }
}
