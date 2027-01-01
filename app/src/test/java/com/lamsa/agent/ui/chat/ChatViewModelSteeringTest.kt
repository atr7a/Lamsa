package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.ChatCard
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.InMemoryChatRepository
import com.lamsa.agent.chat.StepLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatViewModelSteeringTest {
    @Test
    fun normalSendNeverSteersAndExplicitSteerTargetsOnlyTheShownRun() = runTest {
        val repo = InMemoryChatRepository()
        val conversation = repo.createConversation("Active")
        val runner = FakeChatRunner(conversation + 1)
        val viewModel = ChatViewModel(repo, runner, backgroundScope)
        viewModel.select(conversation)

        assertFalse(viewModel.send("new request"))
        assertNull(runner.steeredText)
        assertFalse(viewModel.steer("guide the task"))

        runner.activeConversation.value = conversation
        assertTrue(viewModel.steer("guide the task"))
        assertEquals("guide the task", runner.steeredText)
    }

    private class FakeChatRunner(activeId: Long) : ChatRunner {
        override val running = MutableStateFlow(true)
        override val activeConversation = MutableStateFlow<Long?>(activeId)
        override val streamingText = MutableStateFlow("")
        override val liveSteps = MutableStateFlow<List<StepLog>>(emptyList())
        override val card = MutableStateFlow<ChatCard?>(null)
        var steeredText: String? = null

        override fun send(
            conversationId: Long?,
            text: String,
            fromCard: Boolean,
            attachments: List<Attachment>,
        ) = true

        override fun steer(text: String): Boolean {
            steeredText = text
            return true
        }

        override fun stop() = Unit

        override fun answer(cardId: Long, text: String) = true
    }
}
