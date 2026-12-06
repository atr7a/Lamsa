package com.lamsa.agent.chat

import com.lamsa.agent.files.MultimodalAttachmentLimits
import com.lamsa.agent.files.PathAccessPlan
import com.lamsa.agent.files.RestrictedPathAccessResolver
import com.lamsa.agent.mcp.BadgeStatus
import com.lamsa.agent.mcp.LiveToolBadgeEvent
import com.lamsa.agent.mcp.MassiveMcpCatalog
import com.lamsa.agent.models.InferenceRequestConfig
import com.lamsa.agent.models.MultiProviderPayloadBuilder
import com.lamsa.agent.models.ProviderPreset
import com.lamsa.agent.models.ThinkingStreamParser
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.OperationRisk
import com.lamsa.agent.policy.PolicyDecision
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.policy.ZeroPlaceboCapabilityEnforcer
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import com.lamsa.agent.skills.ParsedSlashCommandToken
import com.lamsa.agent.ui.chat.LiveReasoningUiState

/**
 * Coordinates live streaming reasoning, real-time MCP/tool status badges,
 * structured `/` slash skill commands, capability enforcement, and multimodal/path routing
 * on the active `lamsa/unified-sovereign` branch.
 */
class SovereignSessionCoordinator(
    private val streamParser: ThinkingStreamParser = ThinkingStreamParser(),
) {
    private var thinkingBuffer = StringBuilder()
    private var answerBuffer = StringBuilder()
    private val toolBadges = LinkedHashMap<String, LiveToolBadgeEvent>()

    var activeSlashCommand: ParsedSlashCommandToken? = null
        private set

    fun beginTurn(
        rawUserInput: String,
        initialBadges: List<LiveToolBadgeEvent> = emptyList(),
    ): LiveReasoningUiState {
        streamParser.reset()
        thinkingBuffer = StringBuilder()
        answerBuffer = StringBuilder()
        toolBadges.clear()

        activeSlashCommand = GitHubSkillSourceRegistry.parseSlashInvocation(rawUserInput)
        for (badge in initialBadges) {
            toolBadges[badge.callId] = badge
        }

        return currentUiState(isThinkingActive = true, elapsedSeconds = 0.0)
    }

    fun onStreamChunk(
        contentChunk: String = "",
        reasoningChunk: String = "",
        elapsedSeconds: Double = 0.0,
    ): Pair<LiveReasoningUiState, String> {
        val delta = streamParser.consume(contentChunk = contentChunk, reasoningChunk = reasoningChunk)
        if (delta.thinkingDelta.isNotEmpty()) {
            thinkingBuffer.append(delta.thinkingDelta)
        }
        if (delta.answerDelta.isNotEmpty()) {
            answerBuffer.append(delta.answerDelta)
        }
        return currentUiState(isThinkingActive = true, elapsedSeconds = elapsedSeconds) to answerBuffer.toString()
    }

    fun upsertToolBadge(event: LiveToolBadgeEvent, elapsedSeconds: Double = 0.0): LiveReasoningUiState {
        toolBadges[event.callId] = event
        return currentUiState(isThinkingActive = true, elapsedSeconds = elapsedSeconds)
    }

    fun finishTurn(elapsedSeconds: Double = 0.0): Pair<LiveReasoningUiState, String> {
        val tail = streamParser.flush()
        if (tail.thinkingDelta.isNotEmpty()) {
            thinkingBuffer.append(tail.thinkingDelta)
        }
        if (tail.answerDelta.isNotEmpty()) {
            answerBuffer.append(tail.answerDelta)
        }
        return currentUiState(isThinkingActive = false, elapsedSeconds = elapsedSeconds) to answerBuffer.toString()
    }

    fun cancelTurn(elapsedSeconds: Double = 0.0): LiveReasoningUiState {
        streamParser.reset()
        for ((id, badge) in toolBadges.entries.toList()) {
            if (badge.status == BadgeStatus.RUNNING) {
                toolBadges[id] = badge.copy(status = BadgeStatus.DENIED, detailSnippet = "Stopped by user")
            }
        }
        return currentUiState(isThinkingActive = false, elapsedSeconds = elapsedSeconds)
    }

    fun clearSlashCommand() {
        activeSlashCommand = null
    }

    fun buildFilteredToolNames(
        allCandidateTools: List<String>,
        enabledCapabilities: Set<ToolCapability>,
        includeAutoMcpTools: Boolean = true,
    ): List<String> {
        val enabledBuiltIns = ZeroPlaceboCapabilityEnforcer.filterEnabledTools(
            allToolNames = allCandidateTools,
            enabledCapabilities = enabledCapabilities,
        )
        if (!includeAutoMcpTools) return enabledBuiltIns
        val autoMcpIds = MassiveMcpCatalog.autoEnabledServers().map { it.id }
        return (enabledBuiltIns + autoMcpIds).distinct()
    }

    fun guardToolExecution(
        toolName: String,
        level: AutonomyLevel,
        enabledCapabilities: Set<ToolCapability>,
        risk: OperationRisk = OperationRisk.READ_ONLY,
    ): PolicyDecision =
        ZeroPlaceboCapabilityEnforcer.guardExecution(
            toolName = toolName,
            level = level,
            enabledCapabilities = enabledCapabilities,
            risk = risk,
        )

    fun buildProviderRequestJson(
        config: InferenceRequestConfig,
        systemPrompt: String,
        userPrompt: String,
        toolNames: List<String> = emptyList(),
        stream: Boolean = true,
    ): String {
        val effectiveSystem = activeSlashCommand?.let { cmd ->
            buildString {
                append(systemPrompt)
                append("\n[ACTIVE_SLASH_COMMAND]: ")
                append(cmd.rawCommand)
            }
        } ?: systemPrompt

        val effectiveUser = activeSlashCommand?.let { cmd ->
            if (cmd.remainingPrompt.isNotBlank()) cmd.remainingPrompt else userPrompt
        } ?: userPrompt

        return MultiProviderPayloadBuilder.buildChatPayload(
            config = config,
            systemPrompt = effectiveSystem,
            userPrompt = effectiveUser,
            stream = stream,
            toolNames = toolNames,
        ).toString()
    }

    fun validateAttachmentsAndResolvePath(
        documentCount: Int,
        imageCount: Int,
        audioVideoCount: Int,
        requestedPath: String? = null,
        hasSafPermission: Boolean = false,
        shizukuAvailable: Boolean = false,
    ): Pair<Result<Unit>, PathAccessPlan?> {
        val batchCheck = MultimodalAttachmentLimits.validateBatchCounts(
            documentCount = documentCount,
            imageCount = imageCount,
            audioVideoCount = audioVideoCount,
        )
        val pathPlan = requestedPath?.takeIf { it.isNotBlank() }?.let { path ->
            RestrictedPathAccessResolver.resolveAccessPlan(
                requestedPath = path,
                hasSafPermission = hasSafPermission,
                hasMediaStoreAccess = true,
                shizukuAvailable = shizukuAvailable,
            )
        }
        return batchCheck to pathPlan
    }

    fun currentUiState(isThinkingActive: Boolean, elapsedSeconds: Double): LiveReasoningUiState =
        LiveReasoningUiState(
            isThinkingActive = isThinkingActive,
            thinkingText = thinkingBuffer.toString(),
            elapsedSeconds = elapsedSeconds,
            activeToolBadges = toolBadges.values.toList(),
            autoCollapseWhenDone = true,
        )
}
