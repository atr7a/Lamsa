package com.lamsa.agent.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Phase 3: three attached documents must become ONE task context — real ingestion with checksums,
 * chunking + budgeted retrieval, duplicate-requirement consolidation, contradiction recording,
 * dependency mapping, and a source-cited unified specification. Directive §5.5 stress test shape.
 */
class MultiFileIntelligenceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val engine = MultiFileIntelligence(reader = { file -> file.readText() })

    private fun writeDoc(name: String, body: String): File = tmp.newFile(name).apply { writeText(body) }

    @Test
    fun threeDocumentsIngestAsOneContextWithStableRefsAndChecksums() {
        val a = writeDoc("master.md", "# Master spec\n\n- Build an on-device agent\n- Keep TaskLedger checkpoints\n")
        val b = writeDoc("ui.md", "# UI spec\n\n- Composer stays available during execution\n")
        val c = writeDoc("live.md", "# Live spec\n\n- Voice sessions pass through the tool executor\n")
        val corpus = engine.ingest(listOf(a, b, c))
        assertEquals(3, corpus.okDocs.size)
        assertEquals("ref-1", corpus.okDocs[0].id)
        assertEquals("ref-3", corpus.okDocs[2].id)
        assertTrue(corpus.okDocs.all { it.sha256.length == 64 })
        assertTrue(corpus.okDocs.all { it.extractedChars > 0 })
        assertEquals(corpus.okDocs[0].sha256, engine.ingest(listOf(a)).refs.first().sha256)
    }

    @Test
    fun extractionFailureIsRecordedNotSilent() {
        val good = writeDoc("good.md", "- A real requirement line for the analysis\n")
        val missing = File(tmp.root, "ghost.md")
        val corpus = engine.ingest(listOf(good, missing))
        assertEquals(2, corpus.refs.size)
        assertFalse(corpus.refs[1].ok)
        assertEquals("File not found", corpus.refs[1].error)
        assertTrue(corpus.refs[0].ok)
    }

    @Test
    fun unsupportedFormatIsRejectedWithReason() {
        val binary = writeDoc("blob.exe", "MZ fake binary")
        val corpus = engine.ingest(listOf(binary))
        assertFalse(corpus.refs[0].ok)
        assertTrue(corpus.refs[0].error!!.contains("Unsupported format"))
    }

    @Test
    fun largeDocumentIsChunkedWithOverlapAndNoLoss() {
        val paragraph = "K".repeat(400)
        val body = (1..8).joinToString("\n\n") { "$paragraph part $it" }
        val big = writeDoc("big.md", body)
        val corpus = engine.ingest(listOf(big))
        assertTrue(corpus.chunks.size >= 3)
        val joined = corpus.chunks.joinToString("") { it.text }
        assertTrue("no paragraph may be dropped", joined.contains("part 1") && joined.contains("part 8"))
        for (i in 1 until corpus.chunks.size) {
            assertTrue(corpus.chunks[i].index == i)
            assertTrue(corpus.chunks[i].refId == corpus.okDocs[0].id)
        }
    }

    @Test
    fun retrievalReturnsTheMostRelevantChunkWithCitation() {
        val a = writeDoc("alpha.md", "# Alpha\n\n- The database must use SQLite FTS5 for retrieval\n")
        val b = writeDoc("beta.md", "# Beta\n\n- The VPN layer must expose a truthful tunnel state\n")
        val corpus = engine.ingest(listOf(a, b))
        val hits = engine.retrieve(corpus, "FTS5 retrieval database", maxChunks = 2)
        assertTrue(hits.isNotEmpty())
        assertEquals("ref-1", hits.first().chunk.refId)
        val hits2 = engine.retrieve(corpus, "VPN tunnel truthful", maxChunks = 2)
        assertEquals("ref-2", hits2.first().chunk.refId)
    }

    @Test
    fun duplicateRequirementsAcrossFilesAreConsolidatedKeepingAllSources() {
        val a = writeDoc("master.md", "- Use anthropics/skills SKILL.md as the skill format\n- Keep TaskLedger checkpoints\n")
        val b = writeDoc("ui.md", "- Keep TaskLedger checkpoints\n- Composer must remain reachable during runs\n")
        val analysis = engine.analyze(listOf(a, b))
        val checkpoint = analysis.consolidated.filter { it.text.contains("TaskLedger checkpoints") }
        assertEquals(1, checkpoint.size)
        assertEquals(2, checkpoint.first().sources.size)
        assertTrue(analysis.spec.contains("duplicates merged"))
    }

    @Test
    fun contradictionsAreRecordedWithBothSourcesNeverSilentlyResolved() {
        val a = writeDoc("spec-v1.md", "- Timeout: 30 seconds\n- Keep retries bounded\n")
        val b = writeDoc("spec-v2.md", "- Timeout: 90 seconds\n- Keep retries bounded\n")
        val analysis = engine.analyze(listOf(a, b))
        assertEquals(1, analysis.conflicts.size)
        val conflict = analysis.conflicts.first()
        assertEquals("timeout", conflict.subject)
        assertEquals("30 seconds", conflict.valueA)
        assertEquals("90 seconds", conflict.valueB)
        assertTrue(conflict.sourceA.contains("spec-v1.md"))
        assertTrue(conflict.sourceB.contains("spec-v2.md"))
        assertTrue(analysis.spec.contains("never silently resolved"))
    }

    @Test
    fun sameValueInTwoFilesIsNotAConflict() {
        val a = writeDoc("one.md", "- Timeout: 30 seconds\n")
        val b = writeDoc("two.md", "- Timeout: 30 seconds\n")
        val analysis = engine.analyze(listOf(a, b))
        assertTrue(analysis.conflicts.isEmpty())
    }

    @Test
    fun documentsReferencingEachOtherProduceDependencyEdges() {
        val a = writeDoc("master-plan.md", "- Follow the visual rules defined in ui-prompt.md\n")
        val b = writeDoc("ui-prompt.md", "- The visual system follows the approved tokens\n")
        val analysis = engine.analyze(listOf(a, b))
        assertTrue(analysis.dependencies.any { it.fromDoc == "master-plan.md" && it.toDoc == "ui-prompt.md" })
        assertNotNull(analysis.dependencies.first().evidence)
    }

    @Test
    fun unifiedSpecKeepsSourceCitationsAndAcceptanceCriteria() {
        val a = writeDoc("master.md", "- Build an on-device agent with tool execution\n")
        val b = writeDoc("live.md", "- Live voice must pass through the tool executor\n")
        val analysis = engine.analyze(listOf(a, b), focus = "integrated rollout plan")
        assertTrue(analysis.spec.contains("[ref-1 master.md]"))
        assertTrue(analysis.spec.contains("[ref-2 live.md]"))
        assertTrue(analysis.spec.contains("Acceptance criteria"))
        assertTrue(analysis.spec.contains("sha256="))
        assertTrue(analysis.spec.contains("Focus: integrated rollout plan"))
        assertTrue(analysis.spec.contains("traces to at least one"))
    }

    @Test
    fun pdfDocxXlsxRoundtripThroughTheRealFormatters() {
        val pdf = File(tmp.root, "doc.pdf")
        val docx = File(tmp.root, "doc.docx")
        val xlsx = File(tmp.root, "sheet.xlsx")
        pdf.writeBytes(com.lamsa.agent.tools.DocumentFormatTool.buildSimplePdf("Stress PDF", "Phase three stress body for the reader"))
        docx.writeBytes(com.lamsa.agent.tools.DocumentFormatTool.buildDocx("Stress DOCX", "DOCX requirement: keep tables safe"))
        xlsx.writeBytes(com.lamsa.agent.tools.DocumentFormatTool.buildXlsx("name,phase\npdf,3\ndocx,3"))
        val fmtEngine = MultiFileIntelligence(reader = { file ->
            when (file.extension.lowercase()) {
                "pdf" -> com.lamsa.agent.tools.DocumentFormatTool.readSimplePdfText(file.readBytes())
                "docx" -> com.lamsa.agent.tools.DocumentFormatTool.readDocxText(file)
                "xlsx" -> com.lamsa.agent.tools.DocumentFormatTool.readXlsxText(file)
                else -> file.readText()
            }
        })
        val corpus = fmtEngine.ingest(listOf(pdf, docx, xlsx))
        assertTrue(corpus.refs[0].ok)
        assertTrue(corpus.refs[1].ok)
        assertTrue(corpus.refs[2].ok)
        assertTrue(corpus.refs[0].extractedChars > 0)
        assertTrue(corpus.refs[1].extractedChars > 0)
        assertTrue(corpus.refs[2].extractedChars > 0)
        assertTrue(fmtEngine.retrieve(corpus, "tables safe", maxChunks = 1).first().chunk.refId == "ref-2")
    }

    @Test
    fun directiveStyleThreeDocumentStressProducesOneIntegratedSpecification() {
        val master = writeDoc(
            "LAMSA_MASTER_PLAN.md",
            "# Master plan\n\n- The agent must verify every tool result\n- TaskLedger must survive process death\n- Phase order is mandatory\n",
        )
        val ui = writeDoc(
            "LAMSA_UI_PROMPT.md",
            "# UI\n\n- Planning UI must never obstruct the composer\n- TaskLedger must survive process death\n- Reference: LAMSA_MASTER_PLAN.md\n",
        )
        val live = writeDoc(
            "LAMSA_LIVE_SPEC.md",
            "# Live\n\n- No audio recording by default\n- Live tool calls pass the policy gates\n",
        )
        val analysis = engine.analyze(listOf(master, ui, live), focus = "integrated implementation plan")
        assertEquals(3, analysis.refs.count { it.ok })
        assertTrue(analysis.consolidated.any { it.text.contains("TaskLedger must survive process death") && it.sources.size == 2 })
        assertTrue(analysis.dependencies.any { it.fromDoc == "LAMSA_UI_PROMPT.md" && it.toDoc == "LAMSA_MASTER_PLAN.md" })
        assertTrue(analysis.spec.contains("UNIFIED EXECUTION SPECIFICATION"))
        assertFalse(analysis.spec.contains("everything is fixed"))
    }
}
