package com.lamsa.agent.integrations

import com.lamsa.agent.mcp.McpConfigLoader as CanonicalMcpConfigLoader

/**
 * Deprecated compatibility wrapper for [CanonicalMcpConfigLoader].
 *
 * Retained until all external/legacy callers finish migrating to `com.lamsa.agent.mcp`.
 */
@Deprecated(
    message = "Use com.lamsa.agent.mcp.McpConfigLoader directly.",
    replaceWith = ReplaceWith("McpConfigLoader", "com.lamsa.agent.mcp.McpConfigLoader"),
)
object McpConfigLoader {
    typealias McpServerConfig = CanonicalMcpConfigLoader.McpServerConfig

    fun parseMcpJson(rawJson: String): List<McpServerConfig> =
        CanonicalMcpConfigLoader.parseMcpJson(rawJson)
}
