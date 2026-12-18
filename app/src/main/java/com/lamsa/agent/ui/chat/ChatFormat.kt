package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.tr
import com.lamsa.agent.chat.Conversation
import com.lamsa.agent.i18n.Lang
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val WEEKDAYS_EN = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WEEKDAYS_AR = arrayOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
private val WEEKDAYS get() = if (Lang.arabic) WEEKDAYS_AR else WEEKDAYS_EN

private val HOME_DATE_EN = DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.ENGLISH)
private val MONTH_DAY_EN = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val HOME_DATE_AR = DateTimeFormatter.ofPattern("EEEE، d MMMM · h:mm a", Locale.forLanguageTag("ar"))
private val MONTH_DAY_AR = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ar"))

/** "gpt-6.1-terra" → "GPT-6.1 Terra"; ids that are not `gpt-<version>-…` are shown as they are. */
fun modelDisplayName(id: String): String {
    // No model yet: an OpenAI-compatible server before one is picked.
    if (id.isBlank()) return com.lamsa.agent.i18n.tr("Choose a model")
    val parts = id.trim().split('-').filter { it.isNotEmpty() }
    // "claude-opus-5-5" → "Claude Opus 5.5" (version numbers follow the family name).
    if (parts.size >= 3 && parts[0].equals("claude", ignoreCase = true) && parts.drop(2).all { p -> p.all(Char::isDigit) }) {
        return "Claude " + parts[1].replaceFirstChar { it.uppercase() } + " " + parts.drop(2).joinToString(".")
    }
    if (parts.size < 2 || !parts[0].equals("gpt", ignoreCase = true)) return id.trim()
    val words = parts.drop(2).joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    return "GPT-${parts[1]}" + if (words.isEmpty()) "" else " $words"
}

/** The short name in the top-bar chip: "gpt-6.1-terra" → "Terra". */
fun modelChipName(id: String): String {
    val display = modelDisplayName(id)
    if (display.startsWith("Claude ")) return display.removePrefix("Claude ")
    if (!display.startsWith("GPT-")) return display
    val space = display.indexOf(' ')
    return if (space < 0) display else display.substring(space + 1)
}

private fun zoned(millis: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(zone)

private fun daysBetween(then: Long, now: Long, zone: ZoneId): Long =
    ChronoUnit.DAYS.between(zoned(then, zone).toLocalDate(), zoned(now, zone).toLocalDate())


fun homeDateLine(now: Long, zone: ZoneId): String {
    val t = zoned(now, zone)
    if (Lang.arabic) return HOME_DATE_AR.format(t)
    return HOME_DATE_EN.format(t)
}

/** Drawer sections in order: Pinned (if any), Today, Yesterday, Previous 7 days, Older; empty sections are left out. */
fun groupConversations(list: List<Conversation>, now: Long, zone: ZoneId): List<Pair<String, List<Conversation>>> {
    val pinned = list.filter { it.isPinned }
    val unpinned = list.filterNot { it.isPinned }
    val labels = listOf(tr("Today", "اليوم"), tr("Yesterday", "أمس"), tr("Previous 7 days", "آخر 7 أيام"), tr("Older", "أقدم"))
    val buckets = List(labels.size) { mutableListOf<Conversation>() }
    for (c in unpinned) {
        val days = daysBetween(c.updatedAt, now, zone)
        val index = when {
            days <= 0 -> 0
            days == 1L -> 1
            days < 7 -> 2
            else -> 3
        }
        buckets[index] += c
    }
    val out = mutableListOf<Pair<String, List<Conversation>>>()
    if (pinned.isNotEmpty()) {
        out += tr("Pinned", "المثبّتة") to pinned
    }
    for (i in labels.indices) {
        if (buckets[i].isNotEmpty()) out += labels[i] to buckets[i].toList()
    }
    return out
}

/** Drawer row time: "19:20" today, a weekday within the last 7 days, otherwise "10.25". */
fun conversationTime(updatedAt: Long, now: Long, zone: ZoneId): String {
    val t = zoned(updatedAt, zone)
    val days = daysBetween(updatedAt, now, zone)
    return when {
        days <= 0 -> "%02d:%02d".format(t.hour, t.minute)
        days < 7 -> WEEKDAYS[t.dayOfWeek.value - 1]
        else -> monthDay(t.toLocalDate())
    }
}


fun relativeDay(updatedAt: Long, now: Long, zone: ZoneId): String {
    val t = zoned(updatedAt, zone)
    val days = daysBetween(updatedAt, now, zone)
    return when {
        days <= 0 -> "%02d:%02d".format(t.hour, t.minute)
        days == 1L -> tr("Yesterday")
        days < 7 -> tr("${days}d ago")
        else -> monthDay(t.toLocalDate())
    }
}

private fun monthDay(d: LocalDate) = if (Lang.arabic) MONTH_DAY_AR.format(d) else MONTH_DAY_EN.format(d)
