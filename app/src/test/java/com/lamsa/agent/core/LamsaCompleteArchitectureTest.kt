package com.lamsa.agent.core

import com.lamsa.agent.files.MultimodalAttachmentLimits
import com.lamsa.agent.files.PathResolutionStrategy
import com.lamsa.agent.files.RestrictedPathAccessResolver
import com.lamsa.agent.mcp.MassiveMcpCatalog
import com.lamsa.agent.models.InferenceRequestConfig
import com.lamsa.agent.models.MultiProviderPayloadBuilder
import com.lamsa.agent.models.ProviderPreset
import com.lamsa.agent.models.ThinkingStreamParser
import com.lamsa.agent.skills.GitHubSkillSourceRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LamsaCompleteArchitectureTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun thinkingStreamParserSeparatesReasoningAndAnswerAndTags() {
        val parser = ThinkingStreamParser()
        val step1 = parser.consume(reasoningChunk = "Checking weather coordinates...")
        assertTrue(step1.thinkingDelta.contains("Checking weather"))
        assertTrue(step1.answerDelta.isEmpty())

        val step2 = parser.consume(contentChunk = "<think>Plan steps</think>Final answer text")
        assertTrue(step2.thinkingDelta.contains("Plan steps"))
        assertTrue(step2.answerDelta.contains("Final answer text"))
    }

    @Test
    fun multiProviderPayloadIncludesOllamaAndOpenAiCompatibleSettings() {
        val ollamaCfg = InferenceRequestConfig(
            preset = ProviderPreset.OLLAMA_LAN,
            baseUrl = "http://192.168.1.50:11434",
            model = "qwen2.5:14b",
            temperature = 0.1,
            reasoningEffort = "high",
            ollamaNumCtx = 16384,
            ollamaKeepAlive = "30m",
        )
        val ollamaPayload: JSONObject = MultiProviderPayloadBuilder.buildChatPayload(
            config = ollamaCfg,
            systemPrompt = "You are Lamsa",
            userPrompt = "Hello",
            stream = true,
        )
        assertEquals("qwen2.5:14b", ollamaPayload.getString("model"))
        assertEquals(16384, ollamaPayload.getJSONObject("options").getInt("num_ctx"))
        assertEquals("30m", ollamaPayload.getString("keep_alive"))
    }

    @Test
    fun massiveMcpCatalogAndSkillSourcesCoverRequestedScale() {
        val servers = MassiveMcpCatalog.allServers()
        assertTrue("Expected 500+ MCP servers in catalog, got ${servers.size}", servers.size >= 500)
        assertTrue(MassiveMcpCatalog.autoEnabledServers().isNotEmpty())

        val sources = GitHubSkillSourceRegistry.allSources()
        assertTrue("Expected ~100 GitHub skill sources, got ${sources.size}", sources.size >= 100)
        assertEquals("anthropics/skills", sources.first().slug)

        val cmd = GitHubSkillSourceRegistry.parseSlashInvocation("/deep-research find kotlin flow operators")
        assertTrue(cmd != null && cmd.isStructuredCommand)
        assertEquals("/deep-research", cmd!!.rawCommand)
        assertEquals("find kotlin flow operators", cmd.remainingPrompt)
    }

    @Test
    fun multimodalBatchLimitsAndRestrictedPathResolverWork() {
        assertTrue(MultimodalAttachmentLimits.validateBatchCounts(20, 20, 20).isSuccess)
        assertTrue(MultimodalAttachmentLimits.validateBatchCounts(21, 5, 1).isFailure)
        assertEquals(
            "extract_ocr_or_caption_fallback",
            MultimodalAttachmentLimits.adaptMediaForModel("png", modelSupportsVision = false, modelSupportsAudioVideo = false),
        )

        val root = temp.newFolder("priv_app")
        val privateDir = GitHubSkillSourceRegistry.preferredPrivateSkillsDir(root)
        assertTrue(privateDir.exists())

        val plan = RestrictedPathAccessResolver.resolveAccessPlan(
            requestedPath = "/storage/emulated/0/Android/data/com.example.target/files",
            hasSafPermission = false,
            hasMediaStoreAccess = true,
            shizukuAvailable = true,
        )
        assertEquals(PathResolutionStrategy.MEDIA_STORE, plan.primaryStrategy)
        assertFalse(plan.fallbackChain.isEmpty())
    }
}
