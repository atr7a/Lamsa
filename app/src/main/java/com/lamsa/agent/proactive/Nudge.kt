package com.lamsa.agent.proactive

import com.lamsa.agent.cards.CardAction
import kotlinx.serialization.Serializable
import java.time.LocalTime

/** Proactive notification categories shown in the NudgeSettings board. */
@Serializable
enum class NudgeKind(val label: String, val sub: String) {
    BRIEFING("Morning briefing", "Weather · schedule · parcels · overnight notifications"),
    LEAVE("Time to leave", "For events with a place, 10 minutes before you need to go · places are looked up on OpenStreetMap"),
    REPLY("Unanswered reply", "When a 1:1 message has sat for over 3 hours"),
    ANNIVERSARY("Anniversaries", "Birthdays and anniversaries you saved, 3 days before and the morning of"),
    DELIVERY("Parcels · payments", "Arrivals right away, payments as a daily total at 9 PM"),
    UNUSUAL_PAYMENT("Unusual payment", "Right away when it is over 3x the usual at the same place"),
    TODO("To-do deadline", "Things you said, like \"I have to do ~ by tomorrow\""),
    ROUTINE("Repeated request → routine suggestion", "When you make the same request more than 3 times a week");
}

/** A nudge button. Prompt buttons never carry user authorization to send. */
@Serializable
data class NudgeAction(
    val label: String,
    val prompt: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val place: String? = null,
    val conversationId: Long? = null,
) {
    fun cardAction(): CardAction? = when {
        prompt != null -> CardAction.Prompt(prompt)
        lat != null && lng != null -> CardAction.Navigate(lat, lng, place.orEmpty())
        place != null -> CardAction.OpenUrl("https://www.google.com/maps/search/?api=1&query=" + java.net.URLEncoder.encode(place, "UTF-8"))
        else -> null
    }

    companion object {
        fun prompt(label: String, text: String) = NudgeAction(label, prompt = text)
        fun later() = NudgeAction("Later")
    }
}

@Serializable
data class Nudge(
    val kind: NudgeKind,
    val title: String,
    val body: String,
    val actions: List<NudgeAction>,
    val dueAt: Long,
    val expiresAt: Long,
    val dedupeKey: String,
) {
    val id: String get() = dedupeKey
    companion object { const val MAX_BUTTONS = 2 }
}

@Serializable
enum class NudgeOutcome { PENDING, OPENED, IGNORED }

@Serializable
data class SentNudge(
    val nudge: Nudge,
    val sentAt: Long,
    val outcome: NudgeOutcome = NudgeOutcome.PENDING,
    val resolvedAt: Long? = null,
) {
    val kind: NudgeKind get() = nudge.kind
    val dedupeKey: String get() = nudge.dedupeKey
}

/** User settings for proactive notifications. */
data class NudgeSettings(
    val enabled: Set<NudgeKind> = NudgeKind.entries.toSet(),
    val briefingAt: LocalTime = DEFAULT_BRIEFING,
    val quietStart: LocalTime = DEFAULT_QUIET_START,
    val quietEnd: LocalTime = DEFAULT_QUIET_END,
    val maxPerDay: Int = DEFAULT_MAX_PER_DAY,
) {
    fun withQuiet(on: Boolean, startMin: Int, endMin: Int): NudgeSettings =
        if (!on) copy(quietStart = LocalTime.MIDNIGHT, quietEnd = LocalTime.MIDNIGHT)
        else copy(quietStart = LocalTime.of(startMin / 60, startMin % 60), quietEnd = LocalTime.of(endMin / 60, endMin % 60))

    fun isQuiet(t: LocalTime): Boolean = when {
        quietStart == quietEnd -> false
        quietStart < quietEnd -> t >= quietStart && t < quietEnd
        else -> t >= quietStart || t < quietEnd
    }

    companion object {
        val DEFAULT_BRIEFING: LocalTime = LocalTime.of(7, 30)
        val DEFAULT_QUIET_START: LocalTime = LocalTime.of(23, 0)
        val DEFAULT_QUIET_END: LocalTime = LocalTime.of(7, 0)
        const val DEFAULT_MAX_PER_DAY = 3
    }
}
