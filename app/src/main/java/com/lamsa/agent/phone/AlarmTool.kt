package com.lamsa.agent.phone

import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

interface AlarmSource {
    fun next(): ZonedDateTime?
    fun set(hour: Int, minute: Int, label: String, days: List<DayOfWeek>): Boolean
    fun timer(seconds: Int, label: String): Boolean
    fun inFront(): Boolean = false
}

/** Alarm and timer operations always ask for confirmation and verify what the clock app reports. */
class AlarmTool(
    private val source: AlarmSource,
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    fun next(): PhoneReply {
        val at = source.next()?.withZoneSameInstant(now().zone) ?: return PhoneReply.Ok("No alarm is scheduled")
        val today = now().toLocalDate()
        val day = when (at.toLocalDate()) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> at.monthValue.toString().padStart(2, '0') + "/" + at.dayOfMonth
        }
        val weekday = at.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        return PhoneReply.Ok("${hm(at.hour, at.minute)} ($day · $weekday)")
    }

    suspend fun set(
        hour: Int,
        minute: Int,
        label: String,
        days: List<DayOfWeek> = emptyList(),
        confirm: suspend (String) -> Boolean,
    ): PhoneReply {
        if (hour !in 0..23 || minute !in 0..59) return PhoneReply.Failed("hour must be 0-23 and minute 0-59")
        val name = clean(label)
        val onDays = days.distinct().sorted()
        val time = hm(hour, minute)
        if (!confirm(alarmSummary(time, onDays, name))) return PhoneReply.Cancelled
        val first = firstRing(hour, minute, onDays)
        val already = source.next()?.let { sameMinute(it, first) } == true
        if (!source.set(hour, minute, name, onDays)) return PhoneReply.Failed("No clock app could set the alarm")
        val what = listOfNotNull(onDays.takeIf { it.isNotEmpty() }?.let { daysText(it) }, name.ifEmpty { null })
            .joinToString(", ").let { if (it.isEmpty()) "" else " ($it)" }
        if (already) {
            return PhoneReply.Ok(
                "Requested: asked the clock app to set an alarm for $time$what. An alarm already existed at that time, " +
                    "so this app cannot distinguish whether a new one was added. Do not retry or create a duplicate.",
            )
        }
        var next: ZonedDateTime? = null
        repeat(VERIFY_TRIES) {
            wait(VERIFY_INTERVAL_MS)
            next = source.next()?.withZoneSameInstant(now().zone)
            if (next?.let { sameMinute(it, first) } == true) return PhoneReply.Ok("OK: set an alarm for $time$what")
        }
        val earlier = next?.takeIf { it.isBefore(first) }
        if (earlier != null) {
            return PhoneReply.Ok(
                "Requested: asked the clock app to set an alarm for $time$what. An earlier alarm (${hm(earlier.hour, earlier.minute)}) " +
                    "will ring first, so this app cannot verify whether the requested alarm was added. Do not retry.",
            )
        }
        return PhoneReply.Ok(
            "Could not verify: asked the clock app to set an alarm for $time but could not confirm it. Do not retry; " +
                "ask the user to check the clock app.",
        )
    }

    suspend fun timer(seconds: Int, label: String, confirm: suspend (String) -> Boolean): PhoneReply {
        if (seconds !in 1..MAX_TIMER_SECONDS) return PhoneReply.Failed("seconds must be 1-$MAX_TIMER_SECONDS")
        val name = clean(label)
        if (!confirm(timerSummary(seconds, name))) return PhoneReply.Cancelled
        val inFront = source.inFront()
        if (!source.timer(seconds, name)) return PhoneReply.Failed("No clock app could start the timer")
        val length = duration(seconds)
        val named = if (name.isEmpty()) "" else " ($name)"
        if (inFront) return PhoneReply.Ok("OK: started a $length timer$named")
        return PhoneReply.Ok(
            "Requested: asked the clock app to start a $length timer$named. The clock app was not visible, so this app " +
                "cannot verify whether it started. Do not retry or create a duplicate.",
        )
    }

    private fun clean(label: String) = label.replace(Regex("\\s+"), " ").trim().take(MAX_LABEL)
    private fun sameMinute(a: ZonedDateTime, b: ZonedDateTime) = a.toEpochSecond() / 60 == b.toEpochSecond() / 60

    private fun firstRing(hour: Int, minute: Int, days: List<DayOfWeek>): ZonedDateTime {
        val current = now()
        var at = current.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!at.isAfter(current)) at = at.plusDays(1)
        if (days.isNotEmpty()) while (at.dayOfWeek !in days) at = at.plusDays(1)
        return at
    }

    companion object {
        const val MAX_LABEL = 40
        const val MAX_TIMER_SECONDS = 86_400
        private const val VERIFY_TRIES = 6
        private const val VERIFY_INTERVAL_MS = 500L
        private val WEEKDAYS = DayOfWeek.values().take(5)
        private val WEEKEND = listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        const val ALARM_PREFIX = "Set alarm: "
        const val TIMER_PREFIX = "Start timer: "

        fun alarmSummary(time: String, days: List<DayOfWeek>, label: String) =
            "$ALARM_PREFIX$time\n${if (days.isEmpty()) "" else daysText(days)}\n$label"

        fun timerSummary(seconds: Int, label: String) = "$TIMER_PREFIX${duration(seconds)}\n$label"

        private fun hm(h: Int, m: Int) = "%02d:%02d".format(h, m)

        fun daysText(days: List<DayOfWeek>): String = when {
            days.size == 7 -> "Every day"
            days == WEEKDAYS -> "Weekdays"
            days == WEEKEND -> "Weekends"
            else -> "Every " + days.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.US) }
        }

        fun duration(seconds: Int): String {
            val parts = listOf(seconds / 3600 to " h", seconds % 3600 / 60 to " min", seconds % 60 to " s")
            return parts.filter { it.first > 0 }.joinToString(" ") { "${it.first}${it.second}" }
        }
    }
}
