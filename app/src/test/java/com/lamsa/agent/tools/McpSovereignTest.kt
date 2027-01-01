package com.lamsa.agent.tools

import com.lamsa.agent.core.ConnectorTools
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class McpSovereignTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun sovereignDispatcherCallsRegisteredMcpTool() = runBlocking {
        val connector = object : ConnectorTools {
            override val specs = listOf(ToolSpec("mcp__github__search", "Search repositories", JsonObject(emptyMap())))
            override fun handles(name: String): Boolean = name == "mcp__github__search"
            override suspend fun call(name: String, args: JsonObject, gate: UserGate): ToolResult =
                ToolResult("OK: repository result", null, null, null)
        }
        val executor = SovereignToolKitExecutor(temp.newFolder("mcp"))
        executor.setConnectorTools(connector)

        val result = executor.execute(SovereignToolCall("mcp__github__search"))

        assertTrue(result.success)
        assertEquals("OK: repository result", result.output)
    }

    @Test
    fun planAllowsReadOnlyLspMcpButNotMutation() {
        assertTrue(ToolExecutor.planAllows("mcp__lsp__textDocument_diagnostics"))
        assertTrue(ToolExecutor.planAllows("mcp__lsp__textDocument_definition"))
        assertTrue(!ToolExecutor.planAllows("mcp__lsp__textDocument_write"))
    }
}
