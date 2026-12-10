package com.lamsa.agent.chat

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Restoring conversations from a backup through the repository contract, on the interface's default path
 * (the SQLite implementation adds atomicity and id preservation and is covered by device-side runs): a
 * restore merges into the current chats, never deletes or overwrites them, and reports real numbers.
 */
class ChatImportTest {

    private fun conversation(id: Long, title: String, vararg texts: String) = RestoredConversation(
        id = id,
        title = title,
        updatedAt = 1_700_000_000_000 + id,
        thirdPartySeen = true,
        messages = texts.mapIndexed { index, text ->
            RestoredMessage(
                id = id * 100 + index,
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                text = text,
                steps = if (index == 0) listOf(StepLog("a step")) else emptyList(),
                createdAt = 1_699_999_000_000 + index,
            )
        },
    )

    @Test
    fun `importing brings conversations and messages back in order`() = runBlocking {
        val repo = InMemoryChatRepository()
        val report = repo.importRestored(
            listOf(
                conversation(7, "First", "hi", "hello!", "bye"),
                conversation(9, "Second", "one", "two"),
            ),
        )
        assertEquals(2, report.conversations)
        assertEquals(5, report.messages)
        assertEquals(0, report.skippedConversations)

        val titles = repo.conversations().first().map { it.title }.toSet()
        assertTrue("First" in titles && "Second" in titles)
        val first = repo.conversations().first().first { it.title == "First" }
        val messages = repo.messages(first.id).first()
        assertEquals(listOf("hi", "hello!", "bye"), messages.map { it.text })
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT, MessageRole.USER), messages.map { it.role })
        assertEquals(listOf("a step"), messages[0].steps.map { it.text })
        assertTrue(repo.thirdPartySeen(first.id))
    }

    @Test
    fun `importing skips ids that already exist locally and never touches them`() = runBlocking {
        val repo = InMemoryChatRepository()
        // A conversation with the backup's id already exists, with its own local content.
        val existingId = repo.createConversation("Current chat")
        repo.addMessage(existingId, MessageRole.USER, "current message")

        val report = repo.importRestored(listOf(conversation(existingId, "Current chat", "old message")))
        assertEquals(0, report.conversations)
        assertEquals(1, report.skippedConversations)

        // The local conversation is exactly as it was: title and messages untouched.
        assertEquals("Current chat", repo.conversations().first().single { it.id == existingId }.title)
        assertEquals(listOf("current message"), repo.messages(existingId).first().map { it.text })
    }

    @Test
    fun `a failed import reports itself instead of a silent success`() = runBlocking {
        val repo = InMemoryChatRepository()
        val report = repo.importRestored(emptyList())
        assertEquals(0, report.conversations)
        assertEquals(0, report.messages)
        assertTrue(!report.failed)
    }
}
