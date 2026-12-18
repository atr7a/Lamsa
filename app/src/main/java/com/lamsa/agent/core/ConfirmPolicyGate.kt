package com.lamsa.agent.core

import com.lamsa.agent.policy.PermissionMode
import com.lamsa.agent.policy.allowedByPermissionMode
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.risk.RiskGuard
import com.lamsa.agent.security.AuditCategory
import com.lamsa.agent.security.AuditLog
import kotlinx.coroutines.CancellationException

/**
 * wallpaper). MONEY, SECURITY and DELETE are the user's own always-confirm scope and always ask here; the one
 * exception is upstream: ToolExecutor lets a DELETE through without reaching the gate when the user's own words
 * asked for it and the AI judge calls it that single recoverable item (see ToolExecutor.deleteSkips).
 */
object ConfirmPolicy {
    val SWITCHABLE: Set<RiskCategory> = setOf(RiskCategory.SEND, RiskCategory.CHANGE)

    /** Whether [category] asks the user, given whether confirmations are required ([confirmSend]). */\n    fun asks(category: RiskCategory, confirmSend: Boolean): Boolean = confirmSend || category !in SWITCHABLE
}

/** One planned step evaluated by [HybridApprovalPolicy]. */
data class PlanApprovalStep(
    val id: String,
    val toolName: String,
    val summary: String,
    val category: RiskCategory? = null,
    val isPrivileged: Boolean = false,
    val isExternalWrite: Boolean = false,
    val isShellMutation: Boolean = false,
    val isReadOnly: Boolean = false,
)

/** Outcome of [ConfirmPolicyGate.confirmBatch]. */
data class BatchApprovalResult(
    val batchApproved: List<String>,
    val individuallyApproved: List<String>,
    val denied: List<String>,
    val cancelled: List<String>,
)

/**
 * Hybrid approval model:
 * - Safe, read-only / non-destructive plan steps may be approved as a batch.
 * - High-risk actions (deletes, external writes/sends, shell mutations, privileged Shizuku ops,
 *   or strong Arabic/English [RiskGuard] matches) **always** require individual explicit approval
 *   and can never be bundled into batch approval.
 */
object HybridApprovalPolicy {
    fun effectiveCategory(step: PlanApprovalStep): RiskCategory? =
        step.category ?: RiskGuard.match(step.summary, packageName = null)?.takeIf { it.strong }?.category

    fun requiresIndividualApproval(step: PlanApprovalStep): Boolean {
        if (step.isPrivileged || step.isExternalWrite || step.isShellMutation) return true
        val cat = effectiveCategory(step)
        if (cat != null) return true
        return !step.isReadOnly
    }

    fun partitionSteps(steps: List<PlanApprovalStep>): Pair<List<PlanApprovalStep>, List<PlanApprovalStep>> {
        val safe = ArrayList<PlanApprovalStep>()
        val risky = ArrayList<PlanApprovalStep>()
        for (step in steps) {
            if (requiresIndividualApproval(step)) risky += step else safe += step
        }
        return safe to risky
    }
}

/**
 * [inner], except that a confirmation [ConfirmPolicy] does not ask for passes without a card. [confirmSend] is read
 * at each confirmation, so taint a run picks up on the way (third-party text) turns the cards back on at once.
 *
 * A SEND is skipped only for a call that claimed user_authorized ([claimed], see [forClaim]): the user's own message
 * fixed the recipient and the content. A send whose content the model wrote always asks, switch or not.
 */
class ConfirmPolicyGate(
    private val inner: UserGate,
    private val claimed: Boolean = false,
    private val confirmSend: () -> Boolean,
    /** The run's three-tier permission choice (WP-3): ALLOW_* skips CHANGE/DELETE cards, never MONEY/SECURITY/SEND. */
    private val permissionMode: () -> PermissionMode = { PermissionMode.ASK_ALWAYS },
    /** Optional audit log recording sanitized approval outcomes (approved, denied, cancelled, failed). */
    private val auditLog: AuditLog? = null,
) : UserGate {
    /** This gate for one call: [userAuthorized] is whether that call claimed user_authorized. */
    fun forClaim(userAuthorized: Boolean): ConfirmPolicyGate =
        if (userAuthorized == claimed) {
            this
        } else {
            ConfirmPolicyGate(inner, userAuthorized, confirmSend, permissionMode, auditLog)
        }

    override suspend fun confirm(category: RiskCategory, summary: String): Boolean {
        return try {
            val approved = when {
                category == RiskCategory.SEND && !claimed -> inner.confirm(category, summary)
                allowedByPermissionMode(permissionMode(), category) -> true
                ConfirmPolicy.asks(category, confirmSend()) -> inner.confirm(category, summary)
                else -> true
            }
            auditLog?.record(
                category = AuditCategory.APPROVAL,
                action = "confirm:${category.name}",
                target = summary.take(200),
                outcome = if (approved) "approved" else "denied",
            )
            approved
        } catch (e: CancellationException) {
            auditLog?.record(
                category = AuditCategory.APPROVAL,
                action = "confirm:${category.name}",
                target = summary.take(200),
                outcome = "cancelled",
                details = e.message.orEmpty(),
            )
            throw e
        } catch (e: Throwable) {
            auditLog?.record(
                category = AuditCategory.APPROVAL,
                action = "confirm:${category.name}",
                target = summary.take(200),
                outcome = "failed",
                details = e.message.orEmpty(),
            )
            throw e
        }
    }

    /**
     * Evaluates a batch of planned steps using [HybridApprovalPolicy]:
     * - Safe read-only steps are sent together to [batchConfirm].
     * - Risky/external/privileged/shell-mutation steps always call [UserGate.confirm] individually.
     */
    suspend fun confirmBatch(
        steps: List<PlanApprovalStep>,
        batchConfirm: suspend (List<PlanApprovalStep>) -> Boolean,
    ): BatchApprovalResult {
        val (safeSteps, riskySteps) = HybridApprovalPolicy.partitionSteps(steps)
        val batchApproved = mutableListOf<String>()
        val individuallyApproved = mutableListOf<String>()
        val denied = mutableListOf<String>()
        val cancelled = mutableListOf<String>()

        if (safeSteps.isNotEmpty()) {
            val batchTarget = safeSteps.joinToString(",") { it.id }
            try {
                val ok = batchConfirm(safeSteps)
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_batch:${safeSteps.size}",
                    target = batchTarget,
                    outcome = if (ok) "approved" else "denied",
                )
                if (ok) {
                    batchApproved += safeSteps.map { it.id }
                } else {
                    denied += safeSteps.map { it.id }
                }
            } catch (e: CancellationException) {
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_batch:${safeSteps.size}",
                    target = batchTarget,
                    outcome = "cancelled",
                )
                cancelled += safeSteps.map { it.id }
                throw e
            } catch (e: Throwable) {
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_batch:${safeSteps.size}",
                    target = batchTarget,
                    outcome = "failed",
                    details = e.message.orEmpty(),
                )
                denied += safeSteps.map { it.id }
            }
        }

        for (step in riskySteps) {
            val category = HybridApprovalPolicy.effectiveCategory(step) ?: RiskCategory.CHANGE
            try {
                val ok = inner.confirm(category, step.summary)
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_individual:${step.toolName}:${category.name}",
                    target = step.summary.take(200),
                    outcome = if (ok) "approved" else "denied",
                )
                if (ok) {
                    individuallyApproved += step.id
                } else {
                    denied += step.id
                }
            } catch (e: CancellationException) {
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_individual:${step.toolName}:${category.name}",
                    target = step.summary.take(200),
                    outcome = "cancelled",
                )
                cancelled += step.id
                throw e
            } catch (e: Throwable) {
                auditLog?.record(
                    category = AuditCategory.APPROVAL,
                    action = "confirm_individual:${step.toolName}:${category.name}",
                    target = step.summary.take(200),
                    outcome = "failed",
                    details = e.message.orEmpty(),
                )
                denied += step.id
            }
        }

        return BatchApprovalResult(
            batchApproved = batchApproved,
            individuallyApproved = individuallyApproved,
            denied = denied,
            cancelled = cancelled,
        )
    }

    override suspend fun ask(question: String, options: List<String>): String = inner.ask(question, options)

    override suspend fun handToUser(reason: String) = inner.handToUser(reason)
}
