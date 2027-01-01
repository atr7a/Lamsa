package com.lamsa.agent.tools

import com.lamsa.agent.core.SovereignToolCall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StitchToolsAndDiffTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun executorReadsEditsSearchesRewindsRunsCmdAndLegacyTools() = runBlocking {
        val root = temp.newFolder("proj")
        val kt = File(root, "App.kt").apply { writeText("class App {\n  val version = 1\n}\n") }
        File(root, "photo_vacation.jpg").writeBytes(byteArrayOf(1, 2, 3))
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
        assertFalse(exec.execute(SovereignToolCall("run_command", mapOf("cmd" to "rm -rf /"))).success)

        // 6. Migrated legacy tools (Tidy files, Find photos, Device/Workspace summary)
        val listFiles = exec.execute(SovereignToolCall("list_workspace_files"))
        assertTrue(listFiles.success)
        assertTrue(listFiles.output.contains("App.kt"))

        val photos = exec.execute(SovereignToolCall("find_media_files", mapOf("query" to "vacation")))
        assertTrue(photos.success)
        assertTrue(photos.output.contains("photo_vacation.jpg"))

        val summary = exec.execute(SovereignToolCall("summarize_device_context"))
        assertTrue(summary.success)
        assertTrue(summary.output.contains("Tracked files:"))

        // A read-only inspection ignores legacy write flags; writing has a separate tool.
        val filesBeforeSummary = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path }.toSet()
        val folderRead = exec.execute(
            SovereignToolCall("summarize_folder", mapOf("path" to ".", "limit" to "5", "write" to "true")),
        )
        assertTrue(folderRead.success)
        assertTrue(folderRead.output.contains("Largest files"))
        assertFalse(folderRead.output.contains("SUMMARY_FILE"))
        assertEquals(filesBeforeSummary, root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path }.toSet())

        val folderWrite = exec.execute(SovereignToolCall("write_folder_summary", mapOf("path" to ".", "limit" to "5")))
        assertTrue(folderWrite.success)
        assertTrue(folderWrite.output.contains("SUMMARY_FILE:"))
        assertTrue(root.walkTopDown().any { it.name.startsWith("folder-summary-") && it.extension == "md" })
        assertTrue(exec.folderSummaryArtifacts.single().contents.contains("Largest files"))
        assertTrue(exec.folderSummaryArtifacts.single().relativePath in folderWrite.output)
    }

    @Test fun slashSkillsExpandToRealLlmDirectivesAndInspectArchives() = runBlocking {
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
        assertTrue(exec.expandSlashSkillPrompt("/research Jetpack Compose").contains("Jetpack Compose"))
        assertTrue(exec.expandSlashSkillPrompt("/translate Hello").contains("Hello"))
        assertTrue(exec.expandSlashSkillPrompt("/fix crash").contains("edit_file"))

        val rev = exec.execute(SovereignToolCall("inspect_archive", mapOf("path" to "sample.jar")))
        assertTrue(rev.success)
        assertTrue(rev.output.contains("DEX files: 1"))
    }
}
