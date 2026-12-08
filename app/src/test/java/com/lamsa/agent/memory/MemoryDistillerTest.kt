package com.lamsa.agent.memory

import com.lamsa.agent.core.Personalization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.coroutines.test.runTest

/**
 * WP-4 acceptance: Mem0-style smart memory (32k facts, distillation, conflict update) and the
 * on-demand skill catalog in the prompt.
 */
class MemoryDistillerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun limitsRaisedForUnlimitedSmartMemory() {
        assertEquals(32000, MemoryStore.MAX_TEXT)
        assertEquals(10000, Personalization.ABOUT_MAX)
    }

    @Test fun splitTurnsABulletListIntoAtomicFacts() {
        val facts = MemoryDistiller.split("- My name is Sara\n* I live in Algiers\n• I am allergic to peanuts")
        assertEquals(listOf("My name is Sara", "I live in Algiers", "I am allergic to peanuts"), facts)
    }

    @Test fun aSingleShortFactStaysWhole() {
        assertEquals(listOf("I love Turkish coffee"), MemoryDistiller.split("I love Turkish coffee"))
    }

    @Test fun aLongLineIsSplitOnSentenceEnders() {
        val line = buildString {
            repeat(10) { i -> append("Fact number $i is that I drink coffee every morning at seven. ") }
        }
        assertTrue(line.length > MemoryDistiller.MAX_FACT_CHARS)
        val facts = MemoryDistiller.split(line)
        assertTrue("got ${facts.size} facts", facts.size > 1)
        assertTrue(facts.all { it.length <= MemoryDistiller.MAX_FACT_CHARS })
        assertTrue(facts.all { it.isNotBlank() })
    }

    @Test fun conflictFindsTheRestatedFactButNotTheSameText() {
        val stored = listOf(
            memory(1, "My favorite color is blue"),
            memory(2, "I have a sister named Leila"),
        )
        val clash = MemoryDistiller.conflict("My favorite color is red", stored)
        assertNotNull(clash)
        assertEquals(1L, clash?.id)
        assertNull(MemoryDistiller.conflict("My favorite color is blue", stored))
        assertNull(MemoryDistiller.conflict("I have a brother named Omar", stored))
    }

    @Test fun restatedFactUpdatesInsteadOfDuplicating() = runTest {
        val store = InMemoryMemoryStore()
        store.add(NewMemory("My favorite color is blue", MemoryKind.ME))
        val clash = MemoryDistiller.conflict("My favorite color is red", store.observeOnce())
        assertNotNull(clash)
        store.update(clash!!.id, "My favorite color is red", MemoryKind.ME)
        val all = store.observeOnce()
        assertEquals(1, all.size)
        assertEquals("My favorite color is red", all.first().text)
    }

    @Test fun longMemoryOver5000CharsSavesAndSearches() = runTest {
        val store = InMemoryMemoryStore()
        val long =
            "I am allergic to peanuts and tree nuts. " + repeatLong() + " My emergency contact is my sister Leila."
        assertTrue(long.length > 5000)
        val result = store.add(NewMemory(long, MemoryKind.ME))
        assertTrue(result.created)
        val saved = store.get(result.id)
        assertNotNull(saved)
        assertEquals(MemoryStore.clean(long), saved?.text)
        val found = store.search("emergency contact Leila")
        assertTrue(found.isNotEmpty())
        assertEquals(result.id, found.first().id)
    }

    @Test fun skillCatalogIsEmptyWhenNoSkillsAndListsInstalledOnes() {
        assertNull(com.lamsa.agent.core.AgentPrompt.skillCatalog(emptyList()))
        val root = tmp.newFolder("lamsa_skills")
        writeSkill(File(root, "pdf-export"), "pdf-export", "Export chats or files as PDF")
        writeSkill(File(root, "trip-planner"), "trip-planner", "Plan a multi-day trip with a budget")
        val loader = com.lamsa.agent.skills.SkillLoader(root)
        val catalog = loader.catalog()
        assertEquals(listOf("pdf-export", "trip-planner"), catalog.map { it.name })
        val prompt = com.lamsa.agent.core.AgentPrompt.skillCatalog(catalog)
        assertNotNull(prompt)
        assertTrue(prompt!!.contains("- pdf-export: Export chats or files as PDF"))
        assertTrue(prompt.contains("trip-planner"))
    }

    @Test fun matchForPromptDefaultCeilingIsSix() {
        val root = tmp.newFolder("many_skills")
        repeat(8) { i -> writeSkill(File(root, "trip$i"), "trip$i", "trip planner $i", triggers = "trip") }
        val loader = com.lamsa.agent.skills.SkillLoader(root)
        assertEquals(6, loader.matchForPrompt("please plan my trip").size)
    }

    private fun writeSkill(dir: File, name: String, description: String, triggers: String = name) {
        dir.mkdirs()
        File(dir, "SKILL.md").writeText(
            "---\nname: $name\ndescription: $description\ntriggers: $triggers\n---\n\nDo the $name thing.\n",
        )
    }

    private fun repeatLong(): String = ("We usually spend the summers in Annaba near the sea, and the whole family " +
        "gathers on Fridays for lunch at my grandmother's house. ").repeat(40)

    private fun memory(id: Long, text: String) = Memory(
        id = id, text = text, kind = MemoryKind.ME, confidence = Confidence.SURE,
        createdAt = 1L, updatedAt = 1L,
    )
}
