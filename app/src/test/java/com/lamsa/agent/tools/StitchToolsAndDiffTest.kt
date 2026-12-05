package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StitchToolsAndDiffTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun executorReadsEditsSearchesRewindsAndRunsSandboxedCommands() = runBlocking {
        val root = temp.newFolder("proj")
        val kt = File(root, "App.kt").apply { writeText("class App {\n  val version = 1\n}\n") }
        val exec = SovereignToolKitExecutor(root)

        // 1. read_file
        val read = exec.execute(SovereignToolCall("read_file", mapOf("path" to "App.kt")))
        assertTrue(read.success)
        assertTrue(read.output.contains("version = 1"))

        // 2. edit_file + automatic ShadowCheckpoint + DiffArtifact
        val edit = exec.execute(
            SovereignToolCall(
                "edit_file",
                mapOf("path" to "App.kt", "old_text" to "version = 1", "new_text" to "version = 2"),
            ),
        )
        assertTrue(edit.success)
        assertEquals(1, exec.diffArtifacts.size)
        val artifact = exec.diffArtifacts.first()
        assertEquals("App.kt", artifact.relativePath)
        assertTrue(kt.readText().contains("version = 2"))

        // 3. search_workspace (regex)
        val search = exec.execute(SovereignToolCall("search_workspace", mapOf("regex" to "version\\s*=\\s*2")))
        assertTrue(search.success)
        assertTrue(search.output.contains("App.kt:2:"))

        // 4. Instant Rewind via ShadowCheckpoint
        assertTrue(exec.rewindArtifact(artifact.checkpointId))
        assertTrue(kt.readText().contains("version = 1"))

        // 5. Sandboxed run_command
        val echo = exec.execute(SovereignToolCall("run_command", mapOf("cmd" to "echo lamsa-ok")))
        assertTrue(echo.success)
        assertEquals("lamsa-ok", echo.output)

        val blocked = exec.execute(SovereignToolCall("run_command", mapOf("cmd" to "rm -rf /")))
        assertFalse(blocked.success)
    }

    @Test fun slashSkillsHandleResearchTranslateReverseAndFix() {
        val root = temp.newFolder("skills_ws")
        File(root, "Main.kt").writeText("fun hello() = 42\n")
        val jar = File(root, "sample.jar")
        ZipOutputStream(jar.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("dex".toByteArray())
            zos.closeEntry()
        }

        val exec = SovereignToolKitExecutor(root)
        assertNotNull(exec.handleSlashSkill("/research Jetpack Compose"))
        assertNotNull(exec.handleSlashSkill("/translate Hello"))
        val rev = exec.handleSlashSkill("/reverse sample.jar")
        assertNotNull(rev)
        assertTrue(rev!!.contains("DEX files: 1"))
        assertNotNull(exec.handleSlashSkill("/fix build error"))
    }
}
