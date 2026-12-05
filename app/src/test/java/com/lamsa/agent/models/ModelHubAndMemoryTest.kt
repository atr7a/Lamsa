package com.lamsa.agent.models

import com.lamsa.agent.memory.CrossChatEpisodicStore
import com.lamsa.agent.skills.AppCard
import com.lamsa.agent.skills.AppCardStore
import com.lamsa.agent.skills.SkillRouter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelHubAndMemoryTest {
    @Test fun providerCatalogContainsAllRequiredPresets() {
        for (id in listOf("openai", "claude", "gemini", "deepseek", "grok", "openrouter", "groq", "dashscope", "zhipu", "huggingface", "ollama_lan", "lmstudio_lan", "local_gguf")) {
            assertNotNull("Missing preset $id", ProviderCatalog.byId(id))
        }
    }

    @Test fun roleBasedRouterFailsOverAutomatically() = runTest {
        val router = RoleBasedModelRouter(
            mapOf(
                AgentModelRole.VISION_GROUNDING to RoleModelAssignment("dashscope", listOf("zhipu", "gemini")),
            ),
        )
        val (winner, value) = router.executeWithFailover(AgentModelRole.VISION_GROUNDING) { provider ->
            if (provider == "dashscope") error("429 rate limited")
            "ok:$provider"
        }
        assertEquals("zhipu", winner)
        assertEquals("ok:zhipu", value)
    }

    @Test fun episodicStoreAutoRecallsExportsJsonAndBulkDeletes() {
        val store = CrossChatEpisodicStore()
        store.add(1L, "Router admin IP is 192.168.1.1 on channel 11", listOf("router", "wifi"), 100L)
        store.add(2L, "Favorite coffee is espresso", listOf("food"), 200L)
        store.add(3L, "Wi-Fi password note stored safely", listOf("wifi"), 300L)

        val recalled = store.autoRecall("check router wifi channel", excludeChatId = 4L, limit = 3)
        assertTrue(recalled.isNotEmpty())
        assertEquals(1L, recalled.first().chatId)

        val json = store.exportMemoriesJson()
        assertTrue(json.contains("192.168.1.1"))

        store.recordAudit("lan_ping", "OK: 4ms", 4L, 500L)
        val jsonl = store.exportAuditJsonl()
        assertTrue(jsonl.contains("\"toolName\":\"lan_ping\""))

        val deleted = store.bulkDeleteAll()
        assertEquals(3, deleted)
        assertEquals(0, store.size())
    }

    @Test fun appCardStoreAndSkillRouterWork() {
        val cards = AppCardStore()
        cards.put(AppCard("com.whatsapp", "WhatsApp", knownShortcuts = mapOf("reply" to "RemoteInput")))
        assertEquals("WhatsApp", cards.get("com.whatsapp")?.appName)
        assertEquals("lan_router_admin", SkillRouter.match("افحص الراوتر 192.168.1.1")?.skillId)
    }
}
