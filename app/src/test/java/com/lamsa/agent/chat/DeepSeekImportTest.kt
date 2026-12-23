package com.lamsa.agent.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekImportTest {
    private fun node(id: Int, parent: Int?, role: String, text: String) =
        """{"id":$id,"parent_id":$parent,"role":"$role","inserted_at":"2026-01-01T10:00:0${id}Z","fragments":[{"type":"THINK","content":"private"},{"type":"${if (role == "USER") "REQUEST" else "RESPONSE"}","content":"$text"}]}"""

    private val session = """{"id":"ds-session","title":"DeepSeek sample","pinned":true,"current_message_id":4,"updated_at":"2026-01-02T00:00:00Z","messages":[""" +
        listOf(
            node(1, null, "USER", "question"),
            node(2, 1, "ASSISTANT", "answer"),
            node(3, 2, "USER", "alternate"),
            node(4, 2, "USER", "active"),
        ).joinToString(",") + "]}"

    @Test
    fun activePathIsFirstAndAlternativeLeafIsPreserved() {
        val parsed = DeepSeekImport.parse(session)
        assertEquals(listOf("DeepSeek sample", "DeepSeek sample (branch 2)"), parsed.map { it.conversation.title })
        assertEquals(listOf("question", "answer", "active"), parsed[0].conversation.messages.map { it.text })
        assertEquals(listOf("question", "answer", "alternate"), parsed[1].conversation.messages.map { it.text })
        assertTrue(parsed[0].pinned)
        assertTrue(parsed.all { it.conversation.thirdPartySeen })
    }

    @Test
    fun idsAreStableAndMessagesAreOrdered() {
        val first = DeepSeekImport.parse(session)
        assertEquals(first, DeepSeekImport.parse(session))
        first.forEach { item ->
            val ids = item.conversation.messages.map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            assertEquals(ids.sorted(), ids)
        }
    }
}
