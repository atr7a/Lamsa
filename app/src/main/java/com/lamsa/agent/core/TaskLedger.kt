package com.lamsa.agent.core

import java.util.concurrent.CopyOnWriteArrayList

enum class SubtaskStatus { PENDING, IN_PROGRESS, DONE, FAILED }

data class SubtaskEntry(
    val id: Int,
    val description: String,
    val expectedPostCondition: String,
    val status: SubtaskStatus = SubtaskStatus.PENDING,
)

data class ExecutedStepRecord(
    val stepIndex: Int,
    val toolName: String,
    val path: ExecutionPath,
    val summary: String,
    val succeeded: Boolean,
    val durationMs: Long,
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

    fun renderContextBlock(): String = buildString {
        appendLine("<task_ledger>")
        appendLine("Goal: $goal")
        if (subtasks.isNotEmpty()) {
            appendLine("Subtasks:")
            subtasks.forEach { s -> appendLine("  [${s.status}] #${s.id} ${s.description} (expect: ${s.expectedPostCondition})") }
        }
        val nums = numericFactsSnapshot()
        if (nums.isNotEmpty()) {
            appendLine("Preserved numeric facts:")
            nums.forEach { (k, v) -> appendLine("  - $k = $v") }
        }
        append("</task_ledger>")
    }
}
