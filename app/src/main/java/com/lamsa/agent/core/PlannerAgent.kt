package com.lamsa.agent.core

data class PlanStep(
    val index: Int,
    val description: String,
    val path: ExecutionPath,
    val suggestedTools: List<String>,
    val expectedPostCondition: String,
)

/**
 * Deterministic PlannerAgent that converts a user goal into ordered, verifiable steps
 * using ExecutionDecisionRouter (Direct-First -> Hybrid -> GUI/Vision).
 */
object PlannerAgent {
    private val CLAUSE_SPLIT = Regex("""\s+(?:then|and then|ثم|وبعدها|بعد ذلك)\s+""", RegexOption.IGNORE_CASE)

    fun buildPlan(userGoal: String, availableTools: Collection<String>): List<PlanStep> {
        val clauses = userGoal.split(CLAUSE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        val parts = if (clauses.isEmpty()) listOf(userGoal.trim()) else clauses
        return parts.mapIndexed { idx, clause ->
            val route = ExecutionDecisionRouter.route(clause, availableTools)
            val postCond = when (route.path) {
                ExecutionPath.DIRECT_INTERNAL -> "Direct tool returns OK or requested structured data"
                ExecutionPath.HYBRID_INTENT_PLUS_TAP -> "Target screen opened via Intent and final state confirmed"
                ExecutionPath.GUI_VISION -> "Visible UI reflects completed action for '$clause'"
            }
            PlanStep(
                index = idx + 1,
                description = clause,
                path = route.path,
                suggestedTools = route.selectedTools,
                expectedPostCondition = postCond,
            )
        }
    }
}
