package com.lamsa.agent.sync

import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.MessageRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The conversations payload of the encrypted backup: schema 2 carries full messages and decodes back
 * exactly; older index-only backups (schema 1) still restore their titles; unknown or newer schemas are
 * reported as unsupported rather than silently dropped or invented.
 */
class ConversationBackupTest {

    private val conversation = ConversationBackup.BackupConversation(
        id = 7,
        title = "Trip plan",
        updatedAt = 1_700_000_000_000,
        thirdPartySeen = true,
        providerMode = "CLAUDE",
        modelId = "claude-sonnet-test",
        messages = listOf(
            ConversationBackup.BackupMessage(id = 11, role = "USER", text = "hello", createdAt = 1_699_999_000_000),
            ConversationBackup.BackupMessage(
                id = 12,
                role = "ASSISTANT",
                text = "hi there",
                steps = listOf("searched the web", "read a page"),
                createdAt = 1_699_999_050_000,
                attachmentsJson = "[{\"kind\":\"TEXT\",\"name\":\"notes.txt\",\"text\":\"abc\",\"id\":\"a1\"}]",
            ),
        ),
    )

    @Test
    fun `encode writes the schema version and decode roundtrips every field`() {
        val encoded = ConversationBackup.encode(listOf(conversation))
        val root = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(2L, root["schema"]!!.jsonPrimitive.content.toLong())

        val decoded = ConversationBackup.decode(encoded)
        assertTrue(decoded.ok)
        assertFalse(decoded.legacy)
        assertNull(decoded.unsupportedReason)
        val back = decoded.conversations!!.single()
        assertEquals(conversation, back)

        val restored = ConversationBackup.toRestored(decoded.conversations!!).single()
        assertEquals(7L, restored.id)
        assertEquals("Trip plan", restored.title)
        assertEquals(1_700_000_000_000, restored.updatedAt)
        assertTrue(restored.thirdPartySeen)
        assertEquals("CLAUDE", restored.providerMode)
        assertEquals("claude-sonnet-test", restored.modelId)
        assertEquals(2, restored.messages.size)
        assertEquals(MessageRole.USER, restored.messages[0].role)
        assertEquals("hello", restored.messages[0].text)
        assertEquals(1_699_999_000_000, restored.messages[0].createdAt)
        assertEquals(MessageRole.ASSISTANT, restored.messages[1].role)
        assertEquals(listOf("searched the web", "read a page"), restored.messages[1].steps.map { it.text })
        assertEquals("notes.txt", restored.messages[1].attachments.single().name)
        assertEquals("abc", restored.messages[1].attachments.single().text)
    }

    @Test
    fun `an index-only legacy backup still restores its titles with no messages`() {
        val legacy = "[{\"id\":3,\"title\":\"Old chat\",\"updatedAt\":123}]" // schema 1 shape
        val decoded = ConversationBackup.decode(legacy)
        assertTrue(decoded.ok)
        assertTrue(decoded.legacy)
        val conversation = decoded.conversations!!.single()
        assertEquals(3L, conversation.id)
        assertEquals("Old chat", conversation.title)
        assertEquals(123L, conversation.updatedAt)
        assertTrue(conversation.messages.isEmpty())

        val restored = ConversationBackup.toRestored(decoded.conversations!!).single()
        assertEquals(0, restored.messages.size)
    }

    @Test
    fun `a newer schema is reported as unsupported and a corrupt payload never throws`() {
        val newer = ConversationBackup.decode("{\"schema\":99,\"conversations\":[]}")
        assertFalse(newer.ok)
        assertTrue(newer.unsupportedReason!!.contains("newer Lamsa"))

        val noSchema = ConversationBackup.decode("{\"conversations\":[]}")
        assertFalse(noSchema.ok)
        assertTrue(noSchema.unsupportedReason!!.contains("no schema version"))

        val wrongShape = ConversationBackup.decode("{\"schema\":2,\"conversations\":{}}")
        assertFalse(wrongShape.ok)

        val corrupt = ConversationBackup.decode("not json at all")
        assertFalse(corrupt.ok)
        assertTrue(corrupt.unsupportedReason!!.contains("unreadable"))

        val empty = ConversationBackup.decode("")
        assertTrue(empty.ok)
        assertTrue(empty.conversations!!.isEmpty())
    }

    @Test
    fun `import summary reports what really happened, failures included`() {
        val report = com.lamsa.agent.chat.ImportReport(conversations = 2, messages = 5, skippedConversations = 1, droppedAttachments = 3)
        val summary = ConversationBackup.importSummary(report, legacy = false)
        assertTrue(summary.contains("2 conversation(s) with 5 message(s) imported"))
        assertTrue(summary.contains("1 already on this phone"))
        assertTrue(summary.contains("3 attachment file(s) not in the backup"))
        assertFalse(summary.contains("older backup format"))

        val legacySummary = ConversationBackup.importSummary(
            com.lamsa.agent.chat.ImportReport(1, 0, 0, 0),
            legacy = true,
        )
        assertTrue(legacySummary.contains("older backup format"))

        val failed = ConversationBackup.importSummary(
            com.lamsa.agent.chat.ImportReport(0, 0, 0, 0, failed = true, reason = "disk full"),
            legacy = false,
        )
        assertTrue(failed.contains("failed and was rolled back"))
        assertTrue(failed.contains("disk full"))
    }

    @Test
    fun `attachment records survive their own json roundtrip`() {
        val attachment = Attachment.text("a.txt", "body")
        val encoded = com.lamsa.agent.chat.AttachmentsColumn.encode(listOf(attachment))!!
        val back = com.lamsa.agent.chat.AttachmentsColumn.decode(encoded).single()
        assertEquals(attachment, back)
        assertNull(com.lamsa.agent.chat.AttachmentsColumn.encode(emptyList()))
    }
}
