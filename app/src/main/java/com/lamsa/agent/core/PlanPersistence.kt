package com.lamsa.agent.core

/**
 * Turns a finished PLAN run into durable ledger subtasks, so the following BUILD run retrieves the exact
 * saved plan (same Task ID = same goal text) instead of recreating the task from zero (directive §3/§6.2).
 *
 * The plan steps are derived deterministically with [PlannerAgent.buildPlan] from the task's goal text —
 * not from the plan's prose reply — so the saved subtasks describe the ordered work, each with a
 * verifiable post-condition, and stay stable across runs.
 */
object PlanPersistence {

    /**
     * Saves [goal]'s plan into [taskLedger] and [ledgerStore] when the ledger has no subtasks yet.
     * Returns the number of subtasks persisted; 0 means nothing was saved (blank goal, or the ledger
     * already carries a plan — never overwritten, so a BUILD run's progress is preserved).
     */
    suspend fun persistPlan(
        goal: String,
        taskLedger: TaskLedger,
        ledgerStore: TaskLedgerStore?,
        availableTools: Collection<String> = emptyList(),
        persistToDisk: Boolean = true,
    ): Int {
        if (goal.isBlank()) return 0
        if (taskLedger.subtasksSnapshot().isNotEmpty()) return 0
        val steps = PlannerAgent.buildPlan(goal, availableTools)
        if (steps.isEmpty()) return 0
        taskLedger.setSubtasks(steps.map { it.description to it.expectedPostCondition })
        if (persistToDisk) ledgerStore?.let { runCatching { it.save(taskLedger) } }
        return steps.size
    }
}
