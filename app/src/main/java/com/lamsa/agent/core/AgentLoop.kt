package com.lamsa.agent.core

import com.lamsa.agent.BuildConfig
import com.lamsa.agent.chat.HistoryBuilder
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.policy.UntrustedDataEnvelope
import com.lamsa.agent.security.SecretRedactor
import com.lamsa.agent.cards.CardSpec
import com.lamsa.agent.chat.ForgottenMemory
import com.lamsa.agent.chat.MemoryRef
import com.lamsa.agent.model.Citation
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelException
import com.lamsa.agent.model.ModelTurn
import com.lamsa.agent.model.WebSearchCall
import com.lamsa.agent.screen.CompressedScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AgentEvent {
    data object Thinking : AgentEvent
    data class Acting(val description: String) : AgentEvent
    /**
     * The text of a turn that also made tool calls. That text has already been streamed as [TextDelta]s, so
     * consumers must not render both.
     */
    /** [beforeTools] marks the sentence the model wrote ahead of its tool calls. */
    data class Log(val text: String, val beforeTools: Boolean = false) : AgentEvent

    /**
     * A streamed fragment of the model's reply text. When a turn has both text and tool calls, the text arrives
     * as deltas AND again as [Log]; consumers must not render both.
     */
    data class TextDelta(val text: String) : AgentEvent

    /** Live streamed reasoning/thinking delta separated from final answer text. */
    data class ThinkingDelta(val text: String) : AgentEvent

    /** Real-time badge emitted when a native tool or MCP server tool starts, succeeds, fails, or is blocked. */
    data class ToolBadge(val badge: com.lamsa.agent.app.LiveToolBadgeEvent) : AgentEvent

    /**
     * The model call is being retried: discard the [TextDelta]s and [Searching]s received since the last
     * [Thinking] or reset.
     */
    data object TextReset : AgentEvent

    /** Sent once per run, just before the first tool that acts on or reads the phone screen. */
    data object DeviceUse : AgentEvent
    /** A result card from show_card; it belongs to this run's reply. */
    data class Card(val card: CardSpec) : AgentEvent

    /**
     * The model ran one hosted web search; [queries] may be empty (e.g. it opened a page). [id] is the
     * response item id when known; count searches by it.
     */
    data class Searching(val queries: List<String>, val id: String? = null) : AgentEvent

    /** Web sources a turn's text cites, sent right after that turn's text; they belong to this run's reply. */
    data class Sources(val sources: List<Citation>) : AgentEvent

    /** remember saved a memory; the reply shows it with an undo button. */
    data class Remembered(val memory: MemoryRef) : AgentEvent

    /** forget removed a memory; the reply shows it with a button that puts it back. */
    data class Forgot(val memory: ForgottenMemory) : AgentEvent

    /**
     * Sent just before [Finished] when a device task ended with a successful finish, only in runs that keep app
     * tips (an [AgentLoop] with appTips): the app it mostly worked in, the steps taken there (never typed text)
     * and finish's [summary].
     */
    data class DeviceTaskDone(val packageName: String, val actions: List<String>, val summary: String = "") : AgentEvent
    data class Usage(val step: Int, val inputTokens: Int, val outputTokens: Int, val millis: Long, val cachedTokens: Int = 0) : AgentEvent
    /** [stayInApp]: the model's finish said the result is the other app on screen (see ReturnPolicy). */
    data class Finished(val summary: String, val stayInApp: Boolean = false) : AgentEvent
    /** [code]: the model error's code, when a model call is what failed. */
    data class Failed(val message: String, val code: String? = null) : AgentEvent
    data object Cancelled : AgentEvent
}

/** Thread-safe mailbox for mid-task user instructions. */
class SteeringQueue {
    private val queue = ArrayList<String>()
    private var closed = false

    @Synchronized fun post(text: String): Boolean {
        if (closed) return false
        return queue.add(text)
    }

    @Synchronized fun drain(): List<String> = queue.toList().also { queue.clear() }

    /** A finish and an explicit send race here: either the run continues with the text or the sender keeps it. */
    @Synchronized fun closeIfEmpty(): Boolean {
        if (queue.isNotEmpty()) return false
        closed = true
        return true
    }

    @Synchronized fun close() { closed = true }

    /** Whether an instruction is waiting (it stays queued). */
    @Synchronized fun pending(): Boolean = queue.isNotEmpty()
}

/** Empty replies get this many auto-nudges before a fallback model takes over or the run fails (WP-2). */
internal const val EMPTY_REPLY_RETRIES = 2

/** The auto-nudge an empty reply earns: the model must answer or call a tool instead of stalling. */
internal const val EMPTY_REPLY_NUDGE = "Continue and provide your final response or next tool call"

/** The [AgentEvent.Failed] code of a run that gave up on empty replies after nudging and falling back. */
internal const val EMPTY_REPLY_CODE = "empty_reply"

/** A durable-ledger checkpoint lands in [TaskLedgerStore] every this many executed steps. */
internal const val LEDGER_CHECKPOINT_EVERY = 5

/** Prepends the restored ledger block given back to the model on a resumed run (see [TaskLedger.renderContextBlock]). */
internal const val RESUMED_LEDGER_HEADER =
    "Resumed task state (from the durable ledger — do not repeat completed steps):\n"

/**
 * [instructions] is this run's system prompt (personalization included, see [AgentPrompt.build]); it and the tools
 * stay the same for every step so the prompt cache hits, and per-message context goes in [run]'s note instead.
 * [appTips] returns a note of earlier successful ways to work in an app, or null; it is asked once per app, the
 * first time the run sees that app's screen, and the note is added to the input right after.
 */
class AgentLoop(
    private var model: ModelClient,
    private val executor: ToolExecutor,
    private val steering: SteeringQueue,
    private val maxSteps: Int = 150,
    private val instructions: String = AgentPrompt.INSTRUCTIONS,
    private val appTips: (suspend (packageName: String) -> String?)? = null,
    /** Receives each step's [StepTimings] (logged to logcat by the app); null = not measured. */
    private val onTimings: ((StepTimings) -> Unit)? = null,
    /** The fast helper model behind `delegate`; null = the tool is not offered and the main model does everything. */
    helperModel: ModelClient? = null,
    /**
     * Input size (characters of text and reasoning) above which older parts of the run are cut down (see
     * [compact]); about a third to half of the model's window, so a long task never reaches the limit.
     */
    private val inputBudgetChars: Int = INPUT_BUDGET_CHARS,
    /** Jitter for retry waits (tests pass a seeded one). */
    private val random: kotlin.random.Random = kotlin.random.Random.Default,
    /**
     * Called once, after repeated empty replies exhausted their nudges: returns a replacement client (a
     * [com.lamsa.agent.models.RuntimeModelFallback] pick) or null to leave the model as it is.
     */
    private val swapModel: (suspend (String) -> ModelClient?)? = null,
    /** Stage-2 durable ledger: every executed tool step is recorded here and checkpointed into [ledgerStore]. */
    private val taskLedger: TaskLedger? = null,
    /** Persists [taskLedger] periodically (every [LEDGER_CHECKPOINT_EVERY] steps); null = run stays in memory only. */
    private val ledgerStore: TaskLedgerStore? = null,
    /** False for conversational turns that must not offer or execute tools. */
    private val toolsEnabled: Boolean = true,
) {
    private val helper = helperModel?.let { Helper(it, executor) }

    /**
     * The tools offered to the main model: delegate whenever there is a helper. It stays listed after the helper
     * fails (it then answers with an error), so the tool list, and with it the prompt cache, never changes mid-run.
     */
    private val tools = if (toolsEnabled) {
        executor.specs.filter { it.name != "delegate" || helper != null }
    } else {
        emptyList()
    }

    /**
     * Runs one user [message] on top of the earlier conversation [history]. With [observeFirst] the current
     * screen is added up front (side-button sheet); otherwise the model starts without one and the screen is
     * only read when a tool needs it. [images] are the photos attached to [message]; they go with the first
     * model call only. [attached] says the message carries attachments (photos or file text): content the user
     * did not write, so the run is marked as having seen third-party text (remember then saves only a guess).
     * [note] is per-message app context (the matching memories), sent as a developer message just before
     * [message] so the instructions stay the same and the prompt cache hits.
     *
     * Events are emitted synchronously: the collector has handled one (e.g. [AgentEvent.DeviceUse]) before the
     * loop moves on. Cancelling the collector cancels any in-flight model call or tool; the flow ends with
     * CancellationException.
     */
    fun run(
        history: List<InputItem>,
        message: String,
        observeFirst: Boolean,
        images: List<InputItem.UserImage> = emptyList(),
        attached: Boolean = images.isNotEmpty(),
        note: String? = null,
    ): Flow<AgentEvent> = flow {
        val failure = try {
            if (attached) executor.markThirdParty()
            // The user's own words, which a send's user_authorized is checked against once the run read other text.
            // A message with attachments may carry file text the user did not write, so it does not count.
            if (!attached) executor.userSaid(message)
            loop(history, message, observeFirst, images, note)
            return@flow
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServiceUnavailableException) {
            AgentEvent.Failed(tr("Accessibility service was turned off"))
        } catch (e: Fail) {
            AgentEvent.Failed(e.message, e.code)
        } catch (e: Exception) {
            AgentEvent.Failed(tr("Error: ${e.message}"))
        } finally {
            steering.close()
        }
        emit(failure)
    }

    private class Fail(override val message: String, val code: String? = null) : Exception(message)

    private suspend fun FlowCollector<AgentEvent>.loop(
        history: List<InputItem>,
        message: String,
        observeFirst: Boolean,
        images: List<InputItem.UserImage>,
        note: String?,
    ) {
        val input = ArrayList<InputItem>(history)
        note?.takeIf { it.isNotBlank() }?.let { input += InputItem.DeveloperText(it) }
        // A resumed BUILD run starts blind without this: the restored ledger (plan, steps, numeric facts)
        // is given back to the model as a developer message, so it never repeats completed steps.
        taskLedger
            ?.takeIf { it.subtasksSnapshot().isNotEmpty() || it.stepsSnapshot().isNotEmpty() }
            ?.let { input += InputItem.DeveloperText(RESUMED_LEDGER_HEADER + it.renderContextBlock()) }
        input += InputItem.UserText(message, images)
        // Where the newest full screen tree is in the input and that screen; older ones are cut to a one-line digest.
        // Only results that carry a screen (ToolResult.screen) count, never text that merely looks like one.
        var screenAt = -1
        var shownScreen: CompressedScreen? = null
        fun addOutput(item: InputItem, screen: CompressedScreen?) {
            if (screen != null) {
                shownScreen?.let { if (screenAt >= 0) input[screenAt] = elideScreen(input[screenAt], it) }
                screenAt = input.size
                shownScreen = screen
            }
            input += item
        }
        // Where the run has been: a revisited screen says so (facts for the model to judge, no rules).
        val journal = ScreenJournal()
        fun annotate(output: String, step: Int, action: String, screen: CompressedScreen?): String {
            val seen = screen?.let { journal.revisit(step, action, it) } ?: return output
            return ScreenJournal.withNote(output, seen)
        }
        // The latest screen the model has seen; null until it has seen one.
        var current: CompressedScreen? = null
        var deviceUsed = false
        // The run worked inside an app, instead of only opening one (see stayHonoured).
        var worked = false
        // Apps whose tips were already looked up, and the device actions taken in each app (for a new tip).
        val tipped = HashSet<String>()
        val actions = LinkedHashMap<String, MutableList<String>>()
        if (observeFirst) {
            emit(AgentEvent.DeviceUse)
            deviceUsed = true
            val observed = executor.observe()
            current = observed.screen ?: throw Fail(tr("Error: couldn't read the screen"))
            journal.revisit(0, "start", observed.screen)
            addOutput(InputItem.UserText(UntrustedDataEnvelope.wrapScreenOutput(observed.output, observed.screen.text)), observed.screen)
            observed.screenshot?.let { addImage(input, it) }
            addTips(input, observed.screen, tipped)
        }

        // Where each step's items start in the input (for compaction: the last few steps are kept whole).
        val stepStarts = ArrayList<Int>()

        /**
         * Cuts down everything before the last [keepSteps] steps: the model's older reasoning is dropped, and older
         * tool results other than screens and the latest plan are cut to their first lines. It runs rarely and in
         * one large cut (only when the input passed the budget, down to well below it), so the cached prompt
         * prefix stays the same between cuts. Returns whether anything changed.
         */
        fun compact(keepSteps: Int): Boolean {
            val keepFrom = stepStarts.getOrNull(stepStarts.size - keepSteps) ?: return false
            val names = input.filterIsInstance<InputItem.FunctionCall>().associate { it.callId to it.name }
            val lastPlan = input.indexOfLast { it is InputItem.FunctionOutput && names[it.callId] == PlanModule.NAME }
            val out = ArrayList<InputItem>(input.size)
            val moved = IntArray(input.size + 1)
            var changed = false
            for ((i, item) in input.withIndex()) {
                moved[i] = out.size
                if (i >= keepFrom || i == lastPlan || i == screenAt) {
                    out += item
                    continue
                }
                when {
                    item is InputItem.Reasoning -> changed = true
                    item is InputItem.FunctionOutput && item.output.length > TRIM_HEAD_CHARS + TRIMMED.length -> {
                        out += item.copy(output = head(item.output, TRIM_HEAD_CHARS) + TRIMMED)
                        changed = true
                    }
                    else -> out += item
                }
            }
            moved[input.size] = out.size
            if (!changed) return false
            if (screenAt >= 0) screenAt = moved[screenAt]
            for (k in stepStarts.indices) stepStarts[k] = moved[stepStarts[k]]
            input.clear()
            input.addAll(out)
            return true
        }

        /** When the input passed the budget: compacts it to well below, keeping as many recent steps as that allows. */
        fun trimToBudget() {
            if (inputSize(input) <= inputBudgetChars) return
            var keep = KEEP_STEPS
            while (keep >= MIN_KEEP_STEPS) {
                compact(keep)
                if (inputSize(input) <= inputBudgetChars * TRIM_TARGET) return
                keep /= 2
            }
        }

        var step = 0
        // The screen of the last step may still change (see Speculation); the next model call watches it.
        var watch: ScreenWatch? = null
        var overflowRetried = false
        var emptyRetries = 0
        var modelSwapped = false
        val doomLoop = DoomLoopDetector(maxConsecutiveRepeats = 2)
        while (true) {
            addSteering(input)
            if (step >= maxSteps) throw Fail(tr("Step limit exceeded"))
            step++
            emit(AgentEvent.Thinking)
            trimToBudget()

            val started = System.nanoTime()
            var restarts = 0
            var turn: ModelTurn
            while (true) {
                val next = try {
                    streamTurn(input, watch.takeIf { restarts < Speculation.MAX_RESTARTS })
                } catch (e: Overflow) {
                    // Too long for the model after all: cut down to the last couple of steps and try once more.
                    if (overflowRetried || !compact(MIN_KEEP_STEPS)) throw Fail(ModelRetry.message(e.error))
                    overflowRetried = true
                    continue
                }
                if (next != null) {
                    turn = next
                    break
                }
                // The screen changed after the model was sent it: show the new one and ask again.
                restarts++
                val observed = executor.observe()
                observed.screen?.let { current = it }
                val changedOutput = SCREEN_CHANGED + observed.output.removePrefix("# Screen\n")
                addOutput(InputItem.UserText(UntrustedDataEnvelope.wrapScreenOutput(changedOutput, observed.screen?.text)), observed.screen)
                watch = executor.takeWatch()
            }
            watch = null
            // Attached photos go with the first model call only; later steps carry the model's own reading of them.
            if (step == 1) dropAttachedImages(input)
            val millis = (System.nanoTime() - started) / 1_000_000
            turn.usage?.let { emit(AgentEvent.Usage(step, it.inputTokens, it.outputTokens, millis, it.cachedTokens)) }
            val timing = StepTimings(
                step, millis, turn.firstByteMs, turn.firstOutputMs, turn.usage?.inputTokens,
                instructions.length + textSize(input), restarts = restarts,
            )
            executor.clock.reset()
            val toolsStarted = System.nanoTime()
            val toolNames = ArrayList<String>()
            fun reportTimings() {
                val report = onTimings ?: return
                val c = executor.clock
                report(
                    timing.copy(
                        tools = toolNames, toolMs = (System.nanoTime() - toolsStarted) / 1_000_000,
                        settleMs = c.settleMs, settle = c.settle, readMs = c.readMs, shotMs = c.shotMs,
                        screenChars = c.screenChars,
                    ),
                )
            }
            if (turn.citations.isNotEmpty()) {
                executor.markThirdParty()
                emit(AgentEvent.Sources(turn.citations))
            }

            stepStarts += input.size
            if (turn.calls.isEmpty()) {
                reportTimings()
                if (turn.text.isNullOrBlank()) {
                    // A reply with neither text nor calls (reasoning only, or a length-capped stream) is a
                    // fault, never a silent success: nudge the model a couple of times, then let a fallback
                    // model take the run over once, then fail with an error the user can act on.
                    if (emptyRetries < EMPTY_REPLY_RETRIES) {
                        emptyRetries++
                        emit(AgentEvent.TextReset)
                        input += InputItem.UserText(EMPTY_REPLY_NUDGE)
                        continue
                    }
                    val swapped = if (!modelSwapped) swapModel?.invoke(EMPTY_REPLY_CODE) else null
                    if (swapped != null) {
                        model = swapped
                        modelSwapped = true
                        emptyRetries = 0
                        emit(AgentEvent.TextReset)
                        input += InputItem.UserText(EMPTY_REPLY_NUDGE)
                        continue
                    }
                    // The tools ran but the model never summarized: answer from the verified ledger instead of
                    // failing the whole run (and never invent a success the ledger does not show).
                    val ledgerSummary = taskLedger?.recoverySummary()
                    if (ledgerSummary != null) {
                        emit(AgentEvent.Finished(ledgerSummary))
                        return
                    }
                    throw Fail(
                        tr("Error: the model's reply was empty. Please try again"),
                        EMPTY_REPLY_CODE,
                    )
                }
                // A real answer arrived: the nudge budget starts over for a later empty turn.
                emptyRetries = 0
                val text = turn.text
                // The user wrote while this answer was being written: it goes on with the new instruction.
                if (!steering.closeIfEmpty()) {
                    input += turn.reasoning
                    emit(AgentEvent.Log(text))
                    input += InputItem.AssistantText(text)
                    continue
                }
                emit(AgentEvent.Finished(text))
                return
            }
            // The model answered with tool calls: the nudge budget starts over for a later empty turn.
            emptyRetries = 0
            if (!toolsEnabled) {
                throw Fail(tr("This chat reply requested a tool; please retry as a work request", "طلب رد المحادثة أداة تنفيذية؛ أعد المحاولة كطلب عمل"))
            }
            // The model's own reasoning goes back in, so the next step remembers its plan and what it tried.
            input += turn.reasoning
            if (turn.text != null) {
                emit(AgentEvent.Log(turn.text, beforeTools = true))
                input += InputItem.AssistantText(turn.text)
                val textLoop = doomLoop.recordAssistantText(turn.text)
                if (textLoop.blocked) {
                    input += InputItem.UserText(
                        textLoop.pivotHint ?: "Repetition loop detected: stop repeating the same statement and call finish with your verified results.",
                    )
                }
            }
            val runs = runnable(turn.calls)
            var ended = false
            for (call in turn.calls) {
                // Parallel calls exist so a plan update or data lookups can ride along with the action; any other
                // screen action after the first is sent back unrun, since it was chosen on a screen that is gone.
                // After a finish that the user's new instruction overrode, the rest of the turn is not run either.
                if (ended || runs.none { it === call }) {
                    input += call
                    addOutput(InputItem.FunctionOutput(call.callId, if (ended) AFTER_FINISH else ONE_ACTION), null)
                    continue
                }
                if (call.name != "finish") {
                    val toolLoop = doomLoop.recordAndEvaluate(call.name, call.argumentsJson)
                    if (toolLoop.blocked) {
                        input += call
                        addOutput(
                            InputItem.FunctionOutput(
                                call.callId,
                                "BLOCKED: ${toolLoop.pivotHint}",
                            ),
                            null,
                        )
                        continue
                    }
                }
                if (!deviceUsed && (call.name in ToolExecutor.DEVICE_TOOLS || call.name == "delegate")) {
                    // Before the helper's first look as well: the touch blocker and the service check come first.
                    emit(AgentEvent.DeviceUse)
                    deviceUsed = true
                }
                if (call.name in WORK_TOOLS) worked = true
                // finish is reported once, by the Finished event below; a card shows itself.
                val description = describe(call, current)
                val tipDescription = description
                if (call.name !in QUIET_TOOLS) emit(AgentEvent.Acting(description))

                val screenBefore = current
                val before = current?.packageName
                toolNames += call.name
                if (call.name == "delegate" && helper != null) {
                    input += call
                    val helperStartedAt = System.currentTimeMillis()
                    emit(
                        AgentEvent.ToolBadge(
                            com.lamsa.agent.app.LiveToolBadgeEvent(
                                id = call.callId,
                                toolName = call.name,
                                source = "Lamsa",
                                status = com.lamsa.agent.app.ToolBadgeStatus.RUNNING,
                                detail = description,
                                timestampMs = helperStartedAt,
                            ),
                        ),
                    )
                    if (!helper.available) {
                        emit(
                            AgentEvent.ToolBadge(
                                com.lamsa.agent.app.LiveToolBadgeEvent(
                                    id = call.callId,
                                    toolName = call.name,
                                    source = "Lamsa",
                                    status = com.lamsa.agent.app.ToolBadgeStatus.FAILED,
                                    detail = HELPER_DOWN,
                                    durationMs = (System.currentTimeMillis() - helperStartedAt).coerceAtLeast(1L),
                                ),
                            ),
                        )
                        addOutput(InputItem.FunctionOutput(call.callId, HELPER_DOWN), null)
                        continue
                    }
                    val r = runHelper(helper, call, step)
                    emit(
                        AgentEvent.ToolBadge(
                            com.lamsa.agent.app.LiveToolBadgeEvent(
                                id = call.callId,
                                toolName = call.name,
                                source = "Lamsa",
                                status = if (r.ok) {
                                    com.lamsa.agent.app.ToolBadgeStatus.SUCCEEDED
                                } else {
                                    com.lamsa.agent.app.ToolBadgeStatus.FAILED
                                },
                                detail = description,
                                durationMs = (System.currentTimeMillis() - helperStartedAt).coerceAtLeast(1L),
                                output = Helper.output(r),
                            ),
                        ),
                    )
                    val safeOutput = UntrustedDataEnvelope.wrapScreenOutput(annotate(Helper.output(r), step, description, r.screen), r.screen?.text)
                    addOutput(InputItem.FunctionOutput(call.callId, safeOutput), r.screen)
                    r.screen?.let { current = it }
                    continue
                }
                val badgeSource = if (com.lamsa.agent.mcp.McpRegistry.isMcpTool(call.name)) {
                    "MCP · ${call.name.removePrefix("mcp__").substringBefore("__")}"
                } else {
                    "Lamsa"
                }
                val toolStartMs = System.currentTimeMillis()
                val runningExecution = executionDetail(call.name, call.argumentsJson, "")
                emit(
                    AgentEvent.ToolBadge(
                        com.lamsa.agent.app.LiveToolBadgeEvent(
                            id = call.callId,
                            toolName = call.name,
                            source = badgeSource,
                            status = com.lamsa.agent.app.ToolBadgeStatus.RUNNING,
                            detail = description,
                            args = call.argumentsJson,
                            timestampMs = toolStartMs,
                            detailRef = runningExecution,
                            command = runningExecution.command,
                            cwd = runningExecution.cwd,
                        ),
                    ),
                )
                val result = executor.execute(call, current)
                val toolDurationMs = (System.currentTimeMillis() - toolStartMs).coerceAtLeast(0L)
                val badgeStatus = com.lamsa.agent.app.ToolExecutionStatusClassifier.classify(
                    call.name,
                    result.output,
                )
                if (taskLedger != null && call.name != "finish") {
                    taskLedger.recordStep(
                        call.name,
                        com.lamsa.agent.core.ExecutionPath.DIRECT_INTERNAL,
                        result.output.lineSequence().firstOrNull().orEmpty().take(160),
                        badgeStatus == com.lamsa.agent.app.ToolBadgeStatus.SUCCEEDED,
                        toolDurationMs,
                    )
                    if (ledgerStore != null && step % LEDGER_CHECKPOINT_EVERY == 0) ledgerStore.save(taskLedger)
                }
                val execution = executionDetail(call.name, call.argumentsJson, result.output)
                emit(
                    AgentEvent.ToolBadge(
                        com.lamsa.agent.app.LiveToolBadgeEvent(
                            id = call.callId,
                            toolName = call.name,
                            source = badgeSource,
                            status = badgeStatus,
                            detail = result.output.lineSequence().firstOrNull().orEmpty().take(120),
                            args = call.argumentsJson,
                            durationMs = toolDurationMs,
                            detailRef = execution,
                            command = execution.command,
                            cwd = execution.cwd,
                            stdout = execution.stdout,
                            stderr = execution.stderr,
                            exitCode = execution.exitCode,
                            cancelled = execution.cancelled,
                            timedOut = execution.timedOut,
                            output = result.output,
                        ),
                    ),
                )
                // Debug builds only: arguments and outputs carry typed text, messages and screen contents.
                if (BuildConfig.DEBUG) {
                    val safeArgs = SecretRedactor.redact(call.argumentsJson).take(300)
                    val safeOutput = SecretRedactor.redact(result.output).take(1500).replace('\n', '|')
                    TRACE.info("step=$step call=${call.name} args=$safeArgs -> $safeOutput")
                }
                // The user wrote while the run was finishing: it goes on with the new instruction instead.
                val overridden = result.finishedSummary != null && !steering.closeIfEmpty()
                val output = if (overridden) NOT_FINISHED else result.output
                input += call
                val safeOutput = UntrustedDataEnvelope.wrapScreenOutput(annotate(output, step, description, result.screen), result.screen?.text)
                addOutput(InputItem.FunctionOutput(call.callId, safeOutput), result.screen)
                result.screenshot?.let { addImage(input, it) }
                result.screen?.let { current = it }
                result.card?.let { emit(AgentEvent.Card(it)) }
                result.remembered?.let { emit(AgentEvent.Remembered(it)) }
                result.forgotten?.let { emit(AgentEvent.Forgot(it)) }
                if (appTips != null && call.name in TIP_ACTIONS &&
                    !result.output.startsWith("ERROR") && !result.output.startsWith("CANCELLED")
                ) {
                    // Opening an app counts for the app it opened; other actions for the app they acted in.
                    val pkg = if (call.name == "open_app" || call.name == "open_uri") current?.packageName else before
                    val stepText = tipStep(call, screenBefore, tipDescription)
                    if (pkg != null && pkg !in NO_TIP_PACKAGES && stepText != null) actions.getOrPut(pkg) { ArrayList() } += stepText
                }
                addTips(input, result.screen, tipped)
                if (appTips != null && result.finishedSummary != null && result.finishedOk && !overridden) {
                    // The app with the most actions; the later one on a tie.
                    actions.entries.toList().asReversed().maxWithOrNull(compareBy { it.value.size })
                        ?.let { (pkg, list) -> emit(AgentEvent.DeviceTaskDone(pkg, list.toList(), result.finishedSummary)) }
                }
                if (result.finishedSummary != null) {
                    if (overridden) {
                        ended = true
                        continue
                    }
                    reportTimings()
                    ledgerStore?.let { runCatching { it.save(taskLedger ?: return@let) } }
                    // The model's stay_in_app is not taken on its word: a game it finished or a form it filled is
                    // not something the user stays to watch, so after working in an app only live media or a call keeps it.
                    val stayHonoured = result.stayInApp && (!worked || executor.playingOrInCall())
                    emit(AgentEvent.Finished(result.finishedSummary, stayHonoured))
                    return
                }
            }
            watch = executor.takeWatch()
            reportTimings()
        }
    }

    /** Adds the user's instructions sent while the run works, as user messages; they count as the user's words. */
    private fun addSteering(input: MutableList<InputItem>) {
        for (text in steering.drain()) {
            executor.userSaid(text)
            input += InputItem.UserText(STEERING_PREFIX + text)
        }
    }

    /** Characters of text and reasoning in [input] (images not counted), for the trim budget. */
    private fun inputSize(input: List<InputItem>): Int = textSize(input) + input.sumOf {
        if (it is InputItem.Reasoning) ((it.raw["encrypted_content"] as? JsonPrimitive)?.content?.length ?: it.raw.toString().length) else 0
    }

    /** The first [max] characters of [s], never ending in half of a surrogate pair. */
    private fun head(s: String, max: Int): String {
        val cut = s.take(max)
        return if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }

    /** Runs [call] (a delegate) on [helper], showing each helper action as a progress line. */
    private suspend fun FlowCollector<AgentEvent>.runHelper(helper: Helper, call: InputItem.FunctionCall, step: Int): Helper.Result {
        val args = try {
            Json.parseToJsonElement(call.argumentsJson) as? JsonObject
        } catch (e: Exception) {
            null
        }
        val task = (args?.get("task") as? JsonPrimitive)?.content
        if (task.isNullOrBlank()) return Helper.Result(false, "ERROR: task required", null, 0, 0)
        val doneWhen = (args["done_when"] as? JsonPrimitive)?.content
        val steps = ((args["max_steps"] as? JsonPrimitive)?.content?.toIntOrNull() ?: Helper.DEFAULT_STEPS)
            .coerceIn(1, Helper.MAX_STEPS)
        emit(AgentEvent.Acting(tr("Quick helper: ${task.take(60)}")))
        return helper.run(
            task, doneWhen, steps,
            onAction = { c, screen -> emit(AgentEvent.Acting("⚡ " + describe(c, screen))) },
            onUsage = { u -> emit(AgentEvent.Usage(step, u.inputTokens, u.outputTokens, 0)) },
            interrupted = { steering.pending() },
            random = random,
        )
    }

    /** The text of an item that can carry a screen tree (a tool result or the first observation). */
    private fun screenText(item: InputItem): String? = when (item) {
        is InputItem.FunctionOutput -> item.output
        is InputItem.UserText -> item.text
        else -> null
    }

    /** [item] with [screen]'s tree replaced by its one-line digest; the result line before it stays. */
    private fun elideScreen(item: InputItem, screen: CompressedScreen): InputItem {
        val text = screenText(item) ?: return item
        val tree = screen.text
        if (tree.isEmpty()) return item

        // A screen tree is wrapped as untrusted data. Preserve its boundary while replacing only the payload.
        val open = UntrustedDataEnvelope.OPEN + "\n"
        val close = "\n" + UntrustedDataEnvelope.CLOSE
        val openAt = text.lastIndexOf(open)
        val closeAt = text.lastIndexOf(close)
        val digest = ScreenJournal.digest(screen)
        val cut = when {
            openAt >= 0 && closeAt >= openAt + open.length &&
                text.substring(openAt + open.length, closeAt) == tree ->
                text.substring(0, openAt + open.length) + digest + close + text.substring(closeAt + close.length)
            text.endsWith(tree) -> text.dropLast(tree.length) + digest
            else -> return item
        }
        return when (item) {
            is InputItem.FunctionOutput -> item.copy(output = cut)
            is InputItem.UserText -> item.copy(text = cut)
            else -> item
        }
    }

    /** Characters of text in [input] (images not counted), for the timing log. */
    private fun textSize(input: List<InputItem>): Int = input.sumOf {
        when (it) {
            is InputItem.UserText -> it.text.length
            is InputItem.AssistantText -> it.text.length
            is InputItem.DeveloperText -> it.text.length
            is InputItem.FunctionCall -> it.argumentsJson.length
            is InputItem.FunctionOutput -> it.output.length
            is InputItem.UserImage -> 0
            is InputItem.Reasoning -> 0
        }
    }

    /**
     * One model call, streaming its text and searches as events. With [watch], the live screen is compared with the
     * one the model was sent for [ScreenWatch.windowMs]; if it changes within that time, the call is cancelled and this
     * returns null (the caller shows the new screen and asks again).
     */
    private suspend fun FlowCollector<AgentEvent>.streamTurn(input: List<InputItem>, watch: ScreenWatch?): ModelTurn? = coroutineScope {
        val events = Channel<AgentEvent>(Channel.UNLIMITED)
        val streamed = AtomicBoolean(false)
        val changed = AtomicBoolean(false)
        val watching = AtomicBoolean(watch != null)
        val turn = async {
            try {
                callModel(
                    input,
                    onTextDelta = {
                        streamed.set(true)
                        events.trySend(AgentEvent.TextDelta(it))
                    },
                    onThinkingDelta = {
                        streamed.set(true)
                        events.trySend(AgentEvent.ThinkingDelta(it))
                    },
                    onSearch = {
                        // Search results are text the user did not write (see ToolExecutor.markThirdParty).
                        executor.markThirdParty()
                        streamed.set(true)
                        events.trySend(AgentEvent.Searching(it.queries, it.id))
                    },
                    onRetry = { if (streamed.getAndSet(false)) events.trySend(AgentEvent.TextReset) },
                )
            } finally {
                events.close()
            }
        }
        // The live text's hash last found to match the shown screen apart from digits (a ticking clock).
        var same = watch?.hash
        /** Whether the live screen differs from the one shown, digits aside; null when it cannot be read. */
        suspend fun differs(w: ScreenWatch): Boolean? {
            val live = executor.liveScreenHash() ?: return null
            if (live == w.hash || live == same) return false
            val print = w.print ?: return true
            if (executor.liveFingerprint() != print) return true
            same = live
            return false
        }
        val watcher = watch?.let { w ->
            launch {
                withTimeoutOrNull(w.windowMs) {
                    while (true) {
                        delay(Speculation.POLL_MS)
                        val d = differs(w) ?: break
                        if (d) {
                            changed.set(true)
                            turn.cancel()
                            break
                        }
                    }
                }
                watching.set(false)
            }
        }
        for (event in events) emit(event)
        val result = try {
            turn.await()
        } catch (e: CancellationException) {
            // Only the watcher's own cancel is absorbed; a Stop that lands at the same moment still stops the run.
            if (!changed.get() || !isActive) throw e
            null
        } finally {
            watcher?.cancel()
        }
        // Still inside the window: one last look before acting on what the model decided.
        if (result != null && watch != null && watching.get()) {
            if (differs(watch) == true) changed.set(true)
        }
        if (changed.get()) {
            if (streamed.get()) emit(AgentEvent.TextReset)
            null
        } else {
            result
        }
    }

    private suspend fun callModel(
        input: List<InputItem>,
        onTextDelta: (String) -> Unit,
        onThinkingDelta: (String) -> Unit,
        onSearch: (WebSearchCall) -> Unit,
        onRetry: () -> Unit,
    ): ModelTurn = try {
        ModelRetry.call(onRetry, random) { model.next(instructions, input, tools, onTextDelta, onSearch, onThinkingDelta) }
    } catch (e: ModelException) {
        val status = e.status
        when {
            status == 401 || status == 403 -> throw Fail(e.message ?: tr("Authentication failed"))
            ModelRetry.contextOverflow(e) -> throw Overflow(e)
            else -> throw Fail(ModelRetry.message(e), e.code)
        }
    }

    /** The input no longer fits the model's window; the loop compacts it and tries once more. */
    private class Overflow(val error: ModelException) : Exception(error.message)

    /** Adds the tip note for [screen]'s app the first time the run sees that app. */
    private suspend fun addTips(input: MutableList<InputItem>, screen: CompressedScreen?, tipped: MutableSet<String>) {
        val lookup = appTips ?: return
        val pkg = screen?.packageName ?: return
        if (pkg in NO_TIP_PACKAGES || !tipped.add(pkg)) return
        val note = try {
            lookup(pkg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        input += InputItem.UserText(note)
    }

    /** Replaces the image parts of user messages with one "[photo]" mark each, keeping the text. */
    private fun dropAttachedImages(input: MutableList<InputItem>) {
        for (i in input.indices) {
            val item = input[i]
            if (item is InputItem.UserText && item.images.isNotEmpty()) {
                val marks = List(item.images.size) { PHOTO_MARK }.joinToString(" ")
                input[i] = InputItem.UserText(if (item.text.isEmpty()) marks else "$marks ${item.text}")
            }
        }
    }

    private fun addImage(input: MutableList<InputItem>, bytes: ByteArray) {
        for (i in input.indices) {
            if (input[i] is InputItem.UserImage) input[i] = InputItem.UserText(OMITTED_SCREENSHOT)
        }
        input += InputItem.UserImage(Base64.getEncoder().encodeToString(bytes), "image/jpeg")
    }

    /**
     * its scheme and host. Null = leave the step out.
     */
    private fun tipStep(call: InputItem.FunctionCall, screen: CompressedScreen?, description: String): String? {
        val args = try {
            Json.parseToJsonElement(call.argumentsJson) as? JsonObject
        } catch (e: Exception) {
            null
        }
        return when (call.name) {
            "type_text" -> {
                val node = (args?.get("index") as? JsonPrimitive)?.intOrNull?.let { screen?.elements?.get(it) }
                val hay = listOfNotNull(node?.hint, node?.contentDescription, node?.viewId).joinToString(" ")
                if (node?.password == true || SECRET_FIELD.containsMatchIn(hay)) return null
                val label = listOfNotNull(node?.hint, node?.contentDescription).firstOrNull { it.isNotBlank() }
                    ?: node?.viewId?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                if (label != null) tr("Type into ${label.trim().take(30)}") else tr("Typed")
            }
            "open_uri" -> {
                val uri = (args?.get("uri") as? JsonPrimitive)?.content.orEmpty()
                val head = Regex("^[A-Za-z][A-Za-z0-9+.-]*:(//[^/?#]*)?").find(uri)?.value
                if (head != null) "Open link: $head" else "Open link"
            }
            // A batch may type; keep only that it was one.
            "batch" -> VERBS["batch"]?.first
            else -> description
        }
    }

    private fun describe(call: InputItem.FunctionCall, current: CompressedScreen?): String {
        val verb = VERBS[call.name]?.first ?: call.name
        val args = try {
            Json.parseToJsonElement(call.argumentsJson) as? JsonObject
        } catch (e: Exception) {
            null
        }
        val target = args?.let { a ->
            (a["index"] as? JsonPrimitive)?.intOrNull?.let { current?.labels?.get(it) }
                ?: TARGET_KEYS.firstNotNullOfOrNull { k -> (a[k] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
        }
        if (call.name == "update_plan") return PlanModule.current(args)?.let { "$verb: $it" } ?: verb
        return if (target != null) "$verb: ${target.removePrefix("/storage/emulated/0/")}" else verb
    }

    private companion object {
        const val ONE_ACTION = "NOT RUN: one phone action per turn (update_plan and data tools may go along with it). Call it again if it is still needed on the screen above."
        const val AFTER_FINISH = "NOT RUN: the user sent a new instruction before the task finished."
        const val NOT_FINISHED = "NOT FINISHED: the user sent a new instruction (below) while you were finishing. Follow it, then finish again."
        const val HELPER_DOWN = "ERROR: the helper is unavailable for the rest of this task; do this yourself."

        /**
         * Calls that act on the phone or end the turn's work: only the first of them in a turn runs, since the
         * others were chosen on a screen it may change (or after a question not yet answered).
         */
        private val SINGLE: Set<String> = ToolExecutor.DEVICE_TOOLS + setOf("delegate", "ask_user", "hand_to_user", "finish")

        /**
         * The calls of a turn that run: every update_plan and data tool (in order), and the first call that acts on
         * the phone or ends the task ([SINGLE]).
         */
        fun runnable(calls: List<InputItem.FunctionCall>): List<InputItem.FunctionCall> {
            val action = calls.firstOrNull { it.name in SINGLE }
            return calls.filter { it.name !in SINGLE || it === action }
        }

        /** Default [inputBudgetChars]. */
        const val INPUT_BUDGET_CHARS = 300_000

        /** A trim goes down to this share of the budget, so the next one is many steps away. */
        const val TRIM_TARGET = 0.6

        /** Steps kept whole by a trim (halved while the input is still too big), and the least kept. */
        const val KEEP_STEPS = 12
        const val MIN_KEEP_STEPS = 2

        /** How much of an older tool result a trim keeps. */
        const val TRIM_HEAD_CHARS = 400
        const val TRIMMED = "\n[…trimmed]"

        /** Starts the note sent when the screen changed while the model was deciding (see [Speculation]). */
        const val SCREEN_CHANGED = "# Screen changed while you were deciding (act on this one)\n"

        val QUIET_TOOLS = setOf("finish", "show_card", "remember", "forget", "delegate")

        /** Actions that make up an app tip: the ones that change the screen. */
        val TIP_ACTIONS = setOf("tap", "long_press", "type_text", "scroll", "swipe", "pinch", "rotate", "two_finger_swipe", "press_key", "open_app", "open_uri", "batch")

        /** Actions that work inside an app, as opposed to only opening one. */
        val WORK_TOOLS = TIP_ACTIONS - setOf("open_app", "open_uri") + "delegate"

        /** Fields whose input must never be kept, even as a label. */
        val SECRET_FIELD = Regex("(?i)(?<![a-z])(otp|pin|passcode|password|passwd|cvc|cvv|code)(?![a-z])|رمز|كلمة\\s*المرور|أمان")

        /** Never tipped: this app and the system UI. */
        val NO_TIP_PACKAGES = setOf(BuildConfig.APPLICATION_ID, "com.android.systemui")
        const val STEERING_PREFIX = "User instruction: "
        const val OMITTED_SCREENSHOT = "[earlier screenshot omitted]"
        const val PHOTO_MARK = HistoryBuilder.PHOTO_MARK
        val TARGET_KEYS = listOf("package", "name", "uri", "key", "text", "path", "to_dir", "from")
        fun executionDetail(
            toolName: String,
            argumentsJson: String,
            output: String,
        ): com.lamsa.agent.app.ExecutionDetail {
            val kind = when {
                toolName.contains("terminal", ignoreCase = true) || toolName.startsWith("git_") ||
                    toolName.startsWith("workspace_") || toolName == "shizuku_exec" ->
                    com.lamsa.agent.app.ExecutionKind.TERMINAL
                toolName.contains("search", ignoreCase = true) || toolName.startsWith("code_web_") ->
                    com.lamsa.agent.app.ExecutionKind.SEARCH
                toolName.contains("file", ignoreCase = true) || toolName.startsWith("list_dir") ||
                    toolName.startsWith("workspace") || toolName.contains("path", ignoreCase = true) ->
                    com.lamsa.agent.app.ExecutionKind.FILE
                ToolExecutor.DEVICE_TOOLS.contains(toolName) -> com.lamsa.agent.app.ExecutionKind.DEVICE
                else -> com.lamsa.agent.app.ExecutionKind.OTHER
            }
            val args = runCatching { org.json.JSONObject(argumentsJson) }.getOrNull()
            val command = args?.optString("command").orEmpty().ifBlank {
                args?.optString("cmd").orEmpty().ifBlank { null }
            }
            val cwd = args?.optString("cwd").orEmpty().ifBlank {
                args?.optString("working_dir").orEmpty().ifBlank { null }
            }
            val path = args?.optString("path").orEmpty().ifBlank {
                args?.optString("file").orEmpty().ifBlank { null }
            }
            val exitCode = Regex("""(?i)(?:exit(?:ed)?(?:\s+with)?(?:\s+code)?\s*[=: ]?)\s*(-?\d+)""")
                .find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("""(?i)\[exit=(-?\d+)""").find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val timedOut = Regex("""(?im)^exit=-?\d+\s+timedOut=true(?:\s|$)""").containsMatchIn(output) ||
                output.contains("timed out", ignoreCase = true)
            val cancelled = Regex("""(?im)^exit=-?\d+\s+timedOut=(?:true|false)\s+cancelled=true(?:\s|$)""").containsMatchIn(output)
            val stdout = Regex("""(?s)stdout:\s*(.*?)(?:\nstderr:|$)""").find(output)?.groupValues?.getOrNull(1)?.trim()
            val stderr = Regex("""(?s)stderr:\s*(.*)$""").find(output)?.groupValues?.getOrNull(1)?.trim()
            return com.lamsa.agent.app.ExecutionDetail(
                kind = kind,
                command = command,
                cwd = cwd,
                stdout = if (kind == com.lamsa.agent.app.ExecutionKind.TERMINAL) (stdout ?: output.take(64 * 1024)) else null,
                stderr = if (kind == com.lamsa.agent.app.ExecutionKind.TERMINAL) stderr else null,
                exitCode = exitCode,
                path = path,
                timedOut = timedOut,
                cancelled = cancelled,
            )
        }
        /** English action labels used in the agent timeline. */
        /** Tool calls and results in logcat (tag PU_TRACE), for debugging runs; debug builds only. */
        private val TRACE: java.util.logging.Logger = java.util.logging.Logger.getLogger("PU_TRACE")

        val VERBS: Map<String, Pair<String, String>> = mapOf(
            "update_plan" to ("Plan" to "Plan"),
            "workspace_create_project" to ("Create project" to "Create project"),
            "workspace_projects" to ("List projects" to "List projects"),
            "workspace_list" to ("List project files" to "List project files"),
            "workspace_read" to ("Read project file" to "Read project file"),
            "workspace_write" to ("Write project file" to "Write project file"),
            "workspace_search" to ("Search project files" to "Search project files"),
            "terminal_run" to ("Run terminal command" to "Run terminal command"),
            "terminal_session_open" to ("Open terminal session" to "Open terminal session"),
            "terminal_session_send" to ("Send terminal input" to "Send terminal input"),
            "git_status" to ("Check Git status" to "Check Git status"),
            "git_diff" to ("Review code changes" to "Review code changes"),
            "git_commit" to ("Create Git commit" to "Create Git commit"),
            "task_queue_update" to ("Update task list" to "Update task list"),
            "artifact_build_zip" to ("Build project archive" to "Build project archive"),
            "delegate" to ("Run focused helper" to "Run focused helper"),
            "tap" to ("Tap" to "Tap"), "long_press" to ("Long press" to "Long press"), "type_text" to ("Type" to "Type"),
            "scroll" to ("Scroll" to "Scroll"), "swipe" to ("Swipe" to "Swipe"), "pinch" to ("Zoom" to "Zoom"),
            "rotate" to ("Rotate" to "Rotate"), "two_finger_swipe" to ("Two-finger swipe" to "Two-finger swipe"), "press_key" to ("Key" to "Key"),
            "open_app" to ("Open app" to "Open app"), "open_uri" to ("Open link" to "Open link"),
            "list_apps" to ("App list" to "App list"), "screenshot" to ("Screenshot" to "Screenshot"), "wait" to ("Wait" to "Wait"),
            "batch" to ("Action sequence" to "Action sequence"), "ask_user" to ("Question" to "Question"),
            "hand_to_user" to ("Hand over to you" to "Hand over to you"), "finish" to ("Done" to "Done"),
            "remember" to ("Remember" to "Remember"), "forget" to ("Forget" to "Forget"), "recall" to ("Recall" to "Recall"),
            "search_conversations" to ("Search past chats" to "Search past chats"),
            "get_location" to ("Check my location" to "Check my location"), "geocode" to ("Find place" to "Find place"),
            "open_route" to ("Open directions" to "Open directions"), "remind_at" to ("Schedule reminder" to "Schedule reminder"),
            "make_routine" to ("Create routine" to "Create routine"),
            "list_dir" to ("Look in folder" to "Look in folder"), "search_files" to ("Find files" to "Find files"),
            "file_info" to ("File details" to "File details"), "mkdir" to ("Make folder" to "Make folder"),
            "move_file" to ("Move file" to "Move file"), "move_files" to ("Move files" to "Move files"),
            "copy_file" to ("Copy file" to "Copy file"), "rename_file" to ("Rename file" to "Rename file"),
            "trash_files" to ("Move to trash" to "Move to trash"),
        )
    }
}
