package com.lamsa.agent.app

import com.lamsa.agent.mcp.MassiveMcpCatalog
import com.lamsa.agent.models.ProviderCatalog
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
        assertEquals("http://192.168.1.10:3001/v1/", urls["FreeLLMAPI (LAN router)"])
        assertEquals("https://freellmapi.co/models.html", CompatibleEndpoints.FREELLMAPI_CATALOG_URL)
        assertEquals("https://crowllm.com/v1/", urls["CrowLLM"])
        assertEquals("https://api.experientiallabs.ai/v1/", urls["Experiential Labs"])
        assertNotNull(urls["Fireworks AI"])
        assertNotNull(urls["DeepInfra"])
    }

    @Test
    fun modelHubIncludesFreeAggregatorAndMajorGateways() {
        val ids = ProviderCatalog.presets.associateBy { it.id }
        assertNotNull(ids["freellmapi"])
        assertTrue(ids.getValue("freellmapi").baseUrl.startsWith("http://192.168.1.10:3001/"))
        assertNotNull(ids["openrouter"])
        assertNotNull(ids["groq"])
        assertNotNull(ids["cerebras"])
        assertNotNull(ids["github_models"])
        assertTrue(ProviderCatalog.presets.size >= 25)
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
