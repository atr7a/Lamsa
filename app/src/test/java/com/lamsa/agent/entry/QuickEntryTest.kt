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

    @Test
    fun `bubble stays inside the screen`() {
        assertEquals(40 to 1912, QuickEntry.clampBubble(-10, 3000, 48, 1080, 2000, 40))
        assertEquals(992 to 40, QuickEntry.clampBubble(5000, -5, 48, 1080, 2000, 40))
        assertEquals(540 to 1000, QuickEntry.clampBubble(540, 1000, 48, 1080, 2000, 40))
    }

    @Test
    fun `a display too small for the bubble keeps the margin`() {
        assertEquals(8 to 8, QuickEntry.clampBubble(5, 5, 200, 100, 100, 8))
        assertEquals(8 to 8, QuickEntry.clampBubble(-50, -50, 200, 100, 100, 8))
    }
}
