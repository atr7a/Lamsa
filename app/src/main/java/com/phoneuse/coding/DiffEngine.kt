package com.phoneuse.coding

import java.util.UUID
import java.security.MessageDigest

enum class DiffStatus {
    PENDING,
    APPROVED,
    REJECTED,
    APPLIED,
}

data class PendingDiff(
    val id: String = UUID.randomUUID().toString().take(8),
    val projectId: String,
    val relativePath: String,
    val originalContent: String,
    val proposedContent: String,
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int,
    /** SHA-256 of the file content the proposal was based on; prevents stale edits overwriting user changes. */
    val baseSha256: String,
    val status: DiffStatus = DiffStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * Pure-Kotlin line diffing engine and pending-patch review queue.
 * Generates unified diffs for code review before any agent edit is committed to disk.
 */
object DiffEngine {
    fun generateUnifiedDiff(path: String, oldText: String, newText: String, contextLines: Int = 3): String {
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.split("\n")
        val newLines = if (newText.isEmpty()) emptyList() else newText.split("\n")
        val ops = computeLineOps(oldLines, newLines)

        if (ops.all { it.kind == OpKind.EQUAL }) {
            return "--- a/$path\n+++ b/$path\n(no changes)"
        }

        val sb = StringBuilder()
        sb.appendLine("--- a/$path")
        sb.appendLine("+++ b/$path")

        // Group changed indices into hunks with contextLines
        val changeIndices = ops.indices.filter { ops[it].kind != OpKind.EQUAL }
        val ranges = mutableListOf<IntRange>()
        for (idx in changeIndices) {
            val start = maxOf(0, idx - contextLines)
            val end = minOf(ops.lastIndex, idx + contextLines)
            if (ranges.isEmpty() || start > ranges.last().last + 1) {
                ranges += start..end
            } else {
                val prev = ranges.removeAt(ranges.lastIndex)
                ranges += prev.first..end
            }
        }

        for (range in ranges) {
            val oldStart = ops.take(range.first).count { it.kind != OpKind.INSERT } + 1
            val newStart = ops.take(range.first).count { it.kind != OpKind.DELETE } + 1
            val oldCount = range.count { ops[it].kind != OpKind.INSERT }
            val newCount = range.count { ops[it].kind != OpKind.DELETE }
            sb.appendLine("@@ -$oldStart,$oldCount +$newStart,$newCount @@")
            for (i in range) {
                val op = ops[i]
                val prefix = when (op.kind) {
                    OpKind.EQUAL -> " "
                    OpKind.DELETE -> "-"
                    OpKind.INSERT -> "+"
                }
                sb.appendLine("$prefix${op.line}")
            }
        }
        return sb.toString().trimEnd()
    }

    fun createPending(
        projectId: String,
        relativePath: String,
        originalContent: String,
        proposedContent: String,
    ): PendingDiff {
        val diff = generateUnifiedDiff(relativePath, originalContent, proposedContent)
        var adds = 0
        var dels = 0
        for (line in diff.lineSequence()) {
            when {
                line.startsWith("+") && !line.startsWith("+++") -> adds++
                line.startsWith("-") && !line.startsWith("---") -> dels++
            }
        }
        return PendingDiff(
            projectId = projectId,
            relativePath = relativePath,
            originalContent = originalContent,
            proposedContent = proposedContent,
            unifiedDiff = diff,
            additions = adds,
            deletions = dels,
            baseSha256 = sha256(originalContent),
        )
    }

    fun isCurrent(diff: PendingDiff, currentContent: String): Boolean =
        sha256(currentContent) == diff.baseSha256

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private enum class OpKind { EQUAL, DELETE, INSERT }
    private data class LineOp(val kind: OpKind, val line: String)

    private fun computeLineOps(a: List<String>, b: List<String>): List<LineOp> {
        val n = a.size
        val m = b.size
        // Guard against huge files causing O(N*M) memory spikes on mobile
        if (n.toLong() * m.toLong() > 1_500_000L) {
            return a.map { LineOp(OpKind.DELETE, it) } + b.map { LineOp(OpKind.INSERT, it) }
        }
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val result = ArrayList<LineOp>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    result += LineOp(OpKind.EQUAL, a[i])
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result += LineOp(OpKind.DELETE, a[i])
                    i++
                }
                else -> {
                    result += LineOp(OpKind.INSERT, b[j])
                    j++
                }
            }
        }
        while (i < n) result += LineOp(OpKind.DELETE, a[i++])
        while (j < m) result += LineOp(OpKind.INSERT, b[j++])
        return result
    }
}
