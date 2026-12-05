package com.lamsa.agent.integrations

import org.json.JSONObject

/**
 * Standard `mcp.json` configuration loader supporting GitHub, Supabase, Playwright,
 * and Filesystem MCP servers with transport detection (http/sse/stdio).
 */
object McpConfigLoader {

    data class McpServerConfig(
        val name: String,
        val transport: String,
        val endpointOrCommand: String,
        val args: List<String>,
        val enabled: Boolean = true,
    )

    fun parseMcpJson(rawJson: String): List<McpServerConfig> {
        val root = JSONObject(rawJson)
        val servers = root.optJSONObject("mcpServers") ?: return emptyList()
        val results = mutableListOf<McpServerConfig>()
        val keys = servers.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val entry = servers.optJSONObject(name) ?: continue
            val url = entry.optString("url", "")
            val command = entry.optString("command", "")
            val transport = when {
                url.isNotBlank() && url.contains("sse", ignoreCase = true) -> "sse"
                url.isNotBlank() -> "http"
                else -> "stdio"
            }
            val argsJson = entry.optJSONArray("args")
            val args = buildList {
                if (argsJson != null) {
                    for (i in 0 until argsJson.length()) {
                        add(argsJson.optString(i))
                    }
                }
            }
            results.add(
                McpServerConfig(
                    name = name,
                    transport = transport,
                    endpointOrCommand = if (url.isNotBlank()) url else command,
                    args = args,
                    enabled = !entry.optBoolean("disabled", false),
                ),
            )
        }
        return results.sortedBy { it.name }
    }
}
