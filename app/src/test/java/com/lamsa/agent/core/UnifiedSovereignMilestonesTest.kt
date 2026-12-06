package com.lamsa.agent.core

import com.lamsa.agent.perception.InteractionLevel
import com.lamsa.agent.perception.SixLevelInteractionRouter
import com.lamsa.agent.perception.VisionGroundingEngine
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.OperationRisk
import com.lamsa.agent.policy.PolicyDecision
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer
import com.lamsa.agent.skills.DynamicSlashCommandRegistry
import com.lamsa.agent.tools.MediaDownloadTool
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnifiedSovereignMilestonesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun zeroPlaceboEnforcerBlocksDisabledToolsAndAllowsEnabledTools() {
        val enabled = setOf(ToolCapability.FILE_WORKBENCH, ToolCapability.DEVICE_CONTEXT)
        val filtered = ZeroPlaceboCapabilityEnforcer.filterEnabledTools(
            listOf("read_file", "shizuku_exec", "lan_http", "device_status"),
            enabled,
        )
        assertEquals(listOf("read_file", "device_status"), filtered)

        // OFF switch -> BLOCKED_DISABLED
        assertEquals(
            PolicyDecision.BLOCKED_DISABLED,
            ZeroPlaceboCapabilityEnforcer.guardExecution("shizuku_exec", AutonomyLevel.FULL_POWER_USER, enabled),
        )
        // ON switch -> ALLOW for READ_ONLY
        assertEquals(
            PolicyDecision.ALLOW,
            ZeroPlaceboCapabilityEnforcer.guardExecution("read_file", AutonomyLevel.FULL_POWER_USER, enabled, risk = OperationRisk.READ_ONLY),
        )
        // Financial/Destructive ALWAYS require confirmation even when ON
        assertEquals(
            PolicyDecision.REQUIRE_CONFIRMATION,
            ZeroPlaceboCapabilityEnforcer.guardExecution("read_file", AutonomyLevel.FULL_POWER_USER, enabled, risk = OperationRisk.FINANCIAL),
        )
    }

    @Test fun mediaDownloadToolDownloadsFileOverHttpAndSanitizesName() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("fake-mp4-binary-content"))
            val dir = temp.newFolder("downloads")
            val tool = MediaDownloadTool(dir, OkHttpClient())
            val res = tool.downloadDirect(server.url("/clip.mp4").toString(), "../bad name!.mp4")
            assertTrue(res.success)
            assertNotNull(res.filePath)
            assertTrue(File(res.filePath!!).exists())
            assertFalse(res.filePath!!.contains(".."))
        } finally {
            server.shutdown()
        }
    }

    @Test fun dynamicSlashRegistryMergesBuiltInAndCustomSkillMarkdown() {
        val skillsDir = temp.newFolder("dyn_skills")
        File(skillsDir, "repo-proof").apply { mkdirs() }.let { dir ->
            File(dir, "SKILL.md").writeText("---\nname: repo-proof\ndescription: Verify repo builds\ntriggers: proof\n---\nRun tests.")
        }
        val registry = DynamicSlashCommandRegistry(skillsDir)
        val matches = registry.filterByPrefix("/repo")
        assertEquals(1, matches.size)
        assertEquals("/repo-proof", matches.first().command)
        assertTrue(matches.first().isCustomSkill)
        assertTrue(registry.filterByPrefix("/download").any { it.command == "/download_media" })
    }

    @Test fun sixLevelRouterEscalatesCleanlyAcrossAllTiers() {
        // Level 1: Direct Intent
        assertEquals(InteractionLevel.DIRECT_INTENT, SixLevelInteractionRouter.route(directIntentAvailable = true).level)

        // Level 2: Accessibility Bounds
        val a11y = listOf(VisionGroundingEngine.UiNodeBounds("ok", "Continue", 100, 100, 300, 200))
        val l2 = SixLevelInteractionRouter.route(accessibilityNodes = a11y, targetLabel = "Continue")
        assertEquals(InteractionLevel.ACCESSIBILITY_BOUNDS, l2.level)
        assertEquals(200, l2.tapX)

        // Level 4: Set-of-Mark Grid
        val l4 = SixLevelInteractionRouter.route(fallbackGridCell = "D6", screenWidth = 800, screenHeight = 1000)
        assertEquals(InteractionLevel.SET_OF_MARK_GRID, l4.level)

        // Level 5: Auto-Zoom 2x on missed tap
        val l5 = SixLevelInteractionRouter.route(fallbackGridCell = "D6", screenWidth = 800, screenHeight = 1000, previousTapMissed = true)
        assertEquals(InteractionLevel.AUTO_ZOOM_2X, l5.level)
        assertNotNull(l5.zoomCrop)

        // Level 6: Human Takeover on CAPTCHA
        assertEquals(InteractionLevel.HUMAN_TAKEOVER, SixLevelInteractionRouter.route(requiresHumanAuthOrCaptcha = true).level)
    }
}
