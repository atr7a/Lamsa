package com.lamsa.agent.routine

import java.time.DayOfWeek

/** English wording for routine triggers, conditions and actions. */
object RoutineText {
    private val WEEKDAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private val SHORT = mapOf(
        DayOfWeek.MONDAY to "Mon", DayOfWeek.TUESDAY to "Tue", DayOfWeek.WEDNESDAY to "Wed", DayOfWeek.THURSDAY to "Thu",
        DayOfWeek.FRIDAY to "Fri", DayOfWeek.SATURDAY to "Sat", DayOfWeek.SUNDAY to "Sun",
    )
    private val FULL = mapOf(
        DayOfWeek.MONDAY to "Monday", DayOfWeek.TUESDAY to "Tuesday", DayOfWeek.WEDNESDAY to "Wednesday",
        DayOfWeek.THURSDAY to "Thursday", DayOfWeek.FRIDAY to "Friday", DayOfWeek.SATURDAY to "Saturday",
        DayOfWeek.SUNDAY to "Sunday",
    )

    fun dayLabel(day: DayOfWeek): String = SHORT.getValue(day)

    fun days(days: Set<DayOfWeek>): String = when {
        days.isEmpty() || days.size == 7 -> "Every day"
        days == WEEKDAYS -> "Weekdays"
        days == WEEKEND -> "Weekends"
        days.size == 1 -> FULL.getValue(days.first())
        else -> days.sorted().joinToString(", ") { dayLabel(it) }
    }

    fun clock(hour: Int, minute: Int) = "%02d:%02d".format(hour, minute)

    fun whenText(t: Trigger, appName: (String) -> String? = { null }): String = when (t) {
        is Trigger.Time -> "${clock(t.hour, t.minute)} · ${days(t.days)}"
        is Trigger.Place -> if (t.on == PlaceEdge.ENTER) "Arrive at ${t.name}" else "Leave ${t.name}"
        is Trigger.Notification -> {
            val app = t.packageName?.let { appName(it) ?: it }
            when {
                app != null && t.keyword != null -> "$app notification · '${t.keyword}'"
                app != null -> "When a $app notification arrives"
                else -> "When a '${t.keyword}' notification arrives"
            }
        }
        is Trigger.Device -> when (t.kind) {
            DeviceKind.CHARGER_CONNECTED -> "When charging starts"
            DeviceKind.BLUETOOTH_CONNECTED -> if (t.detail != null) "When '${t.detail}' connects" else "When a Bluetooth device connects"
            DeviceKind.HEADSET_PLUGGED -> "When earphones connect"
            DeviceKind.WIFI_CONNECTED -> if (t.detail != null) "When Wi-Fi '${t.detail}' connects" else "When Wi-Fi connects"
        }
        is Trigger.BeforeEvent -> "${minutes(t.minutes)} before an event with a location"
    }

    fun minutes(value: Int): String = when {
        value < 60 -> "$value min"
        value % 60 == 0 -> if (value / 60 == 1) "1 hour" else "${value / 60} hours"
        else -> "${value / 60} h ${value % 60} min"
    }

    fun conditionChips(c: Conditions): List<String> = buildList {
        c.days?.let { add(if (it == WEEKDAYS) "Weekdays only" else if (it == WEEKEND) "Weekends only" else days(it)) }
        if (c.timeFrom != null && c.timeTo != null) add("${RoutineJson.clockText(c.timeFrom)}–${RoutineJson.clockText(c.timeTo)}")
        if (c.onlyWhenUnlocked) add("While unlocked")
        when {
            c.cooldownMin >= Conditions.ONCE_A_DAY -> add("Once a day")
            c.cooldownMin == 0 -> add("Every time")
            c.cooldownMin != Conditions.DEFAULT_COOLDOWN_MIN -> add("Once every ${minutes(c.cooldownMin)}")
        }
    }

    fun steps(a: RoutineAction, appName: (String) -> String? = { null }): List<RoutineStep> = when (a) {
        is RoutineAction.Ask -> a.steps.ifEmpty { listOf(RoutineStep(short(a.prompt), a.needsDevice)) }
        is RoutineAction.Notify -> listOf(RoutineStep("Notify: ${short(a.text)}"))
        is RoutineAction.OpenApp -> {
            val app = a.label ?: appName(a.packageName) ?: a.packageName
            listOf(RoutineStep("Open $app", device = true))
        }
    }

    private fun short(value: String): String {
        val line = value.replace(Regex("\\s+"), " ").trim()
        return if (line.length <= SHORT_CHARS) line else line.take(SHORT_CHARS - 1).trimEnd() + "…"
    }

    private const val SHORT_CHARS = 40
}
