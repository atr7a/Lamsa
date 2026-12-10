package com.lamsa.agent.context

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Phase 3 multi-file intelligence: several attached files become ONE task context, not N unrelated
 * uploads. Every document gets a stable reference and a checksum, large text is chunked for
 * budgeted retrieval, and the cross-document analysis consolidates duplicated requirements,
 * records contradictions instead of silently resolving them, maps document-to-document
 * dependencies, and emits a unified execution specification in which every line keeps its
 * `[ref-N name]` source citation.
 */

/** One ingested document: identity, integrity, extraction outcome (failures are recorded, never silent). */
data class DocumentRef(
    val id: String,
    val name: String,
    val path: String,
    val extension: String,
    val sizeBytes: Long,
    val sha256: String,
    val extractedChars: Int,
    val ok: Boolean,
    val error: String? = null,
)

/** A chunk of one document's extracted text, ready for retrieval with source citation. */
data class DocChunk(
    val refId: String,
    val docName: String,
    val index: Int,
    val text: String,
)

data class ScoredChunk(val chunk: DocChunk, val score: Double)

/** Two documents demand different values for the same subject; recorded, never silently resolved. */
data class DocConflict(
    val subject: String,
    val valueA: String,
    val sourceA: String,
    val valueB: String,
    val sourceB: String,
)

/** One document references another (by file name), with the evidence line. */
data class DocDependency(
    val fromRef: String,
    val fromDoc: String,
    val toDoc: String,
    val evidence: String,
)

data class FilePurpose(val refId: String, val docName: String, val purpose: String)

/** A requirement line kept once even when several documents state it; every source ref is retained. */
data class ConsolidatedRequirement(
    val text: String,
    val sources: List<String>,
)

/** The full cross-document result, including the agent-facing unified specification text. */
class MultiFileAnalysis(
    val refs: List<DocumentRef>,
    val chunks: List<DocChunk>,
    val purposes: List<FilePurpose>,
    val consolidated: List<ConsolidatedRequirement>,
    val conflicts: List<DocConflict>,
    val dependencies: List<DocDependency>,
    val spec: String,
)

class IngestedCorpus(val refs: List<DocumentRef>, val chunks: List<DocChunk>) {
    val okDocs: List<DocumentRef> get() = refs.filter { it.ok }
}

class MultiFileIntelligence(
    private val reader: (File) -> String,
    private val chunkSize: Int = 1200,
    private val chunkOverlap: Int = 150,
    private val maxTextChars: Int = 400_000,
) {

    fun ingest(files: List<File>): IngestedCorpus {
        val refs = ArrayList<DocumentRef>(files.size)
        val chunks = ArrayList<DocChunk>()
        files.forEachIndexed { idx, file ->
            val refId = "ref-${idx + 1}"
            val ext = file.extension.lowercase(Locale.US)
            val base = DocumentRef(
                id = refId,
                name = file.name,
                path = file.absolutePath,
                extension = ext,
                sizeBytes = if (file.isFile) file.length() else 0L,
                sha256 = if (file.isFile) sha256(file) else "",
                extractedChars = 0,
                ok = false,
            )
            if (!file.isFile) {
                refs += base.copy(error = "File not found")
                return@forEachIndexed
            }
            if (ext !in SUPPORTED_EXTENSIONS) {
                refs += base.copy(error = "Unsupported format .$ext")
                return@forEachIndexed
            }
            val text = try {
                reader(file)
            } catch (e: Exception) {
                refs += base.copy(error = "Extraction failed: ${e.message ?: e.javaClass.simpleName}")
                return@forEachIndexed
            }
            if (text.isBlank()) {
                refs += base.copy(error = "Extraction produced no readable text")
                return@forEachIndexed
            }
            val capped = if (text.length > maxTextChars) text.take(maxTextChars) else text
            refs += base.copy(extractedChars = capped.length, ok = true)
            chunks += chunk(capped, base.copy(extractedChars = capped.length, ok = true))
        }
        return IngestedCorpus(refs, chunks)
    }

    /** Paragraph-aware chunking with overlap so no sentence is lost at a boundary. */
    fun chunk(text: String, ref: DocumentRef): List<DocChunk> {
        val out = ArrayList<DocChunk>()
        val paragraphs = text.split("\n\n")
        var buffer = StringBuilder()
        fun flush() {
            val body = buffer.toString().trim()
            if (body.isNotEmpty()) out += DocChunk(ref.id, ref.name, out.size, body)
            buffer = StringBuilder()
        }
        for (para in paragraphs) {
            var p = para.trim()
            if (p.isEmpty()) continue
            if (p.length > chunkSize) {
                if (buffer.isNotEmpty()) flush()
                var start = 0
                while (start < p.length) {
                    val end = minOf(start + chunkSize, p.length)
                    out += DocChunk(ref.id, ref.name, out.size, p.substring(start, end).trim())
                    if (end >= p.length) break
                    start = (end - chunkOverlap).coerceAtLeast(start + 1)
                }
                continue
            }
            if (buffer.length + p.length + 2 > chunkSize) flush()
            if (buffer.isNotEmpty()) buffer.append("\n\n")
            buffer.append(p)
        }
        flush()
        return out
    }

    /** Budgeted retrieval: term-overlap scoring over chunks; at most [maxChunks], at most [perDoc] per document. */
    fun retrieve(corpus: IngestedCorpus, query: String, maxChunks: Int = 6, perDoc: Int = 2): List<ScoredChunk> {
        val terms = tokenize(query)
        if (terms.isEmpty()) return emptyList()
        val scored = corpus.chunks.mapNotNull { chunk ->
            val chunkTerms = tokenize(chunk.text).toHashSet()
            var hits = 0
            for (t in terms) if (chunkTerms.contains(t)) hits++
            if (hits == 0) null else {
                ScoredChunk(chunk, hits.toDouble() / terms.size + (chunk.text.length.coerceAtMost(2000) / 20000.0))
            }
        }.sortedByDescending { it.score }
        val perDocCount = HashMap<String, Int>()
        val out = ArrayList<ScoredChunk>()
        for (s in scored) {
            val n = perDocCount.getOrDefault(s.chunk.refId, 0)
            if (n >= perDoc) continue
            perDocCount[s.chunk.refId] = n + 1
            out += s
            if (out.size >= maxChunks) break
        }
        return out
    }

    fun analyze(files: List<File>, focus: String? = null): MultiFileAnalysis {
        val corpus = ingest(files)
        val purposes = corpus.okDocs.map { ref ->
            val firstText = corpus.chunks.firstOrNull { it.refId == ref.id }?.text.orEmpty()
            val heading = firstText.lineSequence().firstOrNull { it.startsWith("#") || it.length in 8..160 }
            FilePurpose(ref.id, ref.name, heading?.take(160) ?: "(no readable heading)")
        }
        val requirementLines = ArrayList<Pair<DocumentRef, String>>()
        for (chunk in corpus.chunks) {
            for (rawLine in chunk.text.lineSequence()) {
                val line = rawLine.trim()
                if (isRequirement(line)) requirementLines += corpus.refs.first { it.id == chunk.refId } to line
            }
        }
        val consolidated = consolidate(requirementLines)
        val conflicts = detectConflicts(requirementLines)
        val dependencies = detectDependencies(corpus)
        val spec = buildSpec(corpus, purposes, consolidated, conflicts, dependencies, focus)
        return MultiFileAnalysis(corpus.refs, corpus.chunks, purposes, consolidated, conflicts, dependencies, spec)
    }

    private fun isRequirement(line: String): Boolean {
        if (line.length < 12 || line.length > 300) return false
        if (line.startsWith("#")) return false
        val bulleted = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") ||
            Regex("^\\d+[.)]\\s+").containsMatchIn(line)
        return bulleted
    }

    private fun consolidate(lines: List<Pair<DocumentRef, String>>): List<ConsolidatedRequirement> {
        val byNorm = LinkedHashMap<String, ConsolidatedRequirement>()
        for ((ref, line) in lines) {
            val norm = normalize(line)
            val citation = "[${ref.id} ${ref.name}]"
            val existing = byNorm[norm]
            if (existing == null) {
                byNorm[norm] = ConsolidatedRequirement(line, listOf(citation))
            } else if (citation !in existing.sources) {
                byNorm[norm] = existing.copy(sources = existing.sources + citation)
            }
        }
        return byNorm.values.toList()
    }

    /** Same `subject: value` key stated with different values in different documents → recorded conflict. */
    private fun detectConflicts(lines: List<Pair<DocumentRef, String>>): List<DocConflict> {
        val kv = Regex("^(?:[-*•]\\s*)?([A-Za-z][A-Za-z0-9 _\\-]{1,40}?)\\s*[:=]\\s*(.{1,80})$")
        val first = LinkedHashMap<String, Triple<DocumentRef, String, String>>()
        val conflicts = ArrayList<DocConflict>()
        for ((ref, line) in lines) {
            val m = kv.matchEntire(line) ?: continue
            val key = normalize(m.groupValues[1])
            if (key.isEmpty() || key in STOP_SUBJECTS) continue
            val value = m.groupValues[2].trim()
            val valueNorm = normalize(value)
            if (valueNorm.isEmpty()) continue
            val prior = first[key]
            if (prior == null) {
                first[key] = Triple(ref, value, valueNorm)
            } else if (prior.third != valueNorm && prior.first.id != ref.id &&
                conflicts.none { it.subject == key }
            ) {
                conflicts += DocConflict(
                    subject = key,
                    valueA = prior.second,
                    sourceA = "[${prior.first.id} ${prior.first.name}]",
                    valueB = value,
                    sourceB = "[${ref.id} ${ref.name}]",
                )
            }
        }
        return conflicts
    }

    private fun detectDependencies(corpus: IngestedCorpus): List<DocDependency> {
        val out = ArrayList<DocDependency>()
        val edges = HashSet<String>()
        for (ref in corpus.okDocs) {
            for (chunk in corpus.chunks.filter { it.refId == ref.id }) {
                for (rawLine in chunk.text.lineSequence()) {
                    val line = rawLine.trim()
                    if (line.isEmpty()) continue
                    for (other in corpus.okDocs) {
                        if (other.id == ref.id) continue
                        val stem = other.name.substringBeforeLast('.')
                        val matched = line.contains(other.name, ignoreCase = true) ||
                            (stem.length > 6 && line.contains(stem, ignoreCase = true))
                        if (matched && edges.add("${ref.id}->${other.id}")) {
                            out += DocDependency(ref.id, ref.name, other.name, line.take(140))
                        }
                    }
                }
            }
        }
        return out
    }

    private fun buildSpec(
        corpus: IngestedCorpus,
        purposes: List<FilePurpose>,
        consolidated: List<ConsolidatedRequirement>,
        conflicts: List<DocConflict>,
        dependencies: List<DocDependency>,
        focus: String?,
    ): String = buildString {
        appendLine("UNIFIED EXECUTION SPECIFICATION")
        appendLine(
            "documents=${corpus.okDocs.size}/${corpus.refs.size} readable · " +
                "chunks=${corpus.chunks.size} · requirements=${consolidated.size} consolidated · " +
                "conflicts=${conflicts.size} recorded · dependencies=${dependencies.size}",
        )
        appendLine()
        appendLine("Documents (each keeps its reference and checksum):")
        for (ref in corpus.refs) {
            if (ref.ok) {
                appendLine("[${ref.id} ${ref.name}] sha256=${ref.sha256.take(12)}… · ${ref.extractedChars} chars · ${ref.sizeBytes} B")
            } else {
                appendLine("[${ref.id} ${ref.name}] UNREADABLE: ${ref.error}")
            }
        }
        appendLine()
        appendLine("Document purposes:")
        for (p in purposes) appendLine("[${p.refId} ${p.docName}] ${p.purpose}")
        appendLine()
        appendLine("Consolidated requirements (duplicates merged; every source kept):")
        if (consolidated.isEmpty()) appendLine("(none extracted)")
        consolidated.forEachIndexed { i, r -> appendLine("${i + 1}. ${r.text} ${r.sources.joinToString(" ")}") }
        appendLine()
        appendLine("Conflicts (recorded, never silently resolved; source priority = earlier reference unless the user states otherwise):")
        if (conflicts.isEmpty()) appendLine("(none detected)")
        for (c in conflicts) appendLine("- ${c.subject}: \"${c.valueA}\" ${c.sourceA} VS \"${c.valueB}\" ${c.sourceB}")
        appendLine()
        appendLine("Document dependencies:")
        if (dependencies.isEmpty()) appendLine("(none detected)")
        for (d in dependencies) appendLine("- [${d.fromRef} ${d.fromDoc}] → ${d.toDoc} · evidence: \"${d.evidence}\"")
        appendLine()
        appendLine("Acceptance criteria:")
        appendLine("- Every executed requirement traces to at least one [ref-N name] citation above.")
        appendLine("- No requirement disappears: raw lines were consolidated, not dropped.")
        appendLine("- Each recorded conflict is resolved explicitly before the affected step executes.")
        focus?.takeIf { it.isNotBlank() }?.let {
            appendLine()
            appendLine("Focus: ${it.take(300)}")
        }
    }

    companion object {
        val SUPPORTED_EXTENSIONS = setOf("pdf", "docx", "xlsx", "csv", "json", "md", "markdown", "html", "htm", "txt", "zip")

        private val STOP_SUBJECTS = setOf("http", "https", "note", "notes", "e g", "i e")

        fun tokenize(text: String): List<String> =
            text.lowercase(Locale.US)
                .split(Regex("[^\\p{L}\\p{Nd}]+"))
                .filter { it.length >= 3 }

        fun normalize(line: String): String =
            line.lowercase(Locale.US)
                .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
                .trim()

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
