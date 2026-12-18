package com.lamsa.agent.integrations

import org.json.JSONArray
import org.json.JSONObject

/**
 * Legacy lightweight JSON-RPC 2.0 Model Context Protocol (MCP) client protocol codec.
 *
 * Retained temporarily for compatibility; use [com.lamsa.agent.mcp.McpClient] and
 * [com.lamsa.agent.mcp.McpResultEnvelope] for all production MCP calls.
 */
@Deprecated(
    message = "Use com.lamsa.agent.mcp.McpClient and com.lamsa.agent.mcp.McpResultEnvelope.",
    replaceWith = ReplaceWith("McpClient", "com.lamsa.agent.mcp.McpClient"),
)
class McpClient(private val transport: (requestJson: String) -> String) {
    private var nextId = 1

    data class McpToolDescriptor(
        val name: String,
        val description: String,
    )

    data class McpCallResult(
        val isError: Boolean,
        val contentText: String,
    )

    fun listTools(): List<McpToolDescriptor> {
        val req = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", nextId++)
            .put("method", "tools/list")
            .put("params", JSONObject())
        val resp = JSONObject(transport(req.toString()))
        val toolsArray = resp.optJSONObject("result")?.optJSONArray("tools") ?: JSONArray()
        return buildList {
            for (i in 0 until toolsArray.length()) {
                val obj = toolsArray.optJSONObject(i) ?: continue
                add(
                    McpToolDescriptor(
                        name = obj.optString("name"),
                        description = obj.optString("description"),
                    ),
                )
            }
        }
    }

    fun callTool(name: String, arguments: Map<String, Any?> = emptyMap()): McpCallResult {
        val argsJson = JSONObject()
        arguments.forEach { (k, v) -> argsJson.put(k, v) }
        val req = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", nextId++)
            .put("method", "tools/call")
            .put(
                "params",
                JSONObject()
                    .put("name", name)
                    .put("arguments", argsJson),
            )
        val resp = JSONObject(transport(req.toString()))
        if (resp.has("error")) {
            val msg = resp.optJSONObject("error")?.optString("message") ?: "MCP error"
            return McpCallResult(isError = true, contentText = msg)
        }
        val result = resp.optJSONObject("result") ?: JSONObject()
        val isError = result.optBoolean("isError", false)
        val contentArr = result.optJSONArray("content") ?: JSONArray()
        val text = buildString {
            for (i in 0 until contentArr.length()) {
                val part = contentArr.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") {
                    if (isNotEmpty()) append("\n")
                    append(part.optString("text"))
                }
            }
        }
        return McpCallResult(isError = isError, contentText = text)
    }
}
