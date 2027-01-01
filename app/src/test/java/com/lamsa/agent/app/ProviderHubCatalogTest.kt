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
        assertEquals(
            "https://github.com/Srvankit/freellmapi/blob/main/docs/en/providers/01-supported-platforms.md",
            CompatibleEndpoints.FREELLMAPI_PROVIDER_SOURCE_URL,
        )
        assertEquals("https://crowllm.com/v1/", urls["CrowLLM"])
        assertEquals("https://api.experientiallabs.ai/v1/", urls["Experiential Labs"])
        assertEquals("https://api.b.ai/v1/", urls["B.AI"])
        assertEquals("https://api.anyapi.ai/v1/", urls["AnyAPI"])
        assertEquals("https://api.kilo.ai/api/gateway/v1/", urls["Kilo Gateway"])
        assertEquals("https://router.bynara.id/v1/", urls["NaraRouter"])
        assertEquals("https://api.longcat.chat/openai/v1/", urls["LongCat"])
        assertNotNull(urls["Fireworks AI"])
        assertNotNull(urls["DeepInfra"])
        assertTrue(CompatibleEndpoints.PRESETS.size > 40)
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
        assertEquals(
            "FreeLLMAPI (self-hosted router; 34 free providers / 635 endpoints)",
            ids.getValue("freellmapi").displayName,
        )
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
