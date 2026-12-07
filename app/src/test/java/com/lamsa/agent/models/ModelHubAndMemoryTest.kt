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
        store.add(1L, "Phone battery was 78 percent", listOf("device", "battery"), 100L)
        store.add(2L, "Favorite coffee is espresso", listOf("food"), 200L)
        store.add(3L, "Focus profile was enabled", listOf("focus"), 300L)

        val recalled = store.autoRecall("check phone battery", excludeChatId = 4L, limit = 3)
        assertTrue(recalled.isNotEmpty())
        assertEquals(1L, recalled.first().chatId)

        val json = store.exportMemoriesJson()
        assertTrue(json.contains("78 percent"))

        store.recordAudit("device_status", "Battery 78%", 4L, 500L)
        val jsonl = store.exportAuditJsonl()
        assertTrue(jsonl.contains("\"toolName\":\"device_status\""))

        val deleted = store.bulkDeleteAll()
        assertEquals(3, deleted)
        assertEquals(0, store.size())
    }

    @Test fun appCardStoreAndSkillRouterWork() {
        val cards = AppCardStore()
        cards.put(AppCard("com.whatsapp", "WhatsApp", knownShortcuts = mapOf("reply" to "RemoteInput")))
        assertEquals("WhatsApp", cards.get("com.whatsapp")?.appName)
        assertEquals("file_workbench", SkillRouter.match("ابحث عن الملفات المكررة")?.skillId)
    }
}
