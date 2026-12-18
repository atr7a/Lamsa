package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerActionsTest {
    @Test
    fun `copy and share text removes markdown without losing answer content`() {
        val plain = answerPlainText("# Summary\n\n- **Keep the data**\n\nRun `./gradlew test`")
        assertTrue(plain.contains("Summary"))
        assertTrue(plain.contains("Keep the data"))
        assertTrue(plain.contains("./gradlew test"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("`"))
    }

    @Test
    fun `plain text answers remain unchanged`() {
        assertEquals("A plain answer.", answerPlainText("A plain answer."))
    }
}
