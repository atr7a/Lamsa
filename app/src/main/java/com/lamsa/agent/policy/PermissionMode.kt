package com.lamsa.agent.policy

/**
 * WP-3 run permission modes, including the medium GUIDED default.
 * - [ASK_ALWAYS]: every confirmation card asks (the classic behavior).
 * - [GUIDED]: project edits skip cards; deletes, sends, payments and security changes still ask (medium).
 * - [ALLOW_THIS_TASK]: file changes, local deletes and non-destructive terminal commands skip their cards
 *   for this run only; the choice dies with the process.
 * - [ALLOW_ALWAYS]: the same skips every run (Power User).
 * MONEY, SECURITY and SEND keep asking in every mode: money moves, secrets and messages stay explicit.
 */
enum class PermissionMode {
    ASK_ALWAYS,
    GUIDED,
    ALLOW_THIS_TASK,
    ALLOW_ALWAYS,
}

/**
 * In-memory per-process holder of the user's chosen [PermissionMode]. A run reads it at each confirmation,
 * so a change in Settings or the composer takes effect immediately, and nothing persists per action.
 */
class SessionPermissionCache(initial: PermissionMode = PermissionMode.ASK_ALWAYS) {
    @Volatile var mode: PermissionMode = initial
}

/** Whether [category]'s card is skipped under [mode] (see [PermissionMode]). */
fun allowedByPermissionMode(mode: PermissionMode, category: com.lamsa.agent.risk.RiskCategory): Boolean =
    when (mode) {
        PermissionMode.ASK_ALWAYS -> false
        PermissionMode.GUIDED -> category == com.lamsa.agent.risk.RiskCategory.CHANGE
        PermissionMode.ALLOW_THIS_TASK, PermissionMode.ALLOW_ALWAYS ->
            category == com.lamsa.agent.risk.RiskCategory.CHANGE || category == com.lamsa.agent.risk.RiskCategory.DELETE
    }
