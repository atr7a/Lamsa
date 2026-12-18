package com.lamsa.agent.ui.chat

/**
 * Canonical 5-tab bottom navigation shell for Lamsa (no center 'L' orb).
 */
enum class LamsaBottomTab(
    val id: String,
    val labelAr: String,
    val labelEn: String,
) {
    HOME("home", "الرئيسية", "Home"),
    CHATS("chats", "المحادثات", "Chats"),
    PROJECTS("projects", "المشاريع", "Projects"),
    SKILLS("skills", "المهارات", "Skills"),
    SETTINGS("settings", "الإعدادات", "Settings"),
}

data class CapabilityStatus(
    val toolId: String,
    val displayNameAr: String,
    val displayNameEn: String,
    val isVerifiedLive: Boolean,
)

enum class UnifiedCardStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

data class UnifiedExecutionStep(
    val id: String,
    val label: String,
    val status: UnifiedCardStatus,
    val exitCode: Int? = null,
)

data class UnifiedExecutionSummary(
    val status: UnifiedCardStatus,
    val completedCount: Int,
    val activeCount: Int,
    val totalCount: Int,
)

/**
 * Single source of truth for T4 shell invariants:
 * - 5 traditional bottom tabs without a center floating 'L' orb
 * - Live capability gating (hide unverified tools)
 * - Assistant text sanitization (strip raw `terminal_run {...}` tool-call leakage)
 * - Unified inline execution card state derivation (exitCode drives terminal verdict)
 */
object LamsaShellPolicy {
    const val HAS_CENTER_L_ORB: Boolean = false
    const val MIN_TOUCH_TARGET_DP: Int = 48
    const val MIN_CONTRAST_RATIO: Double = 4.5

    val bottomTabs: List<LamsaBottomTab> = LamsaBottomTab.entries

    private val terminalLeakageRegex = Regex(
        """terminal_run\s*\{[\s\S]*?\}""",
        RegexOption.IGNORE_CASE,
    )

    fun visibleCapabilities(candidates: List<CapabilityStatus>): List<CapabilityStatus> =
        candidates.filter { it.isVerifiedLive }

    fun stripToolCallLeakage(assistantText: String): String =
        terminalLeakageRegex.replace(assistantText, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

    fun resolveStepStatus(exitCode: Int?, cancelled: Boolean = false): UnifiedCardStatus = when {
        cancelled -> UnifiedCardStatus.CANCELLED
        exitCode == null -> UnifiedCardStatus.RUNNING
        exitCode == 0 -> UnifiedCardStatus.SUCCEEDED
        else -> UnifiedCardStatus.FAILED
    }

    fun summarizeExecution(steps: List<UnifiedExecutionStep>): UnifiedExecutionSummary {
        val active = steps.count { it.status == UnifiedCardStatus.RUNNING }
        val completed = steps.count {
            it.status == UnifiedCardStatus.SUCCEEDED ||
                it.status == UnifiedCardStatus.FAILED ||
                it.status == UnifiedCardStatus.CANCELLED
        }
        val overall = when {
            active > 0 -> UnifiedCardStatus.RUNNING
            steps.any { it.status == UnifiedCardStatus.FAILED } -> UnifiedCardStatus.FAILED
            steps.any { it.status == UnifiedCardStatus.CANCELLED } -> UnifiedCardStatus.CANCELLED
            else -> UnifiedCardStatus.SUCCEEDED
        }
        return UnifiedExecutionSummary(
            status = overall,
            completedCount = completed,
            activeCount = active,
            totalCount = steps.size,
        )
    }
}
