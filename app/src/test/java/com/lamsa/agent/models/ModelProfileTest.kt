package com.lamsa.agent.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProfileTest {

    @Test
    fun `id uses auth mode for non-compatible providers`() {
        assertEquals("API_KEY|gpt-6.1-terra", ModelProfiles.id("API_KEY", "", "gpt-6.1-terra"))
        assertEquals("API_KEY|gpt-6.1-terra", ModelProfiles.id("api_key", "  ", " gpt-6.1-terra "))
    }

    @Test
    fun `id uses trimmed base url for compatible providers`() {
        assertEquals(
            "https://openrouter.ai/api/v1|m",
            ModelProfiles.id("COMPATIBLE", "https://openrouter.ai/api/v1/", "m"),
        )
        assertEquals("COMPATIBLE|m", ModelProfiles.id("COMPATIBLE", "   ", "m"))
    }

    @Test
    fun `secretSlot slugs the id and rejects blank`() {
        assertEquals("model_profile_key_https_openrouter_ai_api_v1_m", ModelProfiles.secretSlot("https://openrouter.ai/api/v1|m"))
        assertEquals("model_profile_key_api_key_gpt_6_1_terra", ModelProfiles.secretSlot("API_KEY|gpt-6.1-terra"))
        assertNull(ModelProfiles.secretSlot("///"))
        assertNull(ModelProfiles.secretSlot(""))
    }

    @Test
    fun `serialize parse round trip`() {
        val profiles = listOf(
            ModelProfile(id = "API_KEY|m1", label = "My R1", baseUrl = "https://x/v1", temperature = 0.4f, effort = "high", maxTokens = 1024, systemPrompt = "be terse"),
            ModelProfile(id = "COMPATIBLE|m2"),
        )
        val raw = ModelProfiles.serialize(profiles)
        assertEquals(profiles, ModelProfiles.parse(raw))
    }

    @Test
    fun `parse tolerates corrupt and blank input`() {
        assertTrue(ModelProfiles.parse(null).isEmpty())
        assertTrue(ModelProfiles.parse("  ").isEmpty())
        assertTrue(ModelProfiles.parse("not json at all").isEmpty())
        assertTrue(ModelProfiles.parse("{\"id\": 1}").isEmpty())
    }

    @Test
    fun `parse ignores unknown keys`() {
        val raw = """[{"id":"API_KEY|m","futureField":true}]"""
        assertEquals(listOf(ModelProfile(id = "API_KEY|m")), ModelProfiles.parse(raw))
    }

    @Test
    fun `upsert replaces by id and stays sorted`() {
        val a = ModelProfile(id = "b|1")
        val b = ModelProfile(id = "a|1")
        val c = ModelProfile(id = "c|1")
        val replaced = ModelProfile(id = "b|1", temperature = 0.9f)
        val result = ModelProfiles.upsert(listOf(a, b, c), replaced)
        assertEquals(listOf(b, replaced, c), result)
        assertEquals(3, result.size)
    }

    @Test
    fun `upsert appends unknown ids`() {
        val result = ModelProfiles.upsert(emptyList(), ModelProfile(id = "z|9"))
        assertEquals(listOf(ModelProfile(id = "z|9")), result)
    }

    @Test
    fun `remove drops only the target id`() {
        val list = listOf(ModelProfile(id = "a|1"), ModelProfile(id = "b|1"))
        assertEquals(listOf(ModelProfile(id = "b|1")), ModelProfiles.remove(list, "a|1"))
        assertEquals(list, ModelProfiles.remove(list, "missing|0"))
    }

    @Test
    fun `find matches by provider and model`() {
        val target = ModelProfile(id = "API_KEY|m1", effort = "low")
        val list = listOf(ModelProfile(id = "API_KEY|m2"), target)
        assertEquals(target, ModelProfiles.find(list, "API_KEY", "", "m1"))
        assertNull(ModelProfiles.find(list, "API_KEY", "", "m404"))
        assertNull(ModelProfiles.find(emptyList(), "API_KEY", "", "m1"))
        assertFalse(ModelProfiles.find(list, "API_KEY", "", "m1")!!.systemPrompt.isNotBlank())
        assertTrue(target.effort == "low")
    }
}
