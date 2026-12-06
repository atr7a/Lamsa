package com.lamsa.agent.core

import com.lamsa.agent.coding.LiveTerminalSession
import com.lamsa.agent.coding.TerminalRunStatus
import com.lamsa.agent.perception.SetOfMarkGridEngine
import com.lamsa.agent.skills.SkillInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LamsaUpgradePackTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun skillInstallerSavesDualStorageAndBlocksTraversal() {
        val primary = temp.newFolder("primary_skills")
        val mirror = temp.newFolder("mirror_skills")
        val installer = SkillInstaller(primary, mirror)

        val md = """
            ---
            name: ux-self-tester
            description: Automated UX audit skill
            triggers: audit, اختبار ذاتي
            ---
            # Instructions
            Run full UX audit.
        """.trimIndent()

        val result = installer.installMarkdown(md)
        assertEquals("ux-self-tester", result.skill.name)
        assertTrue(File(primary, "ux-self-tester/SKILL.md").exists())
        assertTrue(File(mirror, "ux-self-tester/SKILL.md").exists())
        assertEquals(1, installer.listInstalled().size)

        var blocked = false
        try {
            SkillInstaller.sanitizeSkillName("../evil")
        } catch (_: IllegalArgumentException) {
            blocked = true
        }
        assertTrue(blocked)
    }

    @Test fun liveTerminalStreamsOutputRedactsSecretsAndExportsLog() {
        val dir = temp.newFolder("term")
        val session = LiveTerminalSession()
        val res = session.runCommand(dir, listOf("echo", "BOT_TOKEN=123456:ABCDEF ok"))
        assertEquals(TerminalRunStatus.DONE, res.status)
        assertEquals(0, res.exitCode)
        assertFalse(res.lines.joinToString("\n").contains("123456:ABCDEF"))
        assertTrue(res.lines.joinToString("\n").contains("[REDACTED]"))

        val log = session.exportLog(dir)
        assertTrue(log.exists())
        assertTrue(log.readText().contains("[REDACTED]"))
    }

    @Test fun setOfMarkGridResolvesExactCellCenterAndAutoZoom2x() {
        val pt = SetOfMarkGridEngine.cellToPixelCenter("D6", screenWidth = 800, screenHeight = 1000)
        assertNotNull(pt)
        assertEquals(350, pt!!.x)
        assertEquals(550, pt.y)

        val crop = SetOfMarkGridEngine.computeAutoZoomCrop(pt, screenWidth = 800, screenHeight = 1000, zoomFactor = 2.0f)
        assertEquals(400, crop.width)
        assertEquals(500, crop.height)
    }
}
