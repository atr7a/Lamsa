package com.lamsa.agent.mcp

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-5 acceptance: a real local `stdio` MCP server runs on-device behind a loopback-only HTTP bridge and
 * answers the same [McpClient] the remote servers use; `mcp.json` imports parse both remote and local entries.
 */
class StdioMcpBridgeTest {
    private val fakeServer = listOf(
        "/bin/sh",
        "-c",
        """
        while IFS= read -r line; do
          id=${'$'}(printf '%s' "${'$'}line" | sed -n 's/.*"id":\([0-9][0-9]*\).*/\1/p')
          case "${'$'}line" in
            *notifications/*) : ;;
            *initialize*) printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"t","version":"1"}}}\n' "${'$'}id" ;;
            *tools/list*) printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"echo","description":"Echoes the text back","inputSchema":{"type":"object"},"annotations":{"readOnlyHint":true}}]}}\n' "${'$'}id" ;;
            *tools/call*) printf '{"jsonrpc":"2.0","id":%s,"result":{"content":[{"type":"text","text":"hello from local mcp"}],"isError":false}}\n' "${'$'}id" ;;
          esac
        done
        """.trimIndent(),
    )

    @Test fun stdioProcessSpeaksJsonRpcAndListsTools() {
        val proc = StdioMcpProcess(fakeServer)
        proc.start()
        try {
            proc.initialize()
            val tools = proc.listTools()
            assertEquals(listOf("echo"), tools.map { it.name })
            assertEquals("Echoes the text back", tools.first().description)
        } finally {
            proc.close()
        }
    }

    @Test fun bridgeExposesTheLocalServerToMcpClientOverLoopbackHttp() = runTest {
        val bridge = LocalMcpHttpBridge(fakeServer)
        bridge.start()
        try {
            assertTrue(bridge.url.startsWith("http://127.0.0.1:"))
            val client = McpClient(OkHttpClient(), bridge.url)
            val tools = client.listTools()
            assertEquals(listOf("echo"), tools.map { it.name })
            // Safety annotations must survive the stdio -> HTTP bridge -> MCP client round trip.
            assertEquals(true, tools.single().readOnly)
            val call = client.callTool("echo", buildJsonObject { put("text", "hi") })
            assertEquals("hello from local mcp", call.text)
            assertEquals(false, call.isError)
            client.close()
        } finally {
            bridge.stop()
        }
    }

    @Test fun stdioServerDiesWithItsBridge() {
        val proc = StdioMcpProcess(fakeServer)
        proc.start()
        assertTrue(proc.isAlive)
        proc.close()
        Thread.sleep(50)
        assertTrue(!proc.isAlive)
    }

    @Test fun mcpJsonParsesRemoteLocalEnvAndDisabledEntries() {
        val raw = """
            {
              "mcpServers": {
                "notion": { "url": "https://mcp.notion.com/mcp" },
                "files": { "command": "npx", "args": ["-y", "@modelcontextprotocol/server-filesystem", "/data"],
                           "env": { "HOME": "/data" } },
                "legacy": { "command": "old-server", "disabled": true }
              }
            }
        """.trimIndent()
        val configs = McpConfigLoader.parseMcpJson(raw)
        assertEquals(listOf("files", "legacy", "notion"), configs.map { it.name })
        val files = configs.first { it.name == "files" }
        assertTrue(files.isLocalStdio)
        assertEquals("npx", files.endpointOrCommand)
        assertEquals(listOf("-y", "@modelcontextprotocol/server-filesystem", "/data"), files.args)
        assertEquals(mapOf("HOME" to "/data"), files.env)
        assertEquals("http", configs.first { it.name == "notion" }.transport)
        assertEquals(false, configs.first { it.name == "legacy" }.enabled)
    }
}
