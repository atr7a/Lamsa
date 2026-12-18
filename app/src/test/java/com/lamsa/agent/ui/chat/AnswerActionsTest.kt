package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerActionsTest {
    @Test
    fun `copy and share text removes markdown without losing answer content`() {
        assertEquals(
            "Summary\n• Keep the data\n\nRun ./gradlew test",
            answerPlainText("# Summary\n\n- **Keep the data**\n\nRun `./gradlew test`"),
        )
    }

    @Test
    fun `plain text answers remain unchanged`() {
        assertEquals("A plain answer.", answerPlainText("A plain answer."))
    }
}
