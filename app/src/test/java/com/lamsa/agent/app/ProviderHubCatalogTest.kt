package com.lamsa.agent.app

import com.lamsa.agent.mcp.MassiveMcpCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHubCatalogTest {
    @Test
    fun customOpenAiCompatibleUrlsAreNormalized() {
        val parsed = CompatibleEndpoints.parse("https://api.experientiallabs.ai/v1/chat/completions")
        assertTrue(parsed is CompatibleEndpoints.Parsed.Ok)
        assertEquals("https://api.experientiallabs.ai/v1/", (parsed as CompatibleEndpoints.Parsed.Ok).baseUrl)
    }

    @Test
    fun requestedProviderPresetsArePresent() {
        val urls = CompatibleEndpoints.PRESETS.associate { it.name to it.baseUrl }
        assertEquals("https://freellmapi.co/v1/", urls["FreeLLMAPI"])
        assertEquals("https://crowllm.com/v1/", urls["CrowLLM"])
        assertEquals("https://api.experientiallabs.ai/v1/", urls["Experiential Labs"])
        assertNotNull(urls["Fireworks AI"])
        assertNotNull(urls["DeepInfra"])
    }

    @Test
    fun officialRemoteMcpCatalogEntriesAreNotSelfHostedPlaceholders() {
        val ids = MassiveMcpCatalog.entries.associateBy { it.id }
        listOf("remote_notion", "remote_supabase", "remote_stripe", "remote_atlassian", "remote_cloudflare").forEach { id ->
            val entry = ids[id]
            assertNotNull("Missing catalog entry: $id", entry)
            assertTrue("$id must be a real remote URL", entry!!.canConnectFromApp)
            assertTrue("$id must require user authorization", entry.requiresAuth)
            assertTrue("$id must not auto-enable", !entry.autoEnabled)
        }
    }
}
