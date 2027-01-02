package com.lamsa.agent.proactive

import com.lamsa.agent.memory.Confidence
import com.lamsa.agent.memory.Memory
import com.lamsa.agent.phone.StoredNotification
import com.lamsa.agent.routine.UpcomingEvent
import com.lamsa.agent.understand.NoticeFact
import com.lamsa.agent.understand.ParcelRecord
import com.lamsa.agent.understand.PaymentRecord
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import kotlin.math.ceil

/** The first message the user typed in a new conversation (what they asked for), and when. */
data class AskRecord(val text: String, val at: Long)

data class ProjectReminder(
    val id: String,
    val name: String,
    val conversationId: Long,
    val checkpointId: String,
    val checkpointSummary: String?,
    val updatedAt: Long,
)

/** How long getting to an event's place takes, estimated from the straight-line distance. */
data class TravelEstimate(val minutes: Int, val lat: Double, val lng: Double, val meters: Double)

/**
 * Everything the nudges look at, read once per check by the Android side. Pure data so the engine is testable.
 * [notifications] are the last day's (removedAt set once one left the shade); [payments] cover about two
 * months; [events] the next day and a half; [memories] only confirmed ones; [travel] is keyed by [leaveKey].
 */
data class NudgeSources(
    val notifications: List<StoredNotification> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val parcels: List<ParcelRecord> = emptyList(),
    val events: List<UpcomingEvent> = emptyList(),
    val memories: List<Memory> = emptyList(),
    val asks: List<AskRecord> = emptyList(),
    val projects: List<ProjectReminder> = emptyList(),
    val travel: Map<String, TravelEstimate> = emptyMap(),
    val nextAlarm: Long? = null,
    /** What the analysis understood of [notifications], by key; one not analysed yet is missing. */
    val facts: Map<String, NoticeFact> = emptyMap(),
) {
    companion object {
        /** The travel map's key of an event. */
        fun leaveKey(e: UpcomingEvent): String = "${e.startsAt}:${e.title.hashCode()}"
    }
}

/** English and ISO dates in memories used for anniversaries and due dates. */
object MemoryDates {
    private val ISO = Regex("""(\\d{4})-(\\d{1,2})-(\\d{1,2})""")
    private val SLASH = Regex("""^\\s*(\\d{1,2})\\s*[/.]\\s*(\\d{1,2})\\s*\\.?\\s*$""")

    fun monthDay(m: Memory): MonthDay? {
        m.date?.let { value -> monthDay(value, slash = true)?.let { return it } }
        return monthDay(m.text, slash = false)
    }

    private fun monthDay(value: String, slash: Boolean): MonthDay? {
        val groups = ISO.find(value)?.groupValues?.drop(2)
            ?: (if (slash) SLASH.find(value)?.groupValues?.drop(1) else null)
            ?: return null
        return runCatching { MonthDay.of(groups[0].toInt(), groups[1].toInt()) }.getOrNull()
    }

    /** Due dates: ISO, M/D, today, tomorrow or the day after tomorrow. */
    fun due(m: Memory, zone: ZoneId): LocalDate? {
        val said = java.time.Instant.ofEpochMilli(m.createdAt).atZone(zone).toLocalDate()
        val value = m.due ?: return null
        ISO.find(value)?.let { match ->
            return runCatching {
                LocalDate.of(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
            }.getOrNull()
        }
        SLASH.find(value)?.let { match ->
            val md = runCatching { MonthDay.of(match.groupValues[1].toInt(), match.groupValues[2].toInt()) }.getOrNull() ?: return null
            return nextOn(md, said)
        }
        return when {
            "day after tomorrow" in value.lowercase() -> said.plusDays(2)
            "tomorrow" in value.lowercase() -> said.plusDays(1)
            "today" in value.lowercase() -> said
            else -> null
        }
    }

    fun nextOn(md: MonthDay, from: LocalDate): LocalDate {
        val thisYear = md.atYear(from.year)
        return if (thisYear < from) md.atYear(from.year + 1) else thisYear
    }

    fun usable(memories: List<Memory>): List<Memory> = memories.filter { it.confidence == Confidence.SURE }
}

/** Groups repeated English requests by their first sentence and time of day. */
object AskKinds {
    private val SENTENCE_END = Regex("[.?!\\n。？！]")
    private val NUMBER = Regex("\\d+")
    private val NOT_WORD = Regex("[^\\p{L}#]")

    fun firstSentence(text: String): String = text.split(SENTENCE_END).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    fun normalize(text: String): String = firstSentence(text).lowercase().replace(NUMBER, "#").replace(NOT_WORD, "")

    fun band(hour: Int): String = when (hour) {
        in 5..10 -> "morning"
        in 11..16 -> "afternoon"
        in 17..21 -> "evening"
        else -> "night"
    }
}

/** Travel time from the straight-line distance: walking up to 1.5 km, else a city trip (transit or car). */
object Travel {
    private const val WALK_MAX_M = 1500.0
    private const val WALK_M_PER_MIN = 75.0
    private const val TRIP_BASE_MIN = 15.0
    private const val TRIP_MIN_PER_KM = 2.4
    private const val MAX_MIN = 180

    fun minutes(meters: Double): Int = when {
        meters <= 0 -> 0
        meters <= WALK_MAX_M -> ceil(meters / WALK_M_PER_MIN).toInt()
        else -> ceil(TRIP_BASE_MIN + meters / 1000.0 * TRIP_MIN_PER_KM).toInt()
    }.coerceAtMost(MAX_MIN)
}
