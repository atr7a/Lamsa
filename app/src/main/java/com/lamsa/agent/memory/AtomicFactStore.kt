package com.lamsa.agent.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/**
 * Stage-6 long-term memory (spec §10/§24): atomic facts only — one subject, one predicate, one
 * raw value, with a [source] and a [trust] level. Conflicts never blend: a fact for the same
 * (subject, predicate) is superseded by higher trust, then by recency. Ranking is BM25 over the
 * subject/predicate/value tokens. The user edits and deletes; the model may propose, not own.
 */
@Serializable
data class AtomicFact(
    val id: String,
    val subject: String,
    val predicate: String,
    val value: String,
    val source: String = "",
    val trust: Int = AtomicFactStore.TRUST_USER, // 0=tool guess, 1=model inference, 2=user-stated
    val updatedAtMs: Long,
    val pinned: Boolean = false,
) {
    val dedupKey: String get() = "${subject.trim().lowercase(Locale.ROOT)}|${predicate.trim().lowercase(Locale.ROOT)}"
}

class AtomicFactStore(private val file: File, private val now: () -> Long = System::currentTimeMillis) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val LIST = ListSerializer(AtomicFact.serializer())

    fun all(): List<AtomicFact> = parse()

    fun fact(id: String): AtomicFact? = all().firstOrNull { it.id == id }

    fun factsFor(subject: String): List<AtomicFact> =
        all().filter { it.subject.trim().equals(subject.trim(), ignoreCase = true) }

    /**
     * Records a fact: an identical (subject, predicate) fact is superseded — higher trust wins,
     * equal trust means the newer value wins. Returns the stored fact and whether it replaced one.
     */
    fun record(
        subject: String,
        predicate: String,
        value: String,
        source: String = "",
        trust: Int = TRUST_MODEL,
    ): Pair<AtomicFact, Boolean> {
        require(subject.isNotBlank() && predicate.isNotBlank() && value.isNotBlank()) { "empty fact part" }
        val key = AtomicFact("", subject, predicate, value, trust = trust, updatedAtMs = 0).dedupKey
        val existing = all()
        val winner = existing.filter { it.dedupKey == key }.maxByOrNull { it.trust * 1_000_000_000_000L + it.updatedAtMs }
        // A lower-trust fact can never overwrite a stronger one (a user fact beats every guess).
        if (winner != null && trust < winner.trust) return winner to false
        val replaced = winner != null && winner.value.trim() != value.trim()
        val kept = existing.filter { it.dedupKey != key }
        val fact = AtomicFact(
            id = winner?.id ?: newId(),
            subject = subject.trim(),
            predicate = predicate.trim(),
            value = value.trim(),
            source = source,
            trust = trust.coerceIn(0, 2),
            updatedAtMs = now(),
            pinned = winner?.pinned ?: false,
        )
        write(kept + fact)
        return fact to replaced
    }

    /** The user's explicit edit: it always wins and raises the trust to user level. */
    fun edit(id: String, newValue: String): AtomicFact? {
        val existing = all()
        val target = existing.firstOrNull { it.id == id } ?: return null
        val updated = target.copy(value = newValue.trim(), trust = TRUST_USER, updatedAtMs = now())
        write(existing.map { if (it.id == id) updated else it })
        return updated
    }

    fun setPinned(id: String, pinned: Boolean): Boolean {
        val existing = all()
        if (existing.none { it.id == id }) return false
        write(existing.map { if (it.id == id) it.copy(pinned = pinned) else it })
        return true
    }

    fun delete(id: String): Boolean {
        val existing = all()
        val kept = existing.filter { it.id != id }
        val removed = kept.size < existing.size
        if (removed) write(kept)
        return removed
    }

    /** BM25 (k1=1.2) over subject/predicate/value tokens; pinned facts always surface. */
    fun search(query: String, limit: Int = 8): List<AtomicFact> {
        val terms = tokenize(query)
        if (terms.isEmpty()) return emptyList()
        val facts = all()
        val docTokens = facts.map { tokenize("${it.subject} ${it.predicate} ${it.value}") }
        val df = HashMap<String, Int>()
        docTokens.forEach { tokens -> tokens.toSet().forEach { df.merge(it, 1, Int::plus) } }
        val n = facts.size.toDouble()
        fun score(fact: AtomicFact, tokens: List<String>): Double {
            var s = 0.0
            for (term in terms.toSet()) {
                val f = tokens.count { it == term }
                if (f == 0) continue
                val idf = Math.log(1.0 + (n - df.getOrDefault(term, 0) + 0.5) / (df.getOrDefault(term, 0) + 0.5))
                s += idf * (f * 2.2) / (f + 1.2)
            }
            return s
        }
        return facts
            .mapIndexed { idx, fact -> fact to score(fact, docTokens[idx]) }
            .filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<AtomicFact, Double>> { it.first.pinned }.thenByDescending { it.second })
            .take(limit)
            .map { it.first }
    }

    private fun newId(): String = "af-${now().toString(36)}-${(0..0xFFFFFF).random().toString(16).padStart(6, '0')}"

    private fun parse(): List<AtomicFact> {
        val raw = try { if (file.isFile) file.readText(Charsets.UTF_8) else null } catch (e: Exception) { null }
        if (raw.isNullOrBlank()) return emptyList()
        return try { json.decodeFromString(LIST, raw) } catch (e: Exception) { emptyList() }
    }

    private fun write(facts: List<AtomicFact>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(LIST, facts), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            file.writeText(json.encodeToString(LIST, facts), Charsets.UTF_8)
        }
    }

    companion object {
        const val TRUST_TOOL = 0
        const val TRUST_MODEL = 1
        const val TRUST_USER = 2

        fun tokenize(text: String): List<String> =
            text.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
    }
}
