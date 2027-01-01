package com.lamsa.agent.entry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickEntryTest {
    @Test
    fun `blank or null selections are rejected`() {
        assertNull(QuickEntry.entryPrompt(null))
        assertNull(QuickEntry.entryPrompt(""))
        assertNull(QuickEntry.entryPrompt("   \n\t "))
    }

    @Test
    fun `whitespace collapses and trims`() {
        assertEquals("a b c", QuickEntry.entryPrompt("  a\n  b\t c  "))
    }

    @Test
    fun `long selections are cut to the prompt limit`() {
        assertEquals(QuickEntry.MAX_CHARS, QuickEntry.entryPrompt("x".repeat(5_000))!!.length)
        assertEquals(QuickEntry.MAX_CHARS, QuickEntry.entryPrompt("y".repeat(QuickEntry.MAX_CHARS))!!.length)
    }

}
