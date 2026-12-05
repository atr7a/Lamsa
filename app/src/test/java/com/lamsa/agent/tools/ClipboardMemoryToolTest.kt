package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardMemoryToolTest {
    private val fakeContext = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    @Test fun redactsApiKeysPasswordsAndOtps() {
        val (s1, r1) = ClipboardMemoryTool.redactSecrets("token=supersecret123")
        assertTrue(r1)
        assertFalse(s1.contains("supersecret123"))

        val (s2, r2) = ClipboardMemoryTool.redactSecrets("OTP: 482913")
        assertTrue(r2)
        assertFalse(s2.contains("482913"))

        val (s3, r3) = ClipboardMemoryTool.redactSecrets("Meeting at 3pm")
        assertFalse(r3)
        assertEquals("Meeting at 3pm", s3)
    }

    @Test fun readsWritesAndStoresOptInHistoryRedacted() = runTest {
        var clip: String? = null
        val port = object : ClipboardPort {
            override fun read(): String? = clip
            override fun write(text: String) { clip = text }
        }
        val store = InMemoryClipboardHistoryStore()
        val tool = ClipboardMemoryTool(port, store, enabledProvider = { true }, historyOptInProvider = { true })

        tool.run("clipboard_write", buildJsonObject { put("text", "password=my_secret_pass") }, fakeContext)
        assertEquals("password=my_secret_pass", clip)

        val hist = tool.run("clipboard_history", buildJsonObject {}, fakeContext)
        assertTrue(hist.output.contains("[REDACTED]"))
        assertFalse(hist.output.contains("my_secret_pass"))
    }
}
