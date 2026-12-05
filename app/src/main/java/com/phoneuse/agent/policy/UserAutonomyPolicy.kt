package com.phoneuse.agent.policy

/**
 * User-selected autonomy is a convenience policy, never an authority grant.
 * Platform permissions and the app's deterministic Guardian remain mandatory.
 */
enum class AutonomyLevel {
    GUIDED,
    AUTONOMOUS,
    FULL_POWER_USER,
}

/** The ten first-party capability switches exposed in Settings. */
enum class ToolCapability(val preferenceKey: String) {
    LAN_HTTP("lan_http"),
    WIFI_SCANNER("wifi_scanner"),
    FILE_WORKBENCH("file_workbench"),
    NOTIFICATION_BRAIN("notification_brain"),
    CLIPBOARD_MEMORY("clipboard_memory"),
    DIRECT_INTENT("direct_intent"),
    ROUTINE_ENGINE("routine_engine"),
    DEVICE_CONTEXT("device_context"),
    FLOATING_VISION("floating_vision"),
    SHIZUKU_POWER("shizuku_power"),
}

/** A coarse, deterministic classification supplied by app code, never by the model. */
enum class OperationRisk {
    READ_ONLY,
    REVERSIBLE_LOCAL,
    EXTERNAL_SIDE_EFFECT,
    FINANCIAL,
    DESTRUCTIVE,
    SECURITY_SENSITIVE,
    CREDENTIAL_ENTRY,
}

enum class PolicyDecision {
    BLOCKED_DISABLED,
    BLOCKED_PERMISSION,
    ALLOW,
    REQUIRE_CONFIRMATION,
}

object UserAutonomyPolicy {
    private val alwaysConfirm = setOf(
        OperationRisk.EXTERNAL_SIDE_EFFECT,
        OperationRisk.FINANCIAL,
        OperationRisk.DESTRUCTIVE,
        OperationRisk.SECURITY_SENSITIVE,
        OperationRisk.CREDENTIAL_ENTRY,
    )

    fun evaluate(
        level: AutonomyLevel,
        capabilityEnabled: Boolean,
        platformPermissionGranted: Boolean,
        risk: OperationRisk,
    ): PolicyDecision {
        if (!capabilityEnabled) return PolicyDecision.BLOCKED_DISABLED
        if (!platformPermissionGranted) return PolicyDecision.BLOCKED_PERMISSION
        if (risk in alwaysConfirm) return PolicyDecision.REQUIRE_CONFIRMATION
        return when (level) {
            AutonomyLevel.GUIDED ->
                if (risk == OperationRisk.READ_ONLY) PolicyDecision.ALLOW else PolicyDecision.REQUIRE_CONFIRMATION
            AutonomyLevel.AUTONOMOUS -> PolicyDecision.ALLOW
            AutonomyLevel.FULL_POWER_USER -> PolicyDecision.ALLOW
        }
    }
}
