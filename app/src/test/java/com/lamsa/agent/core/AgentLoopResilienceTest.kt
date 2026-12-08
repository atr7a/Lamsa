package com.lamsa.agent.core

import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelTurn
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.screen.ScreenSnapshot
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripts turns in order, repeating the last one forever, and records every input the loop sent. */
private class FakeModelClient(private val turns: MutableList<ModelTurn>) : ModelClient {
    var calls = 0
        private set
    val inputs = mutableListOf<List<InputItem>>()

    override suspend fun next(
        instructions: String,
        input: List<InputItem>,
        tools: List<ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelTurn {
        calls++
        inputs += input.toList()
        return turns.removeFirstOrNull() ?: turns.lastOrNull() ?: emptyTurn()
    }
}

private fun testExecutor() = ToolExecutor(
    com.lamsa.agent.core.FakeDeviceController(listOf(ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
    com.lamsa.agent.core.FakeUserGate(),
)

private fun emptyTurn() = ModelTurn(text = null, calls = emptyList(), usage = null)
private fun textTurn(text: String) = ModelTurn(text = text, calls = emptyList(), usage = null)

private suspend fun runLoop(model: ModelClient, swapModel: (suspend (String) -> com.lamsa.agent.model.ModelClient?)? = null) =
    AgentLoop(model, testExecutor(), SteeringQueue(), instructions = "test", swapModel = swapModel)
        .run(history = emptyList(), message = "do the thing", observeFirst = false)
        .toList()

class AgentLoopResilienceTest {

    @Test
    fun emptyReplyIsNudgedTwiceAndThenTheRunFinishes() = runTest {
        val model = FakeModelClient(mutableListOf(emptyTurn(), emptyTurn(), textTurn("all done")))
        val events = runLoop(model)

        assertEquals(3, model.calls)
        assertEquals(AgentEvent.Finished("all done"), events.last())
        // Every empty reply adds exactly one nudge, and the nudges stay in the input for the calls after it.
        assertEquals(1, model.inputs[1].count { it is InputItem.UserText && it.text == EMPTY_REPLY_NUDGE })
        assertEquals(2, model.inputs[2].count { it is InputItem.UserText && it.text == EMPTY_REPLY_NUDGE })
    }

    @Test
    fun emptyRepliesHandTheRunToAFallbackModel() = runTest {
        val model = FakeModelClient(mutableListOf(emptyTurn(), emptyTurn(), emptyTurn()))
        val fallback = FakeModelClient(mutableListOf(textTurn("recovered")))
        var swaps = 0
        val events = runLoop(model) { _ ->
            swaps++
            fallback
        }

        assertEquals(1, swaps)
        assertEquals(3, model.calls)
        assertEquals(AgentEvent.Finished("recovered"), events.last())
    }

    @Test
    fun emptyRepliesFailWithEmptyReplyCodeWhenNothingRecovers() = runTest {
        val model = FakeModelClient(mutableListOf(emptyTurn()))
        val events = runLoop(model) { _ -> null }

        assertEquals(1 + EMPTY_REPLY_RETRIES, model.calls)
        val failure = events.filterIsInstance<AgentEvent.Failed>().single()
        assertEquals(EMPTY_REPLY_CODE, failure.code)
    }

    @Test
    fun blankTextCountsAsEmptyAndGetsTheNudge() = runTest {
        val model = FakeModelClient(mutableListOf(ModelTurn("   ", emptyList(), null), textTurn("done")))
        val events = runLoop(model)

        assertEquals(2, model.calls)
        assertTrue(model.inputs[1].any { it is InputItem.UserText && it.text == EMPTY_REPLY_NUDGE })
        assertEquals(AgentEvent.Finished("done"), events.last())
    }
}
