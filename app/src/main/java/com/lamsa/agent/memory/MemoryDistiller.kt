package com.lamsa.agent.memory

/**
 * WP-4 Mem0-style distillation: one atomic fact per memory.
 *
 * - [split] breaks a remember blob (a paragraph, a bullet list, several sentences) into atomic facts, so
 *   "My name is Sara. I live in Algiers. I am allergic to peanuts." becomes three memories instead of one.
 * - [conflict] finds the stored memory a fact *updates* rather than duplicates: the same subject restated
 *   ("My wife's name is Sara" after "My wife is called Leila") overwrites the old text in place, keeping
 *   its kind and id, so memory stays a small, current picture instead of an append-only log.
 *
 * Conflict detection is deterministic (term overlap), never model-judged, and only runs for facts the user
 * stated themselves (SURE); guesses never rewrite an existing memory.
 */
object MemoryDistiller {
    /** An atomic fact longer than this is split on sentence enders; shorter blobs stay whole. */
    const val MAX_FACT_CHARS = 320

    /** Stored memories with at least this term overlap with a new fact, but a different text, conflict with it. */
    const val CONFLICT_OVERLAP = 0.5

    /** Bullets and list markers stripped before splitting. */
    private val BULLET = Regex("^(?:[-*" + BULLET_CHARS + "]|\\d+[.)])\\s+")
    /** Sentence enders used when a line still exceeds [MAX_FACT_CHARS]. */
    private val SENTENCE_END = Regex("(?<=[.!?" + ENDERS + "])\\s+")

    /**
     * The atomic facts in [raw], in order, deduplicated (same text ignoring spacing and case). Lines are facts
     * first; a line longer than [MAX_FACT_CHARS] is split on sentence enders. A single short line returns
     * itself, so ordinary remember calls are untouched.
     */
    fun split(raw: String): List<String> {
        val out = ArrayList<String>()
        for (line0 in raw.split('\n')) {
            val line = line0.replace(BULLET, "").trim()
            if (line.isEmpty()) continue
            if (line.length <= MAX_FACT_CHARS) {
                out += line
                continue
            }
            val current = StringBuilder()
            for (sentence in line.split(SENTENCE_END)) {
                val s = sentence.trim()
                if (s.isEmpty()) continue
                if (current.isNotEmpty() && current.length + s.length + 1 > MAX_FACT_CHARS) {
                    out += current.toString().trim()
                    current.setLength(0)
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(s)
            }
            if (current.isNotEmpty()) out += current.toString().trim()
        }
        return out.distinctBy { MemoryStore.clean(it).lowercase() }.filter { it.isNotEmpty() }
    }

    /**
     * The stored memory [fact] replaces, or null: the best match with a term overlap of at least
     * [CONFLICT_OVERLAP] whose text is not already the same (same text is handled by [MemoryStore.add]).
     */
    fun conflict(fact: String, stored: List<Memory>): Memory? =
        stored.mapNotNull { m ->
            if (MemoryStore.sameText(m.text, fact)) return@mapNotNull null
            m to MemoryText.jaccard(m.text, fact)
        }
            .filter { it.second >= CONFLICT_OVERLAP }
            .maxByOrNull { it.second }
            ?.first

    /** Bullet glyphs (•, ●, ·) stripped from list lines, as a normal (non-raw) string. */
    private const val BULLET_CHARS = "•●·"

    /** Arabic question mark and semicolon, joined into [SENTENCE_END] the same way. */
    private const val ENDERS = "…؟؛"
}
