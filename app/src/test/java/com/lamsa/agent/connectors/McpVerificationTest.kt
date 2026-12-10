package com.lamsa.agent.connectors

import com.lamsa.agent.mcp.LocalMcpHttpBridge
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Directive §7 acceptance: a server is not "connected" on discovery alone — one real read-only
 * `tools/call` must succeed first, and every other outcome is reported honestly.
 */
class McpVerificationTest {

    private fun fakeServer(toolCallText: String, isError: Boolean = false): List<String> {
        val script = """
        while IFS= read -r line; do
  id=${'$'}(printf '%s' "${'$'}line" | sed -n 's/.*"id":\([0-9][0-9]*\).*/\1/p')
  case "${'$'}line" in
    *notifications/*) : ;;
    *initialize*) printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"t","version":"1"}}}\n' "${'$'}id" ;;
            *tools/list*) printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"echo","description":"Echoes the text back","inputSchema":{"type":"object"}},{"name":"get_status","description":"Returns the server status","inputSchema":{"type":"object"},"annotations":{"readOnlyHint":true}}]}}\n' "${'$'}id" ;;
            *tools/call*) printf '{"jsonrpc":"2.0","id":%s,"result":{"content":[{"type":"text","text":"@@TEXT@@"}],"isError":@@ISERR@@}}\n' "${'$'}id" ;;
  esac
done
        """.trimIndent()
        return listOf("/bin/sh", "-c", script)
            .map { it.replace("@@TEXT@@", toolCallText).replace("@@ISERR@@", isError.toString()) }
    }

    private fun connectors() = Connectors(
        OkHttpClient(),
        ConnectorStore(read = { null }, write = { _, _ -> }),
        log = {},
    )

    private suspend fun Connectors.add(bridge: LocalMcpHttpBridge): String {
        val (server, count) = addServer(bridge.url, null)
        assertTrue(count >= 0)
        return server.id
    }

    @Test fun verifiedStateRequiresASuccessfulReadOnlyTestCall() = runBlocking {
        val bridge = LocalMcpHttpBridge(
            fakeServer("status: ok"),
        )
        bridge.start()
        try {
            val c = connectors()
            val id = c.add(bridge)
            val v = c.verifyServer(id)
            assertEquals(McpVerificationState.VERIFIED_WITH_TEST_CALL, v.state)
            assertEquals(2, v.discoveredTools)
            assertEquals("get_status", v.testCallTool)
            assertTrue(v.detail!!.contains("status: ok"))
        } finally {
            bridge.stop()
        }
    }

    @Test fun failingTestCallIsReportedAsDiscoveredOnlyNotVerified() = runBlocking {
        val bridge = LocalMcpHttpBridge(
            fakeServer("boom", isError = true),
        )
        bridge.start()
        try {
            val c = connectors()
            val id = c.add(bridge)
            val v = c.verifyServer(id)
            assertEquals(McpVerificationState.DISCOVERED_ONLY, v.state)
            assertEquals(2, v.discoveredTools)
            assertEquals("get_status", v.testCallTool)
            assertTrue(v.detail!!.contains("boom"))
        } finally {
            bridge.stop()
        }
    }

    @Test fun stoppedServerFailsVerification() = runBlocking {
        val bridge = LocalMcpHttpBridge(
            fakeServer("ok"),
        )
        bridge.start()
        val c = connectors()
        val id = c.add(bridge)
        bridge.stop()
        val v = c.verifyServer(id)
        assertEquals(McpVerificationState.FAILED, v.state)
        assertEquals(0, v.discoveredTools)
        assertNull(v.testCallTool)
    }
}
