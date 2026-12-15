package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WorkspaceCheckpointManagerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `checkpoint restores modified files to initial state and deletes newly created files`() {
        val baseDir = tmp.newFolder("appfiles")
        val workspaceDir = tmp.newFolder("workspace")
        val existingFile = File(workspaceDir, "Main.kt").apply {
            writeText("fun main() = println(\"v1\")\n", Charsets.UTF_8)
        }
        val newFile = File(workspaceDir, "Generated.kt")

        val mgr = WorkspaceCheckpointManager(baseDir)
        val session = mgr.beginSession("Update Main and add Generated")

        // Edit existingFile twice during the same run; first snapshot must win.
        session.snapshotBeforeModify(existingFile, "demo/Main.kt")
        existingFile.writeText("fun main() = println(\"v2\")\n", Charsets.UTF_8)
        session.snapshotBeforeModify(existingFile, "demo/Main.kt")
        existingFile.writeText("fun main() = println(\"v3\")\n", Charsets.UTF_8)

        // Create a brand new file after snapshotting.
        session.snapshotBeforeModify(newFile, "demo/Generated.kt")
        newFile.writeText("object Generated\n", Charsets.UTF_8)

        assertEquals(2, session.touchedCount())
        assertEquals("Main.kt +1", session.summaryText())

        val restored = mgr.restore(session.checkpointId)
        assertNotNull(restored)
        assertEquals(1, restored!!.restoredFiles)
        assertEquals(1, restored.deletedNewFiles)
        assertEquals("fun main() = println(\"v1\")\n", existingFile.readText(Charsets.UTF_8))
        assertFalse(newFile.exists())
        assertTrue(mgr.loadManifest(session.checkpointId) != null)
    }
}
