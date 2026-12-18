package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallLeakSanitizerTest {
    @Test
    fun `strips leaked terminal_run json line from assistant prose`() {
        val raw = """
            سأستخدم التيرمنال لفحص المجلد:
            terminal_run {"command": "ls -la /storage/emulated/0"}
            تم الفحص بنجاح.
        """.trimIndent()

        val result = ToolCallLeakSanitizer.stripLeakedCalls(raw)
        assertFalse(result.contains("terminal_run"))
        assertTrue(result.contains("تم الفحص بنجاح."))
    }

    @Test
    fun `preserves fenced code block examples verbatim`() {
        val raw = """
            مثال توضيحي:
            ```json
            terminal_run {"command": "pwd"}
            ```
        """.trimIndent()

        assertEquals(raw, ToolCallLeakSanitizer.stripLeakedCalls(raw))
    }

    @Test
    fun `returns ordinary prose unchanged`() {
        val prose = "مرحباً! كيف يمكنني مساعدتك اليوم؟"
        assertEquals(prose, ToolCallLeakSanitizer.stripLeakedCalls(prose))
    }
}
