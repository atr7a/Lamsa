package com.lamsa.agent.context

import com.lamsa.agent.core.ExecutionPath
import com.lamsa.agent.core.TaskLedger

/**
 * Stage-5 working-memory compaction (spec §20): a long task's ledger reaches every model turn, so
 * older steps must collapse into a per-tool summary while subtasks, preserved numeric facts and the
 * most recent steps stay verbatim. Pure JVM over [TaskLedger].
 */
object TaskContextCompactor {

    data class Result(
        val block: String,
        val stepsKept: Int,
        val stepsSummarized: Int,
    )

    fun compact(ledger: TaskLedger, maxRecentSteps: Int = DEFAULT_RECENT_STEPS): Result {
        val steps = ledger.stepsSnapshot()
        val kept = steps.takeLast(maxRecentSteps)
        val older = steps.dropLast(maxRecentSteps)

        val sb = StringBuilder()
        sb.appendLine("<task_ledger>")
        sb.appendLine("Goal: ${ledger.goal}")

        val subtasks = ledger.subtasksSnapshot()
        if (subtasks.isNotEmpty()) {
            sb.appendLine("Subtasks:")
            subtasks.forEach { sb.appendLine("  [${it.status}] #${it.id} ${it.description}") }
        }

        val facts = ledger.numericFactsSnapshot()
        if (facts.isNotEmpty()) {
            sb.appendLine("Preserved numeric facts:")
            facts.forEach { (key, value) -> sb.appendLine("  - $key = $value") }
        }

        val olderSummary = older
            .groupingBy { it.toolName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .joinToString(", ") { (tool, count) -> "$tool ×$count" }
        if (olderSummary.isNotEmpty()) {
            sb.appendLine("Earlier steps (compacted, ${older.size}): $olderSummary")
        }

        if (kept.isNotEmpty()) {
            sb.appendLine("Recent steps:")
            kept.forEach { step ->
                val outcome = if (step.succeeded) "ok" else "FAILED"
                sb.appendLine("  #${step.stepIndex} [${step.toolName}/$outcome] ${step.summary.take(MAX_SUMMARY_CHARS)}")
            }
        }
        sb.append("</task_ledger>")
        return Result(sb.toString(), kept.size, older.size)
    }

    private const val MAX_SUMMARY_CHARS = 120
    const val DEFAULT_RECENT_STEPS = 8
}
