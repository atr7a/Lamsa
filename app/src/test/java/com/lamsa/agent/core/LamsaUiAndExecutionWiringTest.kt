package com.lamsa.agent.core

import com.lamsa.agent.mcp.BadgeStatus
import com.lamsa.agent.mcp.LiveToolBadgeEvent
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import com.lamsa.agent.ui.chat.LiveReasoningUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LamsaUiAndExecutionWiringTest {

    @Test
    fun slashCommandTokenIsDistinguishedFromPlainText() {
        val slash = GitHubSkillSourceRegistry.parseSlashInvocation("/android-audit check gradle build")
        assertTrue(slash != null && slash.isStructuredCommand)
        assertEquals("/android-audit", slash!!.rawCommand)
        assertEquals("check gradle build", slash.remainingPrompt)

        val plain = GitHubSkillSourceRegistry.parseSlashInvocation("normal message about /slash inside text")
        assertFalse(plain != null)
    }

    @Test
    fun liveReasoningStateTracksThinkingAndMcpBadgesCleanly() {
        val badges = listOf(
            LiveToolBadgeEvent(
                callId = "c1",
                sourceLabel = "MCP · Context7",
                actionSummary = "Jetpack Compose docs",
                status = BadgeStatus.COMPLETED,
            ),
            LiveToolBadgeEvent(
                callId = "c2",
                sourceLabel = "Drive · Lamsa Backups",
                actionSummary = "Sync encrypted snapshot",
                status = BadgeStatus.RUNNING,
            ),
        )
        val uiState = LiveReasoningUiState(
            isThinkingActive = true,
            thinkingText = "Resolving docs via Context7 and syncing encrypted backup...",
            elapsedSeconds = 2.4,
            activeToolBadges = badges,
        )
        assertTrue(uiState.isThinkingActive)
        assertEquals(2, uiState.activeToolBadges.size)
        assertEquals("MCP · Context7", uiState.activeToolBadges[0].sourceLabel)
    }
}
