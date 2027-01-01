package com.lamsa.agent.core

/**
 * Long-horizon deep research & context-compaction helper.
 * Compresses verbose screen dumps and search snippets while preserving key facts,
 * URLs, and task progress checkpoints for multi-step runs.
 */
object DeepResearchOrchestrator {
    data class CompactionResult(
        val compactedText: String,
        val originalChars: Int,
        val retainedLines: Int,
    )

    fun research(
        query: String,
        search: (String) -> String,
        onBrowse: (query: String, output: String) -> Unit = { _, _ -> },
    ): List<Pair<String, String>> {
        val queries = listOf(
            query,
            "$query official documentation",
            "$query current sources and date",
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return queries.map { q ->
            val output = search(q)
            onBrowse(q, output)
            q to output
        }
    }

    fun compactToolOutput(raw: String, maxChars: Int = 2_400): CompactionResult {
        if (raw.length <= maxChars) {
            return CompactionResult(raw, raw.length, raw.lines().size)
        }
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val kept = mutableListOf<String>()
        var total = 0
        for (line in lines) {
            val truncated = if (line.length > 260) line.take(257) + "..." else line
            if (total + truncated.length + 1 > maxChars - 80) break
            kept.add(truncated)
            total += truncated.length + 1
        }
        val summary = kept.joinToString("\n") +
            "\n[compacted: ${lines.size - kept.size} additional lines omitted for context budget]"
        return CompactionResult(summary, raw.length, kept.size)
    }
}
