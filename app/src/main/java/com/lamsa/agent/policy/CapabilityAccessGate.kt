package com.lamsa.agent.policy

import com.lamsa.agent.model.ToolSpec

/**
 * Extended sovereign capabilities beyond the original 10 [ToolCapability] entries.
 * All switches remain strictly deny-by-default unless explicitly enabled by the user.
 */
enum class ExtendedCapability(val preferenceKey: String) {
    WEATHER_OPEN_METEO("weather_open_meteo"),
    MEDIA_DOWNLOAD("media_download"),
    GOOGLE_DRIVE_MCP("google_drive_mcp"),
    DOCUMENT_FORMATS("document_formats"),
    AUTO_SYNC("auto_sync"),
    NETWORK_VPN("network_vpn"),
    TELEGRAM_STORAGE("telegram_storage"),
    TELEGRAM_AUTO_SYNC("telegram_auto_sync"),
}

sealed interface CapabilityGateResult {
    data object Allowed : CapabilityGateResult
    data class Denied(val capabilityKey: String, val reason: String) : CapabilityGateResult
}

/**
 * Deterministic, deny-by-default capability access gate.
 * Holds the live user-authorized capability toggles from SettingsStore (never modifiable by the LLM).
 */
class CapabilityAccessGate(
    private val coreEnabledProvider: (ToolCapability) -> Boolean = { false },
    private val extendedEnabledProvider: (ExtendedCapability) -> Boolean = { false },
) {
    fun isEnabled(capability: ToolCapability): Boolean = coreEnabledProvider(capability)

    fun isEnabled(capability: ExtendedCapability): Boolean = extendedEnabledProvider(capability)

    fun isExtendedEnabled(capability: ExtendedCapability): Boolean = isEnabled(capability)

    fun denialMessage(capability: ToolCapability): String =
        "BLOCKED: [BLOCKED_DISABLED] Capability '${capability.preferenceKey}' is disabled in Lamsa Settings (deny-by-default)."

    fun denialMessage(capability: ExtendedCapability): String =
        "BLOCKED: [BLOCKED_DISABLED] Capability '${capability.preferenceKey}' is disabled in Lamsa Settings (deny-by-default)."

    fun check(capability: ToolCapability): CapabilityGateResult =
        if (isEnabled(capability)) {
            CapabilityGateResult.Allowed
        } else {
            CapabilityGateResult.Denied(
                capabilityKey = capability.preferenceKey,
                reason = denialMessage(capability),
            )
        }

    fun check(capability: ExtendedCapability): CapabilityGateResult =
        if (isEnabled(capability)) {
            CapabilityGateResult.Allowed
        } else {
            CapabilityGateResult.Denied(
                capabilityKey = capability.preferenceKey,
                reason = denialMessage(capability),
            )
        }

    companion object {
        fun fromSets(
            enabledCore: Set<ToolCapability> = emptySet(),
            enabledExtended: Set<ExtendedCapability> = emptySet(),
        ): CapabilityAccessGate = CapabilityAccessGate(
            coreEnabledProvider = { it in enabledCore },
            extendedEnabledProvider = { it in enabledExtended },
        )

        /** Default deny-all gate used when no explicit user grants are supplied. */
        val DENY_ALL: CapabilityAccessGate = fromSets()

        /** Explicit manual user UI action gate (never granted automatically to the LLM). */
        fun allowAllForManualUserAction(): CapabilityAccessGate = CapabilityAccessGate(
            coreEnabledProvider = { true },
            extendedEnabledProvider = { true },
        )
    }
}

/**
 * Zero-Placebo enforcer connecting [CapabilityAccessGate] directly to LLM tool visibility (`specs`)
 * and runtime dispatch inside both `ToolExecutor` and `SovereignLoop` / `SovereignToolKitExecutor`.
 *
 * Turning off any toggle in Settings:
 * 1. Removes the governed tool(s) from the ToolSpec list offered to the model.
 * 2. Actively refuses execution with a clear `BLOCKED: [BLOCKED_DISABLED]` message if the model attempts to call it anyway.
 */
class ZeroPlaceboCapabilityEnforcer(
    val gate: CapabilityAccessGate,
) {
    fun requiredCoreCapability(toolName: String): ToolCapability? = CORE_TOOL_MAP[toolName.trim().lowercase()]

    fun requiredExtendedCapability(toolName: String): ExtendedCapability? = EXTENDED_TOOL_MAP[toolName.trim().lowercase()]

    fun isToolAllowed(toolName: String): Boolean = checkTool(toolName) is CapabilityGateResult.Allowed

    fun checkTool(toolName: String): CapabilityGateResult {
        val normalized = toolName.trim().lowercase()
        CORE_TOOL_MAP[normalized]?.let { cap ->
            val res = gate.check(cap)
            if (res is CapabilityGateResult.Denied) return res
        }
        EXTENDED_TOOL_MAP[normalized]?.let { cap ->
            val res = gate.check(cap)
            if (res is CapabilityGateResult.Denied) return res
        }
        return CapabilityGateResult.Allowed
    }

    /** Removes every tool whose capability toggle is currently OFF so the model never sees placebo tools. */
    fun filterSpecs(specs: List<ToolSpec>): List<ToolSpec> =
        specs.filter { isToolAllowed(it.name) }

    companion object {
        private val CORE_TOOL_MAP: Map<String, ToolCapability> = mapOf(
            // 3. File Workbench (FileWorkbenchExtensions / FileWorkbenchToolModule)
            "file_workbench_extract" to ToolCapability.FILE_WORKBENCH,
            "file_workbench_regex_search" to ToolCapability.FILE_WORKBENCH,
            "file_workbench_duplicates" to ToolCapability.FILE_WORKBENCH,
            "file_workbench_batch" to ToolCapability.FILE_WORKBENCH,
            "file_workbench_inspect" to ToolCapability.FILE_WORKBENCH,
            "zip_extract" to ToolCapability.FILE_WORKBENCH,
            "inspect_archive" to ToolCapability.FILE_WORKBENCH,
            "find_media_files" to ToolCapability.FILE_WORKBENCH,
            "resolve_restricted_path" to ToolCapability.FILE_WORKBENCH,
            "open_local_file" to ToolCapability.FILE_WORKBENCH,
            // 4. Notification Brain (NotificationBrainTool)
            "notification_brain_summary" to ToolCapability.NOTIFICATION_BRAIN,
            "notification_direct_reply" to ToolCapability.NOTIFICATION_BRAIN,
            "notification_brain_list" to ToolCapability.NOTIFICATION_BRAIN,
            "notification_brain_reply" to ToolCapability.NOTIFICATION_BRAIN,
            "notification_brain_summarize" to ToolCapability.NOTIFICATION_BRAIN,
            // 5. Clipboard Memory (ClipboardMemoryTool)
            "clipboard_read" to ToolCapability.CLIPBOARD_MEMORY,
            "clipboard_write" to ToolCapability.CLIPBOARD_MEMORY,
            "clipboard_history" to ToolCapability.CLIPBOARD_MEMORY,
            // 6. Direct Intents (DirectIntentTool)
            "direct_intent_action" to ToolCapability.DIRECT_INTENT,
            "direct_intent_open" to ToolCapability.DIRECT_INTENT,
            "direct_intent_launch" to ToolCapability.DIRECT_INTENT,
            "phone_control" to ToolCapability.DIRECT_INTENT,
            // 7. Routine Engine (RoutineEngineTool)
            "activate_profile" to ToolCapability.ROUTINE_ENGINE,
            "parse_automation_rule" to ToolCapability.ROUTINE_ENGINE,
            "routine_engine_run" to ToolCapability.ROUTINE_ENGINE,
            "routine_engine_schedule" to ToolCapability.ROUTINE_ENGINE,
            // 8. Device & Live Context (DeviceAndContextTool)
            "device_context_control" to ToolCapability.DEVICE_CONTEXT,
            "device_context_snapshot" to ToolCapability.DEVICE_CONTEXT,
            "device_battery_network" to ToolCapability.DEVICE_CONTEXT,
            "summarize_device_context" to ToolCapability.DEVICE_CONTEXT,
            // 9. Floating Vision
            "floating_vision_capture" to ToolCapability.FLOATING_VISION,
            "floating_vision_ground" to ToolCapability.FLOATING_VISION,
            "analyze_game" to ToolCapability.FLOATING_VISION,
            // 10. Shizuku Power (ShizukuPowerTool)
            "shizuku_exec" to ToolCapability.SHIZUKU_POWER,
            "shizuku_shell" to ToolCapability.SHIZUKU_POWER,
        )

        private val EXTENDED_TOOL_MAP: Map<String, ExtendedCapability> = mapOf(
            "get_weather" to ExtendedCapability.WEATHER_OPEN_METEO,
            "open_meteo_weather" to ExtendedCapability.WEATHER_OPEN_METEO,
            "download_media" to ExtendedCapability.MEDIA_DOWNLOAD,
            "download_url" to ExtendedCapability.MEDIA_DOWNLOAD,
            "gdrive_list_files" to ExtendedCapability.GOOGLE_DRIVE_MCP,
            "gdrive_create_folder" to ExtendedCapability.GOOGLE_DRIVE_MCP,
            "gdrive_read_file" to ExtendedCapability.GOOGLE_DRIVE_MCP,
            "gdrive_write_file" to ExtendedCapability.GOOGLE_DRIVE_MCP,
            "read_document" to ExtendedCapability.DOCUMENT_FORMATS,
            "create_document" to ExtendedCapability.DOCUMENT_FORMATS,
            "telegram_vault_status" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_list_files" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_delete_file" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_store_file" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_download_file" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_backup_app" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_restore_app" to ExtendedCapability.TELEGRAM_STORAGE,
            "telegram_sync_now" to ExtendedCapability.TELEGRAM_STORAGE,
        )

        fun governedToolNames(): Set<String> = CORE_TOOL_MAP.keys + EXTENDED_TOOL_MAP.keys
    }
}
