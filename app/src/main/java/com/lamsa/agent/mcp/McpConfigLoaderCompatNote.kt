package com.lamsa.agent.mcp

/**
 * Compatibility wrapper delegating to [com.lamsa.agent.mcp.McpConfigLoader].
 *
 * Retained in `com.lamsa.agent.integrations` until all legacy callers are migrated.
 */
@Deprecated(
    message = "Use com.lamsa.agent.mcp.McpConfigLoader as the canonical MCP config loader.",
    replaceWith = ReplaceWith("McpConfigLoader", "com.lamsa.agent.mcp.McpConfigLoader"),
)
object McpConfigLoaderCompatStub // unused placeholder; see integrations/McpConfigLoader.kt
