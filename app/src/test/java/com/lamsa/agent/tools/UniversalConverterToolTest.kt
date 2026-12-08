package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.policy.CapabilityAccessGate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UniversalConverterToolTest {

    private val fakeCtx = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    private fun newWorkspace(): File = Files.createTempDirectory("lamsa-wp9").toFile()

    private fun gate(enabled: Boolean = true) = CapabilityAccessGate(
        extendedEnabledProvider = { enabled },
    )

    @Test
    fun txtToHtmlAndBack() {
        val ws = newWorkspace()
        val source = File(ws, "ملف عربي.txt").apply { writeText("# عنوان\nسطر أول\n- عنصر 1\n- عنصر 2\n", Charsets.UTF_8) }
        val html = DocumentConverter.convert(source, "html")
        assertEquals("ملف عربي.html", html.name)
        val text = html.readText(Charsets.UTF_8)
        assertTrue(text.contains("<h1>عنوان</h1>"))
        assertTrue(text.contains("<li>عنصر 1</li>"))
        assertTrue(text.contains("</ul>"))
        val back = DocumentConverter.readText(html)
        assertTrue(back.contains("سطر أول"))
        assertTrue(back.contains("عنصر 2"))
    }

    @Test
    fun csvToXlsxAndBack() {
        val ws = newWorkspace()
        val csv = File(ws, "data.csv").apply { writeText("name,age\nAli,30\n", Charsets.UTF_8) }
        val xlsx = DocumentConverter.convert(csv, "xlsx")
        assertEquals("xlsx", xlsx.extension)
        val back = DocumentConverter.readText(xlsx)
        assertTrue(back.contains("name"))
        assertTrue(back.contains("30"))
    }

    @Test
    fun txtToPdfAndDocx() {
        val ws = newWorkspace()
        val source = File(ws, "note.txt").apply { writeText("Hello Lamsa\nSecond line", Charsets.UTF_8) }
        val pdf = DocumentConverter.convert(source, "pdf")
        assertEquals("%PDF", pdf.readBytes().decodeToString(0, 4))
        val docx = DocumentConverter.convert(source, "docx")
        assertTrue(DocumentFormatTool.readDocxText(docx).contains("Hello Lamsa"))
    }

    @Test
    fun mdToEpubAndReadBack() {
        val ws = newWorkspace()
        val md = File(ws, "book.md").apply { writeText("# فصل 1\nمحتوى عربي\n", Charsets.UTF_8) }
        val epub = DocumentConverter.convert(md, "epub")
        assertEquals("epub", epub.extension)
        val text = DocumentConverter.readEpubText(epub)
        assertTrue(text.contains("فصل 1"))
        assertTrue(text.contains("محتوى عربي"))
    }

    @Test
    fun zipCreateExtractWithArabicNames() {
        val ws = newWorkspace()
        val dir = File(ws, "src").apply { mkdirs() }
        File(dir, "ملف.txt").writeText("محتوى", Charsets.UTF_8)
        File(dir, "code.kt").writeText("val x = 1")
        val archive = File(ws, "pack.zip")
        ArchiveEngine.createZip(listOf(dir), archive)
        val dest = File(ws, "out")
        val extracted = ArchiveEngine.extractZip(archive, dest)
        assertEquals(2, extracted.size)
        assertEquals("محتوى", File(dest, "src/ملف.txt").readText(Charsets.UTF_8))
        assertEquals("val x = 1", File(dest, "src/code.kt").readText(Charsets.UTF_8))
    }

    @Test
    fun tarRoundTrip() {
        val ws = newWorkspace()
        val dir = File(ws, "proj").apply { mkdirs() }
        File(dir, "ملف عربي.md").writeText("# عنوان", Charsets.UTF_8)
        val archive = File(ws, "pack.tar")
        ArchiveEngine.createTar(listOf(dir), archive)
        val extracted = ArchiveEngine.extractTar(archive, File(ws, "out"))
        assertEquals(1, extracted.size)
        assertEquals("# عنوان", extracted.single().readText(Charsets.UTF_8))
    }

    @Test
    fun gzipRoundTrip() {
        val ws = newWorkspace()
        val source = File(ws, "log.txt").apply { writeText("line1\nline2\n") }
        val gz = ArchiveEngine.gzipFile(source, File(ws, "log.txt.gz"))
        val back = ArchiveEngine.gunzipFile(gz, File(ws, "out"))
        assertEquals("line1\nline2\n", back.readText(Charsets.UTF_8))
    }

    @Test
    fun zipSlipIsBlocked() {
        val ws = newWorkspace()
        val archive = File(ws, "evil.zip")
        java.util.zip.ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("../../evil.txt"))
            zip.write("bad".toByteArray())
            zip.closeEntry()
        }
        val result = runCatching { ArchiveEngine.extractZip(archive, File(ws, "out")) }
        assertTrue(result.isFailure)
        assertFalse(File(ws.parentFile, "evil.txt").exists())
    }

    @Test
    fun convertFileToolEndToEnd() = runTest {
        val ws = newWorkspace()
        File(ws, "doc.txt").writeText("# T\nbody", Charsets.UTF_8)
        val tool = ConversionToolModule(ws, gate())
        val result = tool.run(
            ConversionToolModule.TOOL_CONVERT,
            buildJsonObject {
                put("path", "doc.txt")
                put("to", "html")
            },
            fakeCtx,
        )
        assertTrue(result.output.startsWith("OK:"))
        assertTrue(File(ws, "doc.html").isFile)
    }

    @Test
    fun archiveToolCreateAndExtract() = runTest {
        val ws = newWorkspace()
        File(ws, "a.txt").writeText("alpha", Charsets.UTF_8)
        File(ws, "b.txt").writeText("beta", Charsets.UTF_8)
        val tool = ConversionToolModule(ws, gate())
        val created = tool.run(
            ConversionToolModule.TOOL_ARCHIVE,
            buildJsonObject {
                put("action", "create")
                put("paths", "a.txt,b.txt")
                put("archive", "bundle.zip")
            },
            fakeCtx,
        )
        assertTrue(created.output.startsWith("OK:"))
        assertTrue(File(ws, "bundle.zip").isFile)

        val extracted = tool.run(
            ConversionToolModule.TOOL_ARCHIVE,
            buildJsonObject {
                put("action", "extract")
                put("archive", "bundle.zip")
                put("dest_dir", "unpacked")
            },
            fakeCtx,
        )
        assertTrue(extracted.output.startsWith("OK:"))
        assertEquals("alpha", File(ws, "unpacked/a.txt").readText(Charsets.UTF_8))
        assertEquals("beta", File(ws, "unpacked/b.txt").readText(Charsets.UTF_8))
    }

    @Test
    fun archiveToolJsonArrayPaths() = runTest {
        val ws = newWorkspace()
        File(ws, "one.txt").writeText("1")
        File(ws, "two.txt").writeText("2")
        val tool = ConversionToolModule(ws, gate())
        val result = tool.run(
            ConversionToolModule.TOOL_ARCHIVE,
            buildJsonObject {
                put("action", "create")
                putJsonArray("paths") {
                    add("one.txt")
                    add("two.txt")
                }
                put("archive", "both.tar")
            },
            fakeCtx,
        )
        assertTrue(result.output.startsWith("OK:"))
        val extracted = ArchiveEngine.extractTar(File(ws, "both.tar"), File(ws, "out"))
        assertEquals(2, extracted.size)
    }

    @Test
    fun deniedGateBlocksTools() = runTest {
        val ws = newWorkspace()
        val tool = ConversionToolModule(ws, gate(enabled = false))
        val result = tool.run(
            ConversionToolModule.TOOL_CONVERT,
            buildJsonObject { put("path", "x.txt"); put("to", "md") },
            fakeCtx,
        )
        assertTrue(result.output.startsWith("ERROR:"))
    }
}
