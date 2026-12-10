package com.lamsa.agent.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Pure-JVM tests for the DriveSyncCenter snapshot/apply file logic. The Drive REST calls themselves
 * need a device (DEVICE_TEST_REQUIRED): real OAuth round trip, real upload/download and
 * restore-after-reinstall are documented in docs/KNOWN_LIMITATIONS.md.
 */
class DriveSyncCenterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `skills snapshot reads every installed skill directory`() {
        val root = tmp.newFolder("vault")
        writeSkill(root, "pdf-master", "Read PDFs well")
        writeSkill(root, "web-research", "Search the web")
        File(root, "empty-dir").mkdirs() // no SKILL.md -> ignored

        val snapshot = DriveSyncCenter.skillsSnapshot(root)

        assertEquals(2, snapshot.size)
        assertEquals("Read PDFs well", snapshot["pdf-master"])
        assertEquals("Search the web", snapshot["web-research"])
    }

    @Test
    fun `apply skills roundtrip writes the same files back`() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        writeSkill(from, "pdf-master", "Read PDFs well")
        writeSkill(from, "web-research", "Search the web")

        val applied = DriveSyncCenter.applySkills(to, DriveSyncCenter.skillsSnapshot(from))

        assertEquals(2, applied)
        assertEquals("Read PDFs well", File(File(to, "pdf-master"), "SKILL.md").readText())
        assertEquals("Search the web", File(File(to, "web-research"), "SKILL.md").readText())
    }

    @Test
    fun `apply skills rejects traversal and unsafe slugs without escaping the vault`() {
        val root = tmp.newFolder("vault2")
        val outside = File(tmp.root, "outside")
        outside.mkdirs()

        val applied = DriveSyncCenter.applySkills(
            root,
            mapOf(
                "../evil" to "escaped?",
                "a/b" to "nested?",
                "" to "blank?",
                "good-slug" to "fine",
            ),
        )

        assertEquals(1, applied)
        assertTrue(File(File(root, "good-slug"), "SKILL.md").isFile)
        assertEquals("fine", File(File(root, "good-slug"), "SKILL.md").readText())
        // Nothing was written outside the vault root.
        assertTrue(outside.listFiles().isNullOrEmpty())
        assertFalse(File(tmp.root, "evil/SKILL.md").exists())
    }

    @Test
    fun `restore outcome carries its fields unchanged`() {
        val ok = RestoreOutcome(true, "Restored 2 skill(s)", 2)
        val fail = RestoreOutcome(false, "wrong passphrase", 0)
        assertTrue(ok.ok)
        assertEquals(2, ok.skillsApplied)
        assertFalse(fail.ok)
        assertEquals("wrong passphrase", fail.message)
        assertEquals(0, fail.skillsApplied)
    }

    private fun writeSkill(root: File, slug: String, body: String) {
        val dir = File(root, slug)
        dir.mkdirs()
        File(dir, "SKILL.md").writeText(body)
    }
}
