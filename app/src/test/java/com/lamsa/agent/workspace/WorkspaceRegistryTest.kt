package com.lamsa.agent.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Stage 5: the project workspace registry — real files, atomic metadata writes, safe deletes. */
class WorkspaceRegistryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private var seq = 0
    private lateinit var root: File

    private fun registry(): WorkspaceRegistry {
        root = tmp.newFolder("workspaces-${seq++}")
        return WorkspaceRegistry(root)
    }

    @Test
    fun `create persists real metadata and a files directory`() {
        val reg = registry()
        val ws = reg.create("Website redesign", "Client X site", "Always answer in Arabic and keep budget figures exact.")
        assertNotNull(ws)
        val dir = File(root, ws!!.id)
        assertTrue(dir.isDirectory)
        assertTrue(File(dir, "project.json").isFile)
        assertTrue(File(dir, "files").isDirectory)
        assertEquals("Website redesign", reg.get(ws.id)?.name)
        assertEquals("Client X site", reg.get(ws.id)?.description)
    }

    @Test
    fun `blank name is refused`() {
        assertNull(registry().create("   "))
        assertNull(registry().create(""))
    }

    @Test
    fun `list sorts most recently updated first`() {
        val timestamps = listOf(100L, 200L, 300L).iterator()
        root = tmp.newFolder("workspaces-${seq++}")
        val reg = WorkspaceRegistry(root) { timestamps.next() }
        val a = reg.create("Alpha")!!
        val b = reg.create("Beta")!!
        reg.update(a.id, instructions = "changed later")
        val names = reg.list().map { it.name }
        assertEquals(listOf("Alpha", "Beta"), names)
        assertEquals(2, reg.count())
        assertNotNull(b)
    }

    @Test
    fun `update edits fields and bumps updatedAt, keeping id stable`() {
        val reg = registry()
        val ws = reg.create("Draft", "old", "old instructions")!!
        val updated = reg.update(ws.id, name = "Final", description = "new", instructions = "new rules")!!
        assertEquals(ws.id, updated.id)
        assertEquals("Final", updated.name)
        assertEquals("new", updated.description)
        assertEquals("new rules", updated.instructions)
        assertTrue(updated.updatedAt >= ws.updatedAt)
        assertEquals("Final", reg.get(ws.id)?.name)
    }

    @Test
    fun `update with a blank name is refused and does not wipe the old one`() {
        val reg = registry()
        val ws = reg.create("Keep me")!!
        assertNull(reg.update(ws.id, name = "   "))
        assertEquals("Keep me", reg.get(ws.id)?.name)
    }

    @Test
    fun `delete removes the whole directory and only inside the root`() {
        val reg = registry()
        val ws = reg.create("Doomed")!!
        File(reg.filesDir(ws.id)!!, "report.txt").writeText("data")
        assertTrue(reg.delete(ws.id))
        assertFalse(File(root, ws.id).exists())
        assertNull(reg.get(ws.id))
        assertFalse(reg.delete(ws.id))
    }

    @Test
    fun `path traversal ids never resolve or delete`() {
        val reg = registry()
        reg.create("Safe")!!
        assertNull(reg.get("../other"))
        assertFalse(reg.delete("../other"))
        assertFalse(reg.delete(".."))
        assertNull(reg.get(""))
    }

    @Test
    fun `a corrupt project file is skipped by list and reads as null`() {
        val reg = registry()
        val ws = reg.create("Good")!!
        File(root, "broken").mkdirs()
        File(root, "broken/project.json").writeText("{ not json")
        assertEquals(listOf("Good"), reg.list().map { it.name })
        assertNotNull(ws)
    }

    @Test
    fun `unknown ids read as null and filesDir stays null for them`() {
        val reg = registry()
        assertNull(reg.get("no-such-id"))
        assertNull(reg.filesDir("no-such-id"))
    }

    @Test
    fun `scopedMemories keeps global plus the active workspace and never another workspace`() {
        val global = memory(id = 1, workspaceId = null)
        val projectA = memory(id = 2, workspaceId = "ws-a")
        val projectB = memory(id = 3, workspaceId = "ws-b")
        val all = listOf(global, projectA, projectB)

        assertEquals(listOf(global), WorkspaceRegistry.scopedMemories(all, null))
        assertEquals(listOf(global, projectA), WorkspaceRegistry.scopedMemories(all, "ws-a"))
        assertEquals(listOf(global, projectB), WorkspaceRegistry.scopedMemories(all, "ws-b"))
    }

    private fun memory(id: Long, workspaceId: String?) = com.lamsa.agent.memory.Memory(
        id = id,
        text = "fact $id",
        kind = com.lamsa.agent.memory.MemoryKind.ME,
        confidence = com.lamsa.agent.memory.Confidence.SURE,
        createdAt = 0L,
        updatedAt = 0L,
        workspaceId = workspaceId,
    )
}
