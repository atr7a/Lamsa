package com.lamsa.agent.core

import com.lamsa.agent.chat.SovereignSessionCoordinator
import com.lamsa.agent.files.PathResolutionStrategy
import com.lamsa.agent.mcp.BadgeStatus
import com.lamsa.agent.mcp.LiveToolBadgeEvent
import com.lamsa.agent.models.InferenceRequestConfig
import com.lamsa.agent.models.ProviderPreset
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.OperationRisk
import com.lamsa.agent.policy.PolicyDecision
import com.lamsa.agent.policy.ToolCapability
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SovereignSessionCoordinatorTest {

    @Test
    fun fullTurnCoordinatesSlashPillLiveThinkingBadgesAndProviderPayload() {
        val coord = SovereignSessionCoordinator()
        val startState = coord.beginTurn(
            rawUserInput = "/context7 inspect compose state",
            initialBadges = listOf(
                LiveToolBadgeEvent(
                    callId = "b1",
                    sourceLabel = "MCP · Context7",
                    actionSummary = "Query library docs",
                    status = BadgeStatus.RUNNING,
                ),
            ),
        )
        assertTrue(startState.isThinkingActive)
        assertNotNull(coord.activeSlashCommand)
        assertEquals("/context7", coord.activeSlashCommand?.rawCommand)

        val (midState, partialAnswer) = coord.onStreamChunk(
            contentChunk = "<think>Checking docs first</think>Use rememberSaveable",
            elapsedSeconds = 1.8,
        )
        assertTrue(midState.thinkingText.contains("Checking docs first"))
        assertEquals("Use rememberSaveable", partialAnswer)

        val updatedState = coord.upsertToolBadge(
            LiveToolBadgeEvent(
                callId = "b1",
                sourceLabel = "MCP · Context7",
                actionSummary = "Query library docs",
                status = BadgeStatus.COMPLETED,
            ),
            elapsedSeconds = 2.1,
        )
        assertEquals(BadgeStatus.COMPLETED, updatedState.activeToolBadges.first().status)

        val rawJson = coord.buildProviderRequestJson(
            config = InferenceRequestConfig(
                preset = ProviderPreset.NVIDIA_NIM,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "meta/llama-3.3-70b-instruct",
            ),
            systemPrompt = "Base system",
            userPrompt = "fallback",
            toolNames = listOf("read_file"),
        )
        val jsonObj = JSONObject(rawJson)
        assertTrue(jsonObj.getJSONArray("messages").getJSONObject(0).getString("content").contains("/context7"))
        assertEquals("inspect compose state", jsonObj.getJSONArray("messages").getJSONObject(1).getString("content"))

        val (doneState, _) = coord.finishTurn(elapsedSeconds = 2.5)
        assertFalse(doneState.isThinkingActive)

        coord.clearSlashCommand()
        assertNull(coord.activeSlashCommand)
    }

    @Test
    fun coordinatorEnforcesZeroPlaceboAndValidatesAttachmentsAndRestrictedPaths() {
        val coord = SovereignSessionCoordinator()
        val enabled = setOf(ToolCapability.FILE_WORKBENCH)

        val blocked = coord.guardToolExecution(
            toolName = "shizuku_exec",
            level = AutonomyLevel.FULL_POWER_USER,
            enabledCapabilities = enabled,
            risk = OperationRisk.READ_ONLY,
        )
        assertEquals(PolicyDecision.BLOCKED_DISABLED, blocked)

        val (batchResult, pathPlan) = coord.validateAttachmentsAndResolvePath(
            documentCount = 20,
            imageCount = 20,
            audioVideoCount = 5,
            requestedPath = "/storage/emulated/0/Android/data/com.lamsa.agent/files",
            hasSafPermission = false,
            shizukuAvailable = true,
        )
        assertTrue(batchResult.isSuccess)
        assertNotNull(pathPlan)
        assertEquals(PathResolutionStrategy.MEDIA_STORE, pathPlan?.primaryStrategy)
    }
}
