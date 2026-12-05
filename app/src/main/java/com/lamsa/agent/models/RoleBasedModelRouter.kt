package com.lamsa.agent.models

enum class AgentModelRole {
    PLANNER_CODER,
    VISION_GROUNDING,
    CRITIC_MEMORY,
}

data class RoleModelAssignment(
    val primaryProviderId: String,
    val fallbackProviderIds: List<String> = emptyList(),
)

/**
 * Routes requests to the user's configured model per cognitive role (Planner/Coder, Vision/Grounding, Critic/Memory)
 * with automatic ordered failover when a provider errors or rate-limits.
 */
class RoleBasedModelRouter(
    private val assignments: Map<AgentModelRole, RoleModelAssignment>,
) {
    fun candidateChain(role: AgentModelRole): List<String> {
        val a = assignments[role] ?: return emptyList()
        return (listOf(a.primaryProviderId) + a.fallbackProviderIds).distinct()
    }

    suspend fun <T> executeWithFailover(
        role: AgentModelRole,
        invoke: suspend (providerId: String) -> T,
    ): Pair<String, T> {
        val chain = candidateChain(role)
        require(chain.isNotEmpty()) { "No provider configured for role $role" }
        var lastError: Throwable? = null
        for (providerId in chain) {
            try {
                return providerId to invoke(providerId)
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw IllegalStateException("All providers failed for $role (${chain.joinToString()}): ${lastError?.message}", lastError)
    }
}
