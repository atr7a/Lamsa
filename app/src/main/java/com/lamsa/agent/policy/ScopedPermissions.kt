package com.lamsa.agent.policy

import com.lamsa.agent.risk.RiskCategory

/**
 * Stage-2 scoped permission grants (spec §6): `ASK_ALWAYS / ALLOW_THIS_TASK / ALLOW_ALWAYS / DENY`
 * with an explicit scope (capability, project, folder) and expiry. `ALLOW_ALWAYS` never covers money,
 * security, deletion, sending, or a shell — those keep asking whatever the user granted.
 */
enum class PermissionTier { ASK_ALWAYS, ALLOW_THIS_TASK, ALLOW_ALWAYS, DENY }

/** What a grant covers; every set field narrows it. */
data class GrantScope(
    val capability: String,
    val projectId: String? = null,
    val folderPath: String? = null,
)

data class PermissionGrant(
    val scope: GrantScope,
    val tier: PermissionTier,
    val issuedAtMs: Long,
    /** Epoch ms after which an ALLOW_ALWAYS grant stops applying; null = until revoked. */
    val expiresAtMs: Long? = null,
)

/** The decision for one call: ask (default), allowed without a card, or refused. */
enum class ScopedDecision { ASK, ALLOW, DENY }

class ScopedPermissionStore(private val clock: () -> Long = System::currentTimeMillis) {

    /** Risk categories ALLOW_ALWAYS must never cover: the user's always-confirm scope stays manual. */
    companion object {
        val NEVER_AUTO_ALLOWED: Set<RiskCategory> =
            setOf(RiskCategory.MONEY, RiskCategory.SECURITY, RiskCategory.DELETE, RiskCategory.SEND)

        /** Tool names an ALLOW_ALWAYS scope never opens: a shell stays ask-first, always. */
        val NEVER_SCOPED_TOOLS: Set<String> = setOf(
            "terminal_run", "terminal_session_open", "terminal_session_send", "shell", "exec",
            "terminal", "run_command", "sandbox_exec",
        )
    }

    private val lock = Any()
    private val grants = HashMap<String, MutableList<PermissionGrant>>()

    /** Records or replaces the grant for a capability (latest tier wins). */
    fun grant(capability: String, tier: PermissionTier, projectId: String? = null, folderPath: String? = null, ttlMs: Long? = null) {
        require(capability.isNotBlank()) { "capability is required" }
        synchronized(lock) {
            val list = grants.getOrPut(capability) { mutableListOf() }
            val now = clock()
            list.removeAll { it.scope.projectId == projectId && it.scope.folderPath == folderPath }
            list += PermissionGrant(
                GrantScope(capability, projectId, folderPath),
                tier,
                now,
                if (tier == PermissionTier.ALLOW_ALWAYS && ttlMs != null) now + ttlMs else null,
            )
        }
    }

    fun revoke(capability: String, projectId: String? = null, folderPath: String? = null) = synchronized(lock) {
        grants[capability]?.removeAll { it.scope.projectId == projectId && it.scope.folderPath == folderPath }
        Unit
    }

    /** Ends every ALLOW_THIS_TASK grant (a new task must ask again) and every expired ALLOW_ALWAYS. */
    fun endTask() = synchronized(lock) {
        val now = clock()
        grants.values.forEach { list ->
            list.removeAll { it.tier == PermissionTier.ALLOW_THIS_TASK || (it.expiresAtMs?.let { e -> e <= now } == true) }
        }
        Unit
    }

    /**
     * The effective decision for [capability] narrowed by [projectId] / [folderPath]:
     * the narrowest matching grants all apply; DENY beats ALLOW. Tools in [NEVER_SCOPED_TOOLS]
     * always come back ASK whatever the grants say.
     */
    fun effectiveDecision(
        capability: String,
        toolName: String? = null,
        projectId: String? = null,
        folderPath: String? = null,
    ): ScopedDecision {
        if (toolName != null && toolName in NEVER_SCOPED_TOOLS) return ScopedDecision.ASK
        val now = clock()
        return synchronized(lock) {
            val matching = grants[capability]
                ?.filter { grant ->
                    (grant.scope.projectId == null || grant.scope.projectId == projectId) &&
                        (grant.scope.folderPath == null || grant.scope.folderPath == folderPath) &&
                        (grant.expiresAtMs?.let { it > now } ?: true)
                }
                .orEmpty()
            var decision = ScopedDecision.ASK
            for (grant in matching) {
                decision = when (grant.tier) {
                    PermissionTier.DENY -> return@synchronized ScopedDecision.DENY
                    PermissionTier.ALLOW_ALWAYS, PermissionTier.ALLOW_THIS_TASK -> ScopedDecision.ALLOW
                    PermissionTier.ASK_ALWAYS -> decision
                }
            }
            decision
        }
    }

    /** Whether a call may skip its card; MONEY/SECURITY/DELETE/SEND and shells never skip. */
    fun autoAllows(category: RiskCategory, capability: String, toolName: String? = null): Boolean =
        category !in NEVER_AUTO_ALLOWED &&
            effectiveDecision(capability, toolName) == ScopedDecision.ALLOW

    fun snapshot(): Map<String, List<PermissionGrant>> = synchronized(lock) {
        grants.mapValues { (_, v) -> v.toList() }
    }
}
