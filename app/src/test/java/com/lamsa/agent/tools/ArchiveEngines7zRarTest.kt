package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.policy.CapabilityAccessGate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Stage-3 issue #4 closed: 7z and rar extraction is pure JVM (Commons Compress + xz + junrar),
 * no runtime binary, exercised against committed fixtures.
 */
class ArchiveEngines7zRarTest {

    private val fakeCtx = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    private fun fixture(name: String): File {
        val stream = javaClass.getResourceAsStream("/$name")
            ?: error("missing test resource $name")
        val out = Files.createTempFile("lamsa-archive-", name).toFile()
        stream.use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun newWorkspace(): File = Files.createTempDirectory("lamsa-stage3").toFile()

    @Test
    fun `extracts a 7z archive with an arabic file name and utf-8 content`() {
        val dest = newWorkspace()
        val extracted = ArchiveEngine.extract7z(fixture("sample.7z"), dest)

        assertEquals(2, extracted.size)
        val hello = extracted.first { it.name == "hello.txt" }
        assertTrue(hello.readText(Charsets.UTF_8).contains("7z extraction works"))
        assertTrue("path escape is impossible", extracted.all { it.canonicalPath.startsWith(dest.canonicalPath) })
    }

    @Test
    fun `extracts a rar archive purely in the jvm`() {
        val dest = newWorkspace()
        val extracted = ArchiveEngine.extractRar(fixture("sample.rar"), dest)

        assertTrue("at least one file comes out of the rar fixture", extracted.isNotEmpty())
        assertTrue(extracted.all { it.isFile && it.length() >= 0 })
    }

    @Test
    fun `archive_tool extracts 7z and rar end to end without any binary`() = runTest {
        val ws = newWorkspace()
        val tool = ConversionToolModule(ws, CapabilityAccessGate.fromSets(enabledExtended = setOf(com.lamsa.agent.policy.ExtendedCapability.DOCUMENT_FORMATS, com.lamsa.agent.policy.ExtendedCapability.MEDIA_DOWNLOAD)))

        ws.resolve("t.7z").outputStream().use { javaClass.getResourceAsStream("/sample.7z")!!.copyTo(it) }
        ws.resolve("t.rar").outputStream().use { javaClass.getResourceAsStream("/sample.rar")!!.copyTo(it) }

        val seven = tool.run(
            ConversionToolModule.TOOL_ARCHIVE,
            buildJsonObject { put("action", "extract"); put("archive", "t.7z"); put("dest_dir", "out7z") },
            fakeCtx,
        )
        assertTrue("expected OK, got: ${seven.output}", seven.output.startsWith("OK:"))
        assertTrue(File(ws, "out7z").walkTopDown().any { it.name == "hello.txt" })

        val rar = tool.run(
            ConversionToolModule.TOOL_ARCHIVE,
            buildJsonObject { put("action", "extract"); put("archive", "t.rar"); put("dest_dir", "outRar") },
            fakeCtx,
        )
        assertTrue("expected OK, got: ${rar.output}", rar.output.startsWith("OK:"))
        assertTrue(File(ws, "outRar").walkTopDown().any { it.isFile })
    }
}
