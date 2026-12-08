package com.lamsa.agent.control

interface ShizukuCommandExecutor {
    fun isAvailable(): Boolean
    fun unavailableReason(): String = "Shizuku is not running or permission has not been granted."
    /** Called only after an explicit user-triggered Shizuku command, never by passive status checks. */
    fun requestPermissionIfNeeded(): Boolean = false
    fun exec(command: String): Result<String>
}

/**
 * Optional Shizuku power backend (no Root, no Termux) gated behind user opt-in and a safe command prefix allowlist.
 */
class ShizukuBackend(
    private val executor: ShizukuCommandExecutor?,
    private val enabledProvider: () -> Boolean = { false },
) {
    fun isReady(): Boolean = enabledProvider() && (executor?.isAvailable() == true)

    /**
     * L5 auto-recovery: diagnose a not-ready Shizuku backend and attempt one recovery round
     * (permission request). Returns a human-readable outcome the agent can act on.
     */
    fun recover(): String {
        if (!enabledProvider()) {
            return "Shizuku is disabled in Lamsa Settings; enable the Shizuku power capability and start the Shizuku app, then retry."
        }
        val exec = executor ?: return "Shizuku service is not bound; start the Shizuku app and reopen Lamsa."
        if (exec.isAvailable()) return "Shizuku is ready."
        val requested = runCatching { exec.requestPermissionIfNeeded() }.getOrDefault(false)
        return if (requested) {
            "Shizuku permission request sent; approve Lamsa in the Shizuku dialog, then retry the command."
        } else {
            exec.unavailableReason()
        }
    }

    fun runAllowedCommand(command: String): Result<String> {
        if (!enabledProvider()) {
            return Result.failure(IllegalStateException("Shizuku power layer is disabled in Lamsa Settings."))
        }
        val exec = executor ?: return Result.failure(IllegalStateException("Shizuku service is not bound."))
        val trimmed = command.trim()
        if (!isAllowedCommand(trimmed)) {
            return Result.failure(IllegalArgumentException("Command blocked by Shizuku allowlist: $trimmed"))
        }
        if (!exec.isAvailable()) {
            if (exec.requestPermissionIfNeeded()) {
                return Result.failure(IllegalStateException("Shizuku permission request sent. Approve Lamsa in the Shizuku dialog, then retry the command."))
            }
            return Result.failure(IllegalStateException(exec.unavailableReason()))
        }
        return exec.exec(trimmed)
    }

    companion object {
        private val ALLOWED_EXACT = setOf("id", "whoami", "pwd")
        private val ALLOWED_PREFIXES = listOf(
            "input tap ",
            "input swipe ",
            "input keyevent ",
            "dumpsys ",
            "pm list ",
            "pm path ",
            "pm disable-user ",
            "pm enable ",
            "settings get ",
            "settings put ",
            "ls ",
            "find ",
            "du ",
            "stat ",
            "head ",
            "tail ",
            "cat ",
            "grep ",
            "wc ",
        )

        fun isAllowedCommand(cmd: String): Boolean {
            if (cmd.contains(";") || cmd.contains("&&") || cmd.contains("||") || cmd.contains("|") || cmd.contains("`") || cmd.contains("$(")) {
                return false
            }
            return cmd in ALLOWED_EXACT || ALLOWED_PREFIXES.any { cmd.startsWith(it) }
        }
    }
}

/**
 * Automatic controller selector: uses Shizuku when enabled & bound, otherwise falls back cleanly to Accessibility.
 */
class HybridDeviceController(
    private val shizuku: ShizukuBackend,
    private val accessibilityTap: (Int, Int) -> Result<String>,
) {
    fun tap(x: Int, y: Int): Result<String> {
        if (shizuku.isReady()) {
            val res = shizuku.runAllowedCommand("input tap $x $y")
            if (res.isSuccess) return res
        }
        return accessibilityTap(x, y)
    }
}
