package com.lamsa.agent.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.lamsa.agent.chat.ChatDbSchema
import com.lamsa.agent.memory.Confidence
import com.lamsa.agent.memory.Memory
import com.lamsa.agent.memory.MemoryKind
import java.sql.DriverManager
import java.io.File

/**
 * Stage 5, package 3: the workspace \u2192 memory \u2192 prompt chain end to end as far as a JVM test can
 * reach \u2014 the real registry on real files, the real schema on real SQLite (JDBC), and the pure
 * scoping/prompt functions the agent path uses. Android-only edges (the running agent loop, the
 * device UI) stay out; they are marked DEVICE_TEST_REQUIRED in the progress doc.
 */
class WorkspaceMemoryIntegrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun connection() = DriverManager.getConnection("jdbc:sqlite::memory:")

    private fun run(db: java.sql.Connection, statements: List<String>) {
        for (sql in statements) db.createStatement().use { it.execute(sql) }
    }

    // ---- promptBlock: what the agent's instructions gain while a workspace is active ----

    @Test
    fun `promptBlock carries name, description and standing instructions`() {
        val block = WorkspaceRegistry.promptBlock(
            ProjectWorkspace(id = "w1", name = "Website redesign", description = "Client X site", instructions = "Always answer in Arabic.", createdAt = 1, updatedAt = 1),
        )!!
        assertTrue(block.contains("Active project workspace: Website redesign"))
        assertTrue(block.contains("About: Client X site"))
        assertTrue(block.contains("Always answer in Arabic."))
    }

    @Test
    fun `promptBlock is null for a blank name and omits empty sections`() {
        assertNull(WorkspaceRegistry.promptBlock(ProjectWorkspace(id = "w", name = "   ", createdAt = 1, updatedAt = 1)))
        val minimal = WorkspaceRegistry.promptBlock(ProjectWorkspace(id = "w", name = "Solo", createdAt = 1, updatedAt = 1))!!
        assertFalse(minimal.contains("About:"))
        assertFalse(minimal.contains("Standing instructions"))
    }

    // ---- the full chain: registry on disk + scopedMemories over the real schema's rows ----

    private fun mem(id: Long, text: String, ws: String?) =
        Memory(id, text, MemoryKind.ME, Confidence.SURE, 1, 1, workspaceId = ws)

    @Test
    fun `registry, real db rows and scopedMemories agree on what each scope sees`() {
        val reg = WorkspaceRegistry(tmp.newFolder("ws"))
        val alpha = reg.create("Alpha", "", "Alpha rules")!!
        val beta = reg.create("Beta")!!

        // Memories land in a real database created by the real schema (what the store does on device).
        val all = connection().use { db ->
            run(db, ChatDbSchema.create)
            db.createStatement().use { s ->
                s.execute("INSERT INTO memories (text, kind, confidence, created_at, updated_at) VALUES ('global fact', 'ME', 'SURE', 1, 1)")
                s.execute("INSERT INTO memories (text, kind, confidence, created_at, updated_at, workspace_id) VALUES ('alpha fact', 'ME', 'SURE', 2, 2, '${alpha.id}')")
                s.execute("INSERT INTO memories (text, kind, confidence, created_at, updated_at, workspace_id) VALUES ('beta fact', 'ME', 'SURE', 3, 3, '${beta.id}')")
            }
            val rows = mutableListOf<Memory>()
            db.createStatement().use { s ->
                s.executeQuery("SELECT id, text, workspace_id FROM memories").use { r ->
                    while (r.next()) rows.add(
                        // getObject is null for a NULL column and the text for a TEXT one (plain JDBC).
                        mem(r.getLong(1), r.getString(2), r.getObject(3) as String?),
                    )
                }
            }
            rows
        }
        assertEquals(3, all.size)

        // No active workspace: only global memories reach the model.
        val none = WorkspaceRegistry.scopedMemories(all, null).map { it.text }
        assertEquals(listOf("global fact"), none)

        // Alpha active: global + Alpha's own \u2014 never Beta's.
        val withAlpha = WorkspaceRegistry.scopedMemories(all, alpha.id).map { it.text }.toSet()
        assertEquals(setOf("global fact", "alpha fact"), withAlpha)

        // Beta active: global + Beta's own \u2014 never Alpha's.
        val withBeta = WorkspaceRegistry.scopedMemories(all, beta.id).map { it.text }.toSet()
        assertEquals(setOf("global fact", "beta fact"), withBeta)
    }

    @Test
    fun `workspace lifecycle keeps files isolated, edits reach the prompt and delete ends the scope`() {
        val reg = WorkspaceRegistry(tmp.newFolder("ws"))
        val ws = reg.create("Project", "", "first rules")!!

        // The workspace's own files directory is real and isolated under the workspace.
        val files = reg.filesDir(ws.id)!!
        File(files, "budget.txt").writeText("5000")
        assertEquals("5000", File(files, "budget.txt").readText())
        assertTrue(files.canonicalPath.startsWith(File(tmp.root, "ws").canonicalPath))

        // Editing the standing instructions is what the agent sees next run.
        reg.update(ws.id, instructions = "second rules")
        assertTrue(WorkspaceRegistry.promptBlock(reg.get(ws.id)!!)!!.contains("second rules"))

        // Deleting the active workspace ends the scope: get() is null, files are gone.
        assertTrue(reg.delete(ws.id))
        assertNull(reg.get(ws.id))
        assertFalse(files.exists())
        // After deletion AgentRunner's get(id) is null, so the next run scopes to global memory only
        // (the stale rows of the deleted workspace can never be served to another project).
        val leftover = listOf(mem(1, "global", null), mem(2, "ghost", ws.id))
        assertEquals(listOf("global"), WorkspaceRegistry.scopedMemories(leftover, reg.get(ws.id)?.id).map { it.text })
    }
}
