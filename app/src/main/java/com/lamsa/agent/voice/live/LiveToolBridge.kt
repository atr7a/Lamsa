package com.lamsa.agent.voice.live

import android.content.Context
import com.lamsa.agent.app.AgentMode
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.LiveDeviceController
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.risk.RiskCategory
import kotlinx.serialization.json.JsonObject

/**
 * Runs a live session's tool calls through the real [ToolExecutor] — the same deny-by-default executor the
 * chat runs use, with the shared device controller. A confirmation a voice session cannot show is refused
 * (the tool answers honestly that it needs the chat), so live voice can never silently pass a money, send,
 * delete or security step. Screen tools observe the live screen themselves ([current] = null).
 */
class LiveToolBridge(private val context: Context) {

    suspend fun dispatch(call: LiveServerEvent.ToolCall): String {
        if (call.name.isBlank()) return "ERROR: unnamed tool call"
        val executor = executor ?: return tr("Live voice cannot run this — ask in the chat")
        return try {
            val fc = InputItem.FunctionCall(
                callId = call.callId ?: call.name,
                name = call.name,
                argumentsJson = call.args.toString(),
            )
            val result = executor.execute(fc, current = null, fromHelper = true)
            result.output.ifBlank { "done" }.take(MAX_OUTPUT)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "ERROR: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private val executor: ToolExecutor? by lazy {
        runCatching {
            ToolExecutor(
                LiveDeviceController,
                LiveGate,
                appContext = context.applicationContext,
                agentMode = { AppGraph.agentMode.value },
            )
        }.getOrNull()
    }

    companion object {
        const val MAX_OUTPUT = 4_000
    }
}

/** Deny-by-default confirmations: a voice session has no card to approve with, so the answer says where to ask. */
private object LiveGate : UserGate {
    override suspend fun confirm(category: RiskCategory, summary: String): Boolean = false
    override suspend fun ask(question: String, options: List<String>): String =
        tr("Confirm it in the chat — live voice does not approve risky steps")

    override suspend fun handToUser(reason: String) = Unit
}
