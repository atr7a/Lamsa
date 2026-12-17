package com.lamsa.agent.phone

import com.lamsa.agent.i18n.tr
import com.lamsa.agent.cards.CardActions

/** Who started the run; a write confirmed on a card (calendar_add / photos_album with confirmed=true) needs the user. */
sealed interface RunTrigger {
    /** The user typed (or dictated) the message in the chat. */
    data object Typed : RunTrigger

    /** A card button sent [prompt] (card-originated runs). */
    data class CardButton(val prompt: String) : RunTrigger

    /** Anything else: the assistant overlay, a routine, a notification. */
    data object Other : RunTrigger
}

enum class ConfirmKind { EVENT, ALBUM }

/**
 * Whether a confirmed write may go ahead, before the card itself is compared. Pure.
 *
 * Allowed only when the user started this run, by typing or by that card's own button, and no third-party text
 * has entered the run (a web page or a screen could otherwise ask for the save). The matching card must also be in
 * the stored history, which the tools check: cards shown in the current run are not stored yet, so a card the
 * model showed with show_card in this run never confirms itself.
 */
object ConfirmGate {
    private val ALBUM_SOME = Regex("""Make an album from photos \d+(?:, \d+)*""")

    /** Null when allowed, else the reason given back to the model. */
    /**
     * [historyTainted]: an earlier run of this conversation read third-party text, so the history may carry it
     * A typed confirmed write is then refused; the card's own button still saves, since the user tapped it.
     */
    fun refusal(kind: ConfirmKind, trigger: RunTrigger, tainted: Boolean, historyTainted: Boolean = false): String? {
        val byUser = when (trigger) {
            RunTrigger.Typed -> true
            is RunTrigger.CardButton -> isOwnButton(kind, trigger.prompt)
            RunTrigger.Other -> false
        }
        val what = if (kind == ConfirmKind.EVENT) "[${tr("Save as is")}]" else "[${tr("Make album")}]"
        return when {
            !byUser -> tr(
                "Only the user can confirm: they tap $what on the card or say so themselves. Call again without confirmed, show the card and wait.",
                "The user must tap the card's $what button or say it directly before saving. Call without confirmed to show the card and wait.",
            )
            tainted -> "This task read content from another source (web, screen, or photo), so it cannot save without confirmation. Call again without confirmed to show the card."
            historyTainted && trigger !is RunTrigger.CardButton ->
                "This conversation read content from another source such as a notification, message, or web page, so it cannot save without confirmation. Call without confirmed to show the card."
            else -> null
        }
    }

    private fun isOwnButton(kind: ConfirmKind, prompt: String): Boolean = when (kind) {
        ConfirmKind.EVENT -> prompt in CardActions.saveEventTexts
        ConfirmKind.ALBUM -> prompt == CardActions.ALBUM_ALL_EN || ALBUM_SOME.matches(prompt)
    }
}
