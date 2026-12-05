package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationBrainToolTest {
    private val fakeCtx = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    @Test fun extractsEnglishAndArabicOtpCodes() {
        assertEquals("482913", NotificationBrainTool.extractOtp("Your verification code is 482913"))
        assertEquals("774102", NotificationBrainTool.extractOtp("رمز التحقق الخاص بك هو 774102"))
        assertEquals("9012", NotificationBrainTool.extractOtp("9012 is your login code"))
    }

    @Test fun summarizesAndSendsDirectReply() = runTest {
        val replies = mutableListOf<Pair<String, String>>()
        val src = object : NotificationBrainSource {
            override fun listActive() = listOf(
                ActiveNotificationItem("k1", "com.whatsapp", "Ahmed", "Are you free?", 100L, canDirectReply = true),
            )
            override fun directReply(notificationKey: String, replyText: String): Result<String> {
                replies += notificationKey to replyText
                return Result.success("replied")
            }
            override fun dismiss(notificationKey: String) = true
        }
        val tool = NotificationBrainTool(src)
        val sum = tool.run("notification_brain_summary", buildJsonObject {}, fakeCtx)
        assertTrue(sum.output.contains("[direct_reply]"))

        val rep = tool.run("notification_direct_reply", buildJsonObject {
            put("key", "k1")
            put("reply_text", "Yes, 5 mins")
        }, fakeCtx)
        assertTrue(rep.output.startsWith("OK:"))
        assertEquals(listOf("k1" to "Yes, 5 mins"), replies)
    }
}
