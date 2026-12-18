package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownCodeBlockTest {
    @Test
    fun `fenced code retains its language label and exact copyable source`() {
        val code = Markdown.parse("```kotlin\nfun answer() = 42\n```")
            .filterIsInstance<MdBlock.Code>()
            .single()

        assertEquals("kotlin", code.language)
        assertEquals("fun answer() = 42", code.text)
    }

    @Test
    fun `plain fenced code has no invented language label`() {
        val code = Markdown.parse("```\necho ready\n```").filterIsInstance<MdBlock.Code>().single()

        assertEquals("", code.language)
        assertEquals("echo ready", code.text)
    }
}
