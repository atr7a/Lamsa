package com.lamsa.agent.phone

import com.lamsa.agent.i18n.tr
import kotlinx.coroutines.delay

/** The phone's outgoing calls; Android's is [AndroidCallSource]. */
interface CallSource {
    /** The CALL_PHONE permission is granted. */
    fun canCall(): Boolean

    /** Asks the phone to place the call; false when this device cannot make phone calls. */
    fun call(number: String): Boolean

    /** A call is being placed or is connected. */
    fun inCall(): Boolean
}

/**
 * call: places a phone call to a number or to the one contact a name matches. [confirm] decides whether the
 * call goes out (the confirmation card, or the user's own words); afterwards the tool checks that a call really
 * started, because the phone answers nothing when it refuses one.
 */
class CallTool(
    private val source: CallSource,
    private val resolver: RecipientResolver,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    /** [confirm] gets the recipient and the card's summary; nothing is dialled unless it returns true. */
    suspend fun call(to: String, confirm: suspend (Recipient.Found, String) -> Boolean): PhoneReply {
        val who = when (val r = resolver.resolve(to)) {
            is Recipient.Found -> r
            is Recipient.Unclear -> return PhoneReply.Failed(r.reason)
            Recipient.NeedsContacts -> return PhoneReply.PermissionNeeded(ContactsTool.LABEL, ContactsTool.PERMISSIONS)
        }
        if (!source.canCall()) return NEEDED
        if (source.inCall()) return PhoneReply.Failed("A call is already in progress; no new call was placed.")
        if (!confirm(who, confirmSummary(who))) return PhoneReply.Cancelled
        try {
            if (!source.call(who.number)) return PhoneReply.Failed("This device could not start the call.")
        } catch (e: SecurityException) {
            return NEEDED
        }
        repeat(VERIFY_TRIES) {
            wait(VERIFY_INTERVAL_MS)
            if (source.inCall()) {
                return PhoneReply.Ok("OK: Calling ${who.shown}. The call screen is open; do not interact further and finish with stay_in_app=true.")
            }
        }
        // Not seen: never dial again (a second call on top of a slow first one).
        return PhoneReply.Ok(
            "Could not confirm whether the call to ${who.shown} started. Do not call again; ask the user to check the screen. " +
                "Emergency numbers only open the dialer.",
        )
    }

    companion object {
        val LABEL get() = tr("Phone calls")
        val PERMISSIONS = listOf("android.permission.CALL_PHONE")
        private val NEEDED get() = PhoneReply.PermissionNeeded(LABEL, PERMISSIONS)
        private const val VERIFY_TRIES = 8
        private const val VERIFY_INTERVAL_MS = 500L

        /** Starts the card summary of a call (see confirmCopy): the number, then the contact's name on its own line. */
        val CONFIRM_PREFIX get() = "" + tr("Call → ")

        fun confirmSummary(who: Recipient.Found) = "$CONFIRM_PREFIX${who.number}\n${who.name.orEmpty()}"
    }
}
