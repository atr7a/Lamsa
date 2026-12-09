package com.lamsa.agent.models

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestModelResolverTest {
    private val catalog = """
        {"models":[
          {"name":"models/gemini-3.8-live","supportedGenerationMethods":["bidiGenerateContent","generateContent"]},
          {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-3.8-pro","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-3.5-flash-preview","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-2.0-flash-legacy","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-2.5-tts","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-2.0-flash","supportedGenerationMethods":["generateContent"]},
          {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]}
        ]}
    """.trimIndent()

    @Test
    fun parseReadsNamesAndMethods() {
        val entries = BestModelCatalog.parse(catalog)
        assertEquals(8, entries.size)
        val live = entries.first { it.name == "models/gemini-3.8-live" }
        assertTrue("bidiGenerateContent" in live.supportedMethods)
    }

    @Test
    fun parseToleratesGarbage() {
        assertEquals(emptyList<ModelCatalogEntry>(), BestModelCatalog.parse("not json"))
        assertEquals(emptyList<ModelCatalogEntry>(), BestModelCatalog.parse("{\"other\":[]}"))
    }

    @Test
    fun textPicksHighestVersionFlashOverPro() {
        val entries = BestModelCatalog.parse(catalog)
        assertEquals("gemini-3.8-flash", BestModelPicker.pick(entries, BestModelPurpose.TEXT))
    }

    @Test
    fun liveVoicePicksTheBidiCapableModel() {
        val entries = BestModelCatalog.parse(catalog)
        assertEquals("gemini-3.8-live", BestModelPicker.pick(entries, BestModelPurpose.LIVE_VOICE))
    }

    @Test
    fun excludedAndUnrelatedModelsAreSkipped() {
        val entries = BestModelCatalog.parse(catalog)
        val picked = BestModelPicker.pick(entries, BestModelPurpose.TEXT)!!
        assertTrue(picked !in listOf("gemini-3.5-flash-preview", "gemini-2.0-flash-legacy", "gemini-2.5-tts"))
        assertEquals("gemini-3.8-flash", picked)
    }

    @Test
    fun onlyExcludedCandidatesStillResolvesSomething() {
        val body = """{"models":[{"name":"models/gemini-9-preview","supportedGenerationMethods":["generateContent"]}]}"""
        val entries = BestModelCatalog.parse(body)
        assertEquals("gemini-9-preview", BestModelPicker.pick(entries, BestModelPurpose.TEXT))
    }

    @Test
    fun purposeWithoutAnyCapableModelIsNull() {
        val body = """{"models":[{"name":"models/gemini-1-embed","supportedGenerationMethods":["embedContent"]}]}"""
        assertNull(BestModelPicker.pick(BestModelCatalog.parse(body), BestModelPurpose.LIVE_VOICE))
    }

    @Test
    fun manualOverrideWinsWithoutAnyCall() = runBlocking {
        var called = false
        val resolver = BestModelResolver(fetch = { called = true; "" })
        val outcome = resolver.best("key", BestModelPurpose.TEXT, manual = "my-model")
        assertEquals("my-model", outcome.model)
        assertNull(outcome.reason)
        assertTrue(!called)
    }

    @Test
    fun fetchFailureSurfacesTheReason() = runBlocking {
        val resolver = BestModelResolver(fetch = { throw java.io.IOException("offline") })
        val outcome = resolver.best("key", BestModelPurpose.TEXT)
        assertNull(outcome.model)
        assertEquals("offline", outcome.reason)
    }

    @Test
    fun freshCacheCoversAFetchFailure() = runBlocking {
        var now = 1_000_000L
        val resolver = BestModelResolver(fetch = { throw java.io.IOException("offline") }, nowMs = { now })
        val cached = "gemini-3.8-flash" to now
        now += BestModelResolver.DAY_MS / 2
        val fresh = resolver.best("key", BestModelPurpose.TEXT, cached = cached)
        assertEquals("gemini-3.8-flash", fresh.model)
        now += BestModelResolver.DAY_MS
        val stale = resolver.best("key", BestModelPurpose.TEXT, cached = cached)
        assertNull(stale.model)
    }

    @Test
    fun emptyKeyIsReportedNotSilent() = runBlocking {
        val resolver = BestModelResolver(fetch = { "" })
        val outcome = resolver.best("", BestModelPurpose.TEXT)
        assertNull(outcome.model)
        assertTrue(outcome.reason!!.isNotEmpty())
    }
}
