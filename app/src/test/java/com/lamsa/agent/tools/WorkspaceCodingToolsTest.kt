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

class WorkspaceCodingToolsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun rangedReadGlobAndRegexSearchUseRealWorkspaceFiles() = runBlocking {
        val root = temp.newFolder("coding")
        File(root, "App.kt").writeText("class App {\n  val version = 1\n  fun start() = Unit\n}\n")
        val executor = SovereignToolKitExecutor(root)

        val ranged = executor.execute(SovereignToolCall("view", mapOf("path" to "App.kt", "start_line" to "2", "end_line" to "3")))
        val glob = executor.execute(SovereignToolCall("glob", mapOf("pattern" to "**/*.kt")))
        val grep = executor.execute(SovereignToolCall("grep", mapOf("pattern" to "version\\s*=\\s*1")))

        assertTrue(ranged.success)
        assertTrue(ranged.output.contains("2:   val version = 1"))
        assertTrue(ranged.output.contains("3:   fun start() = Unit"))
        assertTrue(glob.output.contains("App.kt"))
        assertTrue(grep.output.contains("App.kt:2"))
    }

    @Test
    fun unifiedPatchChangesMultipleFilesAndCreatesRewindArtifacts() = runBlocking {
        val root = temp.newFolder("patch")
        File(root, "A.kt").writeText("old A\n")
        File(root, "B.kt").writeText("old B\n")
        val executor = SovereignToolKitExecutor(root)
        val patch = """
            --- a/A.kt
            +++ b/A.kt
            @@ -1 +1 @@
            -old A
            +new A
            --- a/B.kt
            +++ b/B.kt
            @@ -1 +1 @@
            -old B
            +new B
        """.trimIndent()

        val result = executor.execute(SovereignToolCall("apply_patch", mapOf("patch" to patch)))

        assertTrue(result.output, result.success)
        assertEquals("new A\n", File(root, "A.kt").readText())
        assertEquals("new B\n", File(root, "B.kt").readText())
        assertEquals(2, executor.diffArtifacts.size)
        assertTrue(executor.rewindArtifact(executor.diffArtifacts.first().checkpointId))
        assertEquals("old A\n", File(root, "A.kt").readText())
        assertEquals("old B\n", File(root, "B.kt").readText())
    }

    @Test
    fun rewindRemovesAFileCreatedAfterCheckpoint() = runBlocking {
        val root = temp.newFolder("undo")
        val executor = SovereignToolKitExecutor(root)
        val result = executor.execute(SovereignToolCall("write_file", mapOf("path" to "New.kt", "content" to "class New")))

        assertTrue(result.success)
        assertTrue(File(root, "New.kt").exists())
        assertTrue(executor.rewindArtifact(executor.diffArtifacts.single().checkpointId))
        assertFalse(File(root, "New.kt").exists())
    }

    @Test
    fun patchRejectsWorkspaceTraversal() {
        val root = temp.newFolder("safe")
        val patch = """
            --- a/../outside.txt
            +++ b/../outside.txt
            @@ -1 +1 @@
            -old
            +new
        """.trimIndent()

        val error = runCatching { WorkspacePatchTool(root).apply(patch) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertFalse(File(root.parentFile, "outside.txt").exists())
    }
}
