package com.lamsa.agent.memory

/** Splitting English and Arabic text into match terms, shared by memory ranking and the FTS queries. */
object MemoryText {
    /** English terms are kept intact so proper names are not stemmed. */
    private val SUFFIXES = emptyList<String>()

    /** Words that say nothing about what to look up. */
    private val STOP = setOf("the", "a", "an", "and", "or", "to", "of", "is", "in", "at", "on", "for")

    /** Distinct lowercase stems of [text], in order; one-letter words (except digits) are dropped. */
    fun terms(text: String): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in text.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))) {
            if (raw.isEmpty() || raw in STOP) continue
            val stem = stem(raw)
            if (stem in STOP) continue
            if (stem.length < 2 && !stem.all { it.isDigit() }) continue
            out += stem
        }
        return out.toList()
    }

    private fun stem(word: String): String = word

    /**
     * An FTS4 MATCH expression: each term as a prefix query, OR-ed. Terms hold only letters and digits and are
     * lowercase, so no quote, bracket or operator (OR, NEAR, NOT) of the user's reaches the parser. Null when
     * there is nothing to look for.
     */
    const val MAX_TERMS = 12

    fun ftsQuery(text: String, maxTerms: Int = MAX_TERMS): String? =
        terms(text).take(maxTerms).takeIf { it.isNotEmpty() }?.joinToString(" OR ") { "$it*" }

    /** Jaccard overlap of the two texts' terms, 0.0..1.0; WP-4's conflict check for remembered facts. */
    fun jaccard(a: String, b: String): Double {
        val ta = terms(a).toSet()
        val tb = terms(b).toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val shared = ta.intersect(tb).size.toDouble()
        return shared / (ta.size + tb.size - shared).toDouble()
    }
}

/**
 * Picks the memories to put into the prompt for one message: only confirmed (SURE) ones whose text contains
 * some of the message's terms, most terms first and newer first among equals, within a character budget so
 * the prompt stays small however many memories there are. Nothing unrelated is sent, and a GUESS (which may
 * come from text the agent read rather than from the user) stays out until the user confirms it.
 */
object MemoryRanker {
    data class Scored(val memory: Memory, val score: Int)

    fun score(memory: Memory, terms: List<String>): Int {
        if (terms.isEmpty()) return 0
        val hay = memory.text.lowercase()
        return terms.count { it in hay }
    }

    fun rank(query: String, memories: List<Memory>): List<Scored> {
        val terms = MemoryText.terms(query)
        return memories.map { Scored(it, score(it, terms)) }
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenByDescending { it.memory.updatedAt }
                    .thenByDescending { it.memory.id },
            )
    }

    /**
     * At most [n] matching SURE memories whose [block] is at most [budgetChars] long. A line that does not fit
     * is skipped.
     */
    fun top(userText: String, memories: List<Memory>, n: Int = 12, budgetChars: Int = 2000): List<Scored> {
        val out = ArrayList<Scored>()
        var used = 0
        for (s in rank(userText, memories.filter { it.confidence == Confidence.SURE })) {
            if (out.size >= n || s.score <= 0) break
            val cost = line(s.memory).length + if (out.isEmpty()) 0 else 1
            if (used + cost > budgetChars) continue
            out += s
            used += cost
        }
        return out
    }

    /** One prompt line: id (for forget), kind, text, optional date/due and a guess marker. */
    fun line(m: Memory): String = buildString {
        append("- [").append(m.id).append("] (").append(m.kind.label).append(") ").append(m.text)
        m.date?.takeIf { it.isNotBlank() }?.let { append(" · date ").append(it) }
        m.due?.takeIf { it.isNotBlank() }?.let { append(" · due ").append(it) }
        if (m.confidence == Confidence.GUESS) append(" (unconfirmed)")
    }

    fun block(selected: List<Scored>): String = selected.joinToString("\n") { line(it.memory) }
}
