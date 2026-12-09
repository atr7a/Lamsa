package com.lamsa.agent.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicFactStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 1_000_000L

    private fun store(): AtomicFactStore = AtomicFactStore(File(tmp.root, "facts.json")) { ++clock }

    @Test
    fun `same subject-predicate is deduped, newer wins at equal trust`() {
        val s = store()
        val (f1, r1) = s.record("Hauth iphone", "battery_health", "86%")
        assertFalse(r1)
        val (f2, r2) = s.record("hauth iPhone", "Battery_Health", "88%")
        assertTrue(r2)
        assertEquals(f1.id, f2.id)
        assertEquals(1, s.factsFor("hauth iphone").size)
        assertEquals("88%", s.factsFor("hauth iphone").single().value)
    }

    @Test
    fun `higher trust supersedes even when older`() {
        val s = store()
        s.record("wifi home", "password", "old-pass", trust = AtomicFactStore.TRUST_MODEL)
        val (winner, replaced) = s.record("wifi home", "password", "user-pass", trust = AtomicFactStore.TRUST_USER)
        assertTrue(replaced)
        assertEquals("user-pass", winner.value)
        assertEquals(AtomicFactStore.TRUST_USER, winner.trust)
    }

    @Test
    fun `lower trust can never overwrite a user fact`() {
        val s = store()
        s.record("wifi home", "password", "user-pass", trust = AtomicFactStore.TRUST_USER)
        val (loser, replaced) = s.record("wifi home", "password", "guessed", trust = AtomicFactStore.TRUST_TOOL)
        assertFalse(replaced)
        assertEquals("user-pass", loser.value)
    }

    @Test
    fun `user edit wins and raises trust`() {
        val s = store()
        val (fact, _) = s.record("flight", "price", "1000 USD")
        s.edit(fact.id, "950 USD")
        val edited = s.fact(fact.id)!!
        assertEquals("950 USD", edited.value)
        assertEquals(AtomicFactStore.TRUST_USER, edited.trust)
    }

    @Test
    fun `bm25 ranks the matching fact first and search is deterministic`() {
        val s = store()
        s.record("hauth", "phone_model", "iphone 15 pro")
        s.record("hauth", "battery_health", "86 percent")
        s.record("sara", "phone_model", "pixel 8")
        val hits = s.search("what is hauth battery health")
        assertEquals("86 percent", hits.first().value)
        assertEquals("hauth", hits.first().subject)
    }

    @Test
    fun `pinned facts always surface first`() {
        val s = store()
        s.record("a", "note", "zebra crossing detail")
        val (pinned, _) = s.record("b", "note", "zebra crossing emergency")
        s.setPinned(pinned.id, true)
        assertTrue(s.search("zebra crossing").first().pinned)
    }

    @Test
    fun `corrupt file tolerated and delete works`() {
        val file = File(tmp.root, "facts.json")
        file.writeText("{broken")
        val s = AtomicFactStore(file)
        assertTrue(s.all().isEmpty())
        val (fact, _) = s.record("x", "y", "z")
        assertTrue(s.delete(fact.id))
        assertTrue(s.all().isEmpty())
        assertFalse(s.delete("missing"))
    }
}
