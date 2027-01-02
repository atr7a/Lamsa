package com.lamsa.agent.chat

import com.lamsa.agent.cards.CardSpec
import com.lamsa.agent.cards.SourceLink
import kotlinx.serialization.Serializable

enum class MessageRole { USER, ASSISTANT }

enum class StepState {
    PENDING,
    RUNNING,
    SUCCESS,
    WARNING,
    FAILED,
    CANCELLED,
    DECLINED,
}

/** [StepLog.toolName] of a saved sentence the agent wrote between its tool calls. */
const val NOTE_STEP = "note"

/** One real action line the agent reported while producing an assistant message. */
data class StepLog(
    val text: String,
    val state: StepState = StepState.PENDING,
    val startedAtMs: Long? = null,
    val endedAtMs: Long? = null,
    val output: String? = null,
    val source: String? = null,
    val toolName: String = "",
    val domains: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    val id: String = "",
)

/** A memory as a reply shows it: its id (to open or undo it) and its text at the time. */
@Serializable
data class MemoryRef(val id: Long, val text: String)

/**
 * A memory the forget tool removed, with everything needed to put it back from the reply's
 */
@Serializable
data class ForgottenMemory(
    val id: Long,
    val text: String,
    val kind: String,
    val confidence: String,
    val date: String? = null,
    val due: String? = null,
    val conversationId: Long? = null,
    val origin: String? = null,
)

/**
 * the web [sources] its text cites, a one-line [notice] from the app (e.g. fast mode was turned off), the
 */
data class ReplyExtras(
    val webSearches: Int = 0,
    val sources: List<SourceLink> = emptyList(),
    val notice: String? = null,
    val usedMemories: List<MemoryRef> = emptyList(),
    val remembered: List<MemoryRef> = emptyList(),
    val forgotten: List<ForgottenMemory> = emptyList(),
    val planUsageLimit: Boolean = false,
    val thinkingTrace: String? = null,
    val checkpointId: String? = null,
    val checkpointSummary: String? = null,
) {
    val isEmpty: Boolean
        get() = webSearches <= 0 && sources.isEmpty() && notice.isNullOrBlank() && usedMemories.isEmpty() &&
            remembered.isEmpty() && forgotten.isEmpty() && !planUsageLimit &&
            thinkingTrace.isNullOrBlank() && checkpointId.isNullOrBlank()

    val usedMemoryIds: List<Long> get() = usedMemories.map { it.id }

    companion object {
        val NONE = ReplyExtras()
    }
}

data class ChatMessage(
    val id: Long,
    val conversationId: Long,
    val role: MessageRole,
    val text: String,
    val steps: List<StepLog>,
    val createdAt: Long,
    /** Result cards shown with an assistant message, in the order they were produced. */
    val cards: List<CardSpec> = emptyList(),
    val extras: ReplyExtras = ReplyExtras.NONE,
    /** What the user attached to a user message (photos, file text). */
    val attachments: List<Attachment> = emptyList(),
) {
    /** Web citations of an assistant message. */
    val sources: List<SourceLink> get() = extras.sources
}

data class Conversation(
    val id: Long,
    val title: String,
    val updatedAt: Long,
    /** Null inherits the current account-wide provider/model selection. */
    val providerMode: String? = null,
    val modelId: String? = null,
    val isPinned: Boolean = false,
    val cardColorHex: Long? = null,
    val badgeColorHex: Long? = null,
    val projectId: String? = null,
)
