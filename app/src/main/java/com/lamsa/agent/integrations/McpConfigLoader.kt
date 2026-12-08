package com.lamsa.agent.integrations

import org.json.JSONObject

/**
 * Standard `mcp.json` configuration loader (the Claude Code / OpenCode format). Supports remote `http`/`sse`
 * servers (a `url`) and local `stdio` servers (a `command` + `args` + `env`, run on-device through the
 * WP-5 stdio bridge in [com.lamsa.agent.mcp.LocalMcpHttpBridge]).
 */
object McpConfigLoader {

    data class McpServerConfig(
        val name: String,
        val transport: String,
        val endpointOrCommand: String,
        val args: List<String>,
        val env: Map<String, String> = emptyMap(),
        val enabled: Boolean = true,
    ) {
        val isLocalStdio: Boolean get() = transport == "stdio"
    }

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
            val envJson = entry.optJSONObject("env")
            val env = buildMap {
                if (envJson != null) {
                    val envKeys = envJson.keys()
                    while (envKeys.hasNext()) {
                        val k = envKeys.next()
                        val v = envJson.optString(k, "")
                        if (k.isNotBlank()) put(k, v)
                    }
                }
            }
            results.add(
                McpServerConfig(
                    name = name,
                    transport = transport,
                    endpointOrCommand = if (url.isNotBlank()) url else command,
                    args = args,
                    env = env,
                    enabled = !entry.optBoolean("disabled", false),
                ),
            )
        }
        return results.sortedBy { it.name }
    }
}
