package com.lamsa.agent.core

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.Serializable

enum class SubtaskStatus { PENDING, IN_PROGRESS, DONE, FAILED }

@Serializable
data class SubtaskEntry(
    val id: Int,
    val description: String,
    val expectedPostCondition: String,
    val status: SubtaskStatus = SubtaskStatus.PENDING,
)

@Serializable
data class ExecutedStepRecord(
    val stepIndex: Int,
    val toolName: String,
    val path: ExecutionPath,
    val summary: String,
    val succeeded: Boolean,
    val durationMs: Long,
)

/** What a store saves for one goal (see [SqliteTaskLedgerStore]); [TaskLedger.fromCheckpoint] rebuilds from it. */
@Serializable
data class TaskLedgerCheckpoint(
    val goal: String,
    val subtasks: List<SubtaskEntry> = emptyList(),
    val steps: List<ExecutedStepRecord> = emptyList(),
    val numericFacts: Map<String, String> = emptyMap(),
)

/**
 * Durable task ledger implementing Zero-Loss Numeric Preservation:
 * stores the active goal, subtasks, raw numerical facts gathered during execution,
 * and the ordered step trajectory.
 */
class TaskLedger(val goal: String) {
    private val subtasks = CopyOnWriteArrayList<SubtaskEntry>()
    private val numericFacts = LinkedHashMap<String, String>()
    private val steps = CopyOnWriteArrayList<ExecutedStepRecord>()

    fun setSubtasks(items: List<Pair<String, String>>) {
        subtasks.clear()
        items.forEachIndexed { idx, (desc, postCond) ->
            subtasks += SubtaskEntry(idx + 1, desc, postCond, SubtaskStatus.PENDING)
        }
    }

    fun updateSubtask(id: Int, status: SubtaskStatus) {
        val idx = subtasks.indexOfFirst { it.id == id }
        if (idx >= 0) {
            subtasks[idx] = subtasks[idx].copy(status = status)
        }
    }

    /** Preserves exact raw figures (prices, counts, IPs, dBm, percentages) without LLM rounding. */
    @Synchronized
    fun recordNumericFact(key: String, rawValue: String) {
        if (key.isNotBlank() && rawValue.isNotBlank()) {
            numericFacts[key.trim()] = rawValue.trim()
        }
    }

    @Synchronized
    fun numericFactsSnapshot(): Map<String, String> = LinkedHashMap(numericFacts)

    fun recordStep(toolName: String, path: ExecutionPath, summary: String, succeeded: Boolean, durationMs: Long) {
        steps += ExecutedStepRecord(steps.size + 1, toolName, path, summary, succeeded, durationMs)
    }

    fun subtasksSnapshot(): List<SubtaskEntry> = subtasks.toList()
    fun stepsSnapshot(): List<ExecutedStepRecord> = steps.toList()

    /** Where the task got to: the newest step that actually worked (see [SqliteTaskLedgerStore]). */
    fun lastCompletedStep(): ExecutedStepRecord? = steps.lastOrNull { it.succeeded }

    /**
     * A truthful fallback answer for when the model's final reply came back empty after tools ran:
     * only verified ledger facts (step counts, failures, the last verified step), never a claimed success.
     * Null when nothing was executed, so the empty reply stays a failure.
     */
    fun recoverySummary(): String? {
        val all = stepsSnapshot()
        if (all.isEmpty()) return null
        val ok = all.count { it.succeeded }
        val failed = all.size - ok
        return buildString {
            append("The reply came back empty, so here is what was verified from the task ledger: ")
            append(ok).append(" of ").append(all.size).append(" executed steps succeeded")
            if (failed > 0) append(", ").append(failed).append(" failed")
            lastCompletedStep()?.let { append(". Last verified step: ").append(it.toolName).append(" \u2014 ").append(it.summary) }
            append(".")
        }
    }

    fun checkpoint(): TaskLedgerCheckpoint =
        TaskLedgerCheckpoint(goal, subtasks.toList(), steps.toList(), numericFactsSnapshot())

    fun renderContextBlock(): String = buildString {
        appendLine("<task_ledger>")
        appendLine("Goal: $goal")
        if (subtasks.isNotEmpty()) {
            appendLine("Subtasks:")
            subtasks.forEach { s -> appendLine("  [${s.status}] #${s.id} ${s.description} (expect: ${s.expectedPostCondition})") }
        }
        if (steps.isNotEmpty()) {
            appendLine("Executed steps (never repeat the ones marked OK):")
            steps.takeLast(STEPS_IN_CONTEXT).forEach { s ->
                appendLine("  #${s.stepIndex} ${s.toolName} ${if (s.succeeded) "OK" else "FAILED"}: ${s.summary}")
            }
        }
        val nums = numericFactsSnapshot()
        if (nums.isNotEmpty()) {
            appendLine("Preserved numeric facts:")
            nums.forEach { (k, v) -> appendLine("  - $k = $v") }
        }
        append("</task_ledger>")
    }

    companion object {
        /** How many most-recent executed steps [renderContextBlock] shows on a resumed run. */
        internal const val STEPS_IN_CONTEXT = 8

        /**
         * Rebuilds a ledger from its saved [checkpoint], so an interrupted long task resumes from its last
         * completed step instead of starting over: the subtask it was inside goes back to pending, and every
         * recorded step and numeric fact is kept.
         */
        fun fromCheckpoint(checkpoint: TaskLedgerCheckpoint): TaskLedger {
            val ledger = TaskLedger(checkpoint.goal)
            checkpoint.subtasks.forEach { entry ->
                val status = if (entry.status == SubtaskStatus.IN_PROGRESS) SubtaskStatus.PENDING else entry.status
                ledger.subtasks += entry.copy(status = status)
            }
            ledger.steps.addAll(checkpoint.steps)
            checkpoint.numericFacts.forEach { (k, v) -> ledger.recordNumericFact(k, v) }
            return ledger
        }
    }
}
