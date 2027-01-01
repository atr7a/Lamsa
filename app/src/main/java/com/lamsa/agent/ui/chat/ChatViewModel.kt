package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.AgentRunner
import com.lamsa.agent.app.ChatCard
import com.lamsa.agent.app.Source
import com.lamsa.agent.app.SovereignSessionState
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.ChatMessage
import com.lamsa.agent.chat.ChatRepository
import com.lamsa.agent.chat.Conversation
import com.lamsa.agent.chat.MessageRole
import com.lamsa.agent.chat.StepLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the chat screen needs from [AgentRunner]; tests use a fake. */
interface ChatRunner {
    val running: StateFlow<Boolean>
    val activeConversation: StateFlow<Long?>
    val streamingText: StateFlow<String>
    val liveSteps: StateFlow<List<StepLog>>
    val card: StateFlow<ChatCard?>

    /** Web searches of the current run so far. */
    val liveSearches: StateFlow<Int> get() = NO_SEARCHES

    /** Live thinking trace, MCP/tool badges, and elapsed timer state. */
    val sessionState: StateFlow<SovereignSessionState> get() = IDLE_SESSION

    /**
     * Returns true when a run started. A null [conversationId] makes the runner create one. [fromCard] marks text
     * sent by a result-card button, which never authorizes a send by itself and never carries [attachments].
     */
    fun send(
        conversationId: Long?,
        text: String,
        fromCard: Boolean = false,
        attachments: List<Attachment> = emptyList(),
    ): Boolean
    fun steer(text: String): Boolean
    fun stop()

    /** Stops the run and returns once it has fully ended (its last writes done). */
    suspend fun stopAndWait() = stop()
    fun answer(cardId: Long, text: String): Boolean
}

private val NO_SEARCHES: StateFlow<Int> = MutableStateFlow(0)
private val IDLE_SESSION: StateFlow<SovereignSessionState> = MutableStateFlow(SovereignSessionState())

internal class AttachmentDraft {
    val files = MutableStateFlow<List<Attachment>>(emptyList())
    val room: Int get() = Attachment.MAX_PER_MESSAGE - files.value.size
}

fun AgentRunner.asChatRunner(): ChatRunner {
    val runner = this
    return object : ChatRunner {
        override val running = runner.running
        override val activeConversation = runner.activeConversation
        override val streamingText = runner.streamingText
        override val liveSteps = runner.liveSteps
        override val liveSearches = runner.liveSearches
        override val sessionState = runner.sessionState
        override val card = runner.chatGate.card
        override fun send(conversationId: Long?, text: String, fromCard: Boolean, attachments: List<Attachment>) =
            (if (fromCard) Source.CARD else Source.APP).let { source -> runner.send(conversationId, text, source, source.allowed(attachments)) }
        override fun steer(text: String) = runner.steer(text)
        override fun stop() = runner.stop()
        override suspend fun stopAndWait() = runner.stopAndWait()
        override fun answer(cardId: Long, text: String) = runner.chatGate.answer(cardId, text)
    }
}

/**
 * State of the chat screen: the conversation list, the shown conversation and its messages.
 * A plain class kept by the activity's composition; [scope] bounds its collectors.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val repo: ChatRepository,
    private val runner: ChatRunner,
    private val scope: CoroutineScope,
    private val onTypedAsk: (text: String, conversationId: Long) -> Unit = { _, _ -> },
    /** Conversations the user deleted (their asks.json entries go too). */
    private val onDeleted: (Set<Long>) -> Unit = {},
    private val onDraftMoved: (from: Long?, to: Long) -> Unit = { _, _ -> },
) {
    private val _current = MutableStateFlow<Long?>(null)

    /** The shown conversation; null is a new, not yet created chat (the home screen). */
    val current: StateFlow<Long?> = _current.asStateFlow()

    val conversations: StateFlow<List<Conversation>> =
        repo.conversations().stateIn(scope, SharingStarted.Eagerly, emptyList())

    val messages: StateFlow<List<ChatMessage>> = _current
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.messages(id) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val running: StateFlow<Boolean> get() = runner.running
    val activeConversation: StateFlow<Long?> get() = runner.activeConversation
    val streamingText: StateFlow<String> get() = runner.streamingText
    val liveSteps: StateFlow<List<StepLog>> get() = runner.liveSteps
    val liveSearches: StateFlow<Int> get() = runner.liveSearches
    val sessionState: StateFlow<SovereignSessionState> get() = runner.sessionState
    val card: StateFlow<ChatCard?> get() = runner.card

    /**
     * True while a run of the shown conversation has not stored its reply yet, i.e. the in-progress
     * answer should be drawn. The runner keeps running briefly after saving the reply; that tail is excluded.
     */
    val live: StateFlow<Boolean> =
        combine(runner.running, runner.activeConversation, _current, messages) { running, active, current, msgs ->
            running && current != null && active == current && msgs.lastOrNull()?.role == MessageRole.USER
        }.stateIn(scope, SharingStarted.Eagerly, false)

    private val attachmentDrafts = mutableMapOf<Long?, AttachmentDraft>()

    private fun draftFor(id: Long?) = attachmentDrafts.getOrPut(id, ::AttachmentDraft)

    /** Attachments of the visible draft. Reads during Send use its exact owner even before the UI redraws. */
    val pending = current.flatMapLatest { draftFor(it).files }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** An import holds this draft through navigation and through assignment of a new conversation ID. */
    internal fun attachmentDraft(): AttachmentDraft = draftFor(_current.value)

    internal fun attachTo(draft: AttachmentDraft, list: List<Attachment>): List<Attachment> {
        if (draft !in attachmentDrafts.values) return list // The conversation was deleted while importing.
        val room = draft.room
        draft.files.value += list.take(room)
        return list.drop(room)
    }

    fun attach(list: List<Attachment>): List<Attachment> = attachTo(attachmentDraft(), list)

    fun detach(attachment: Attachment) {
        attachmentDraft().files.value -= attachment
    }

    /** Set when a send started a new conversation; the screen follows it once the runner has created it. */
    private val following = MutableStateFlow(false)
    @Volatile private var staleActive: Long? = null

    /**
     * What the user typed to start the new conversation being followed; handed to [onTypedAsk] with its id once the
     * runner has created it. Card prompts never set it.
     */
    @Volatile private var typedAsk: String? = null

    /** Set while a run is seen running, so its end (and only its end) clears [following]. */
    @Volatile private var sawRunning = false

    /**
     * The conversation a run was sent to from here. When it was gone by then, the runner moves the run to a new
     * conversation; the screen goes along.
     */
    @Volatile private var sentTo: Long? = null

    /**
     * Whether the in-progress run belongs to the shown conversation: it runs there, or this screen is the
     * new chat that started it and its conversation does not exist yet. Stop and steering apply only then.
     */
    val runningHere: StateFlow<Boolean> =
        combine(runner.running, runner.activeConversation, _current, following) { running, active, current, follow ->
            isHere(running, active, current, follow)
        }.stateIn(scope, SharingStarted.Eagerly, false)

    private fun isHere(running: Boolean, active: Long?, current: Long?, follow: Boolean) =
        running && (if (current == null) follow else active == current)

    /**
     * The question card of the run shown here, or null; a card of another conversation's run (or a routine's) is
     * never drawn here or answered from this composer: the "working in another chat" banner leads to it.
     */
    val cardHere: StateFlow<ChatCard?> =
        combine(runner.card, _current) { card, current -> card?.takeIf { it.belongsTo(current) } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Whether the screen is following a new conversation it started (kept across activity recreation). */
    val followingNew: StateFlow<Boolean> = following.asStateFlow()

    /** The run's conversation when [followingNew] was set: not the one to follow. */
    val followStale: Long? get() = staleActive

    /** Only a send from the new-chat composer transfers its draft when the run gets a conversation. */
    var moveDraftOnFollow = false
        private set

    /**
     * Back after activity recreation while a new chat was being followed: follow it again, so its run stays
     * "here" (Stop and steering) and the screen opens its conversation once the runner has created it.
     */
    fun resumeFollowing(stale: Long?, moveDraft: Boolean = false) {
        if (_current.value != null) return
        staleActive = stale
        moveDraftOnFollow = moveDraft
        following.value = true
        follow(runner.activeConversation.value)
        if (!runner.running.value) following.value = false
    }

    init {
        // The shown conversation was deleted (retention, another screen, a restored id that is gone): back to the
        // new chat, never a screen whose messages can no longer be stored.
        scope.launch {
            combine(repo.conversations(), _current) { list, shown -> shown?.takeIf { s -> list.none { it.id == s } } }
                .collect { gone ->
                    if (gone == null || runner.activeConversation.value == gone) return@collect
                    // A run sent from here moves to a new conversation by itself (see [moved]).
                    if (sentTo == gone && runner.running.value) return@collect
                    if (_current.value == gone) newChat()
                }
        }
        scope.launch {
            runner.activeConversation.collect { id ->
                follow(id)
                moved(id)
            }
        }
        scope.launch {
            runner.running.collect { running ->
                if (running) {
                    sawRunning = true
                } else if (sawRunning) {
                    sawRunning = false
                    follow(runner.activeConversation.value)
                    // A run that ended without creating a conversation must not leave a stale follow behind.
                    following.value = false
                    typedAsk = null
                    sentTo = null
                }
            }
        }
    }

    private fun moved(active: Long?) {
        val from = sentTo ?: return
        if (active == null || active == from) return
        sentTo = null
        if (_current.value == from) {
            moveDraft(from, active)
            _current.value = active
        }
    }

    private fun moveDraft(from: Long?, to: Long) {
        attachmentDrafts.remove(from)?.let { attachmentDrafts[to] = it }
        onDraftMoved(from, to)
    }

    private fun follow(active: Long?) {
        if (!following.value || active == null || active == staleActive) return
        following.value = false
        typedAsk?.let { text ->
            typedAsk = null
            onTypedAsk(text, active)
        }
        if (_current.value == null) {
            if (moveDraftOnFollow) {
                moveDraft(null, active)
                sentTo = active // The initial id can still be replaced while storing the first message.
            }
            _current.value = active
        }
    }

    /**
     * Text from the composer: answers an open question card or starts a run in the shown conversation
     * (a new one when none is shown). A running task rejects new messages; [steer] is a separate,
     * explicit action. Returns false when nothing took the text, so the composer can keep it.
     */
    fun send(text: String): Boolean {
        val t = text.trim()
        val draft = attachmentDraft().files
        val files = draft.value
        if (t.isEmpty() && files.isEmpty()) return false
        val open = runner.card.value
        if (files.isNotEmpty() && (open != null || runner.running.value)) return false
        return when {
            // Only a question of the run shown here; elsewhere the text stays in the composer.
            open is ChatCard.Ask && open.belongsTo(_current.value) -> runner.answer(open.id, t)
            runner.running.value -> false
            else -> {
                val target = _current.value
                if (target == null) {
                    staleActive = runner.activeConversation.value
                    moveDraftOnFollow = true
                    following.value = true
                    typedAsk = t.takeIf { it.isNotEmpty() }
                }
                if (target != null) sentTo = target
                runner.send(target, t, attachments = files).also { started ->
                    if (started) {
                        draft.value -= files.toSet()
                    } else {
                        sentTo = null
                        following.value = false
                        typedAsk = null
                    }
                }
            }
        }
    }

    /** Adds text to this screen's active run only after the UI explicitly confirms steering. */
    fun steer(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || attachmentDraft().files.value.isNotEmpty()) return false
        val here = isHere(runner.running.value, runner.activeConversation.value, _current.value, following.value)
        return here && runner.steer(t)
    }

    /**
     * A result-card button's text, sent as the next message of the shown conversation and marked as card-originated.
     * Refused (false) while any run is going: it must not become a steering instruction.
     */
    fun sendCardPrompt(text: String): Boolean {
        val target = _current.value ?: return false
        if (runner.running.value || runner.card.value != null) return false
        return runner.send(target, text, fromCard = true)
    }

    /**
     * card-originated like [sendCardPrompt]. Refused (false) while any run is going.
     */
    fun startCardPrompt(text: String): Boolean {
        if (runner.running.value || runner.card.value != null) return false
        _current.value = null
        staleActive = runner.activeConversation.value
        moveDraftOnFollow = false
        following.value = true
        typedAsk = null
        return runner.send(null, text, fromCard = true).also { started -> if (!started) following.value = false }
    }

    /**
     * The user's own sentence from a screen outside the chat (the routines screen), started as a new conversation:
     * typed, not card-originated, and without the composer's attachments. Refused (false) while a run is going or a
     * question card is open, so it never becomes that card's answer or a steering instruction.
     */
    fun startTyped(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || runner.running.value || runner.card.value != null) return false
        _current.value = null
        staleActive = runner.activeConversation.value
        moveDraftOnFollow = false
        following.value = true
        typedAsk = null
        return runner.send(null, t).also { started -> if (!started) following.value = false }
    }

    fun answer(cardId: Long, text: String) = runner.answer(cardId, text)

    fun stop() = runner.stop()

    fun newChat() {
        following.value = false
        typedAsk = null
        sentTo = null
        _current.value = null
    }

    fun select(id: Long) {
        following.value = false
        typedAsk = null
        sentTo = null
        _current.value = id
    }

    fun rename(id: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        scope.launch { repo.rename(id, clean) }
    }

    fun setPinned(id: Long, pinned: Boolean) {
        scope.launch { repo.setPinned(id, pinned) }
    }

    fun setCustomization(id: Long, cardColorHex: Long?, badgeColorHex: Long?) {
        scope.launch { repo.setCustomization(id, cardColorHex, badgeColorHex) }
    }

    fun setProject(id: Long, projectId: String?) {
        scope.launch { repo.setProject(id, projectId) }
    }

    /** Deletes a conversation; a run inside it is stopped, and the screen falls back to a new chat. */
    fun delete(id: Long) {
        if (runner.running.value && runner.activeConversation.value == id) runner.stop()
        if (_current.value == id) newChat()
        attachmentDrafts.remove(id)
        scope.launch {
            repo.delete(id)
            onDeleted(setOf(id))
        }
    }

    fun deleteAll() {
        newChat()
        attachmentDrafts.values.forEach { it.files.value = emptyList() }
        attachmentDrafts.keys.removeAll { it != null }
        scope.launch {
            // The run ends (and makes its last writes) before anything is deleted.
            if (runner.running.value) runner.stopAndWait()
            val ids = repo.conversations().first().map { it.id }
            for (id in ids) repo.delete(id)
            if (ids.isNotEmpty()) onDeleted(ids.toSet())
        }
    }
}
