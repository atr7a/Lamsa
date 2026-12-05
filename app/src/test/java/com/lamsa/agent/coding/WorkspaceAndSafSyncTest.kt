package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WorkspaceAndSafSyncTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSafMirror(
        private val hasGit: Boolean = false,
        initialFiles: Map<String, ByteArray> = emptyMap(),
    ) : SafMirrorAdapter {
        val files = initialFiles.toMutableMap()
        override fun hasExternalGitDirectory(): Boolean = hasGit
        override fun listRelativeFiles(): List<SafFileEntry> =
            files.entries.map { SafFileEntry(it.key, it.value.size.toLong()) }
        override fun readBytes(relativePath: String): ByteArray? = files[relativePath]
        override fun writeBytes(relativePath: String, content: ByteArray) {
            files[relativePath] = content
        }
    }

    @Test
    fun workspaceBlocksTraversalAndAppliesLamsaIgnore() {
        val manager = PosixWorkspaceManager(tempFolder.newFolder("workspaces"))
        val handle = manager.openOrCreate("chat-42")

        assertTrue(handle.lamsaMemoryFile.exists())
        assertTrue(handle.ignoreFile.exists())

        assertTrue(manager.shouldIgnore(handle, "node_modules/pkg/index.js", 120))
        assertTrue(manager.shouldIgnore(handle, ".env", 40))
        assertTrue(manager.shouldIgnore(handle, "secrets/prod.pem", 500))
        assertTrue(manager.shouldIgnore(handle, "video.mp4", 30L * 1024L * 1024L))
        assertFalse(manager.shouldIgnore(handle, "src/Main.kt", 1024))

        var blocked = false
        try {
            manager.resolveSafe(handle, "../../etc/passwd")
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected path traversal to throw SecurityException", blocked)
    }

    @Test
    fun safSyncRespectsExternalGitAndDetectsConcurrentConflicts() {
        val manager = PosixWorkspaceManager(tempFolder.newFolder("ws-sync"))
        val handle = manager.openOrCreate("repo-1")
        val saf = FakeSafMirror(
            hasGit = true,
            initialFiles = mapOf(
                "src/App.kt" to "fun main() = println(\"v1\")".toByteArray(),
                ".git/HEAD" to "ref: refs/heads/main".toByteArray(),
                "node_modules/a.js" to "module.exports = {}".toByteArray(),
            ),
        )
        val sync = SafGitSync(manager)

        val pull = sync.pullFromSaf(handle, saf)
        assertTrue(pull.externalGitReadOnly)
        assertEquals(listOf("src/App.kt"), pull.filesCopied)
        assertTrue(pull.filesSkippedIgnored.contains(".git/HEAD"))
        assertTrue(pull.filesSkippedIgnored.contains("node_modules/a.js"))

        // Simulate concurrent edits: external app edits App.kt while Lamsa also edits it
        saf.writeBytes("src/App.kt", "fun main() = println(\"desktop-edit\")".toByteArray())
        val localFile = manager.resolveSafe(handle, "src/App.kt")
        localFile.writeText("fun main() = println(\"lamsa-edit\")")

        val push = sync.pushToSaf(handle, saf)
        assertEquals(1, push.conflicts.size)
        assertEquals("src/App.kt", push.conflicts.first().relativePath)
        // External file must NOT be silently overwritten
        assertEquals("fun main() = println(\"desktop-edit\")", String(saf.readBytes("src/App.kt")!!))
    }

    @Test
    fun shadowCheckpointRewindsEditedAndAddedFiles() {
        val manager = PosixWorkspaceManager(tempFolder.newFolder("ws-cp"))
        val handle = manager.openOrCreate("cp-test")
        val checkpoints = ShadowCheckpointManager(manager)

        val mainFile = manager.resolveSafe(handle, "src/Main.kt").apply {
            parentFile?.mkdirs()
            writeText("val version = 1")
        }
        val cpId = checkpoints.createCheckpoint(handle, "before_refactor")

        // Mutate existing file and add a broken file
        mainFile.writeText("val version = 999 // broken")
        val extraFile = manager.resolveSafe(handle, "src/Broken.kt").apply { writeText("oops") }

        assertTrue(checkpoints.rewind(handle, cpId))
        assertEquals("val version = 1", mainFile.readText())
        assertFalse(extraFile.exists())
    }
}
