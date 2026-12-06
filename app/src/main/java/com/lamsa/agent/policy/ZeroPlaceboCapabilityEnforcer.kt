package com.lamsa.agent.policy

/**
 * Zero-Placebo Capability Enforcer:
 * Maps every one of the 10 Settings [ToolCapability] switches directly to active agent tools.
 * When a switch is OFF in SettingsStore, the tool is hidden from the model tool list AND
 * hard-blocked at execution time with [PolicyDecision.BLOCKED_DISABLED].
 */
object ZeroPlaceboCapabilityEnforcer {

    private val toolToCapability: Map<String, ToolCapability> = mapOf(
        "lan_http" to ToolCapability.LAN_HTTP,
        "wifi_scan" to ToolCapability.WIFI_SCANNER,
        "read_file" to ToolCapability.FILE_WORKBENCH,
        "edit_file" to ToolCapability.FILE_WORKBENCH,
        "search_workspace" to ToolCapability.FILE_WORKBENCH,
        "list_workspace_files" to ToolCapability.FILE_WORKBENCH,
        "zip_extract" to ToolCapability.FILE_WORKBENCH,
        "notification_reply" to ToolCapability.NOTIFICATION_BRAIN,
        "notification_digest" to ToolCapability.NOTIFICATION_BRAIN,
        "clipboard_read" to ToolCapability.CLIPBOARD_MEMORY,
        "clipboard_write" to ToolCapability.CLIPBOARD_MEMORY,
        "direct_intent" to ToolCapability.DIRECT_INTENT,
        "phone_control" to ToolCapability.DIRECT_INTENT,
        "make_routine" to ToolCapability.ROUTINE_ENGINE,
        "device_status" to ToolCapability.DEVICE_CONTEXT,
        "summarize_device_context" to ToolCapability.DEVICE_CONTEXT,
        "analyze_game" to ToolCapability.FLOATING_VISION,
        "get_screen" to ToolCapability.FLOATING_VISION,
        "shizuku_exec" to ToolCapability.SHIZUKU_POWER,
        "run_command" to ToolCapability.SHIZUKU_POWER,
    )

    fun capabilityFor(toolName: String): ToolCapability? =
        toolToCapability[toolName.trim().lowercase()]

    fun filterEnabledTools(
        allToolNames: List<String>,
        enabledCapabilities: Set<ToolCapability>,
    ): List<String> = allToolNames.filter { name ->
        val cap = capabilityFor(name)
        cap == null || cap in enabledCapabilities
    }

    fun guardExecution(
        toolName: String,
        level: AutonomyLevel,
        enabledCapabilities: Set<ToolCapability>,
        platformPermissionGranted: Boolean = true,
        risk: OperationRisk = OperationRisk.READ_ONLY,
    ): PolicyDecision {
        val cap = capabilityFor(toolName)
        val isEnabled = cap == null || cap in enabledCapabilities
        return UserAutonomyPolicy.evaluate(
            level = level,
            capabilityEnabled = isEnabled,
            platformPermissionGranted = platformPermissionGranted,
            risk = risk,
        )
    }
}
