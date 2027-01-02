package com.lamsa.agent.proactive

import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.memory.MemoryKind
import com.lamsa.agent.phone.StoredNotification
import com.lamsa.agent.routine.UpcomingEvent
import com.lamsa.agent.understand.DigestGroups
import com.lamsa.agent.understand.Money
import com.lamsa.agent.understand.ParcelRecord
import com.lamsa.agent.understand.ParcelStage
import com.lamsa.agent.understand.PaymentRecord
import com.lamsa.agent.understand.UnderstoodData
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * and logs it. Rules: nothing during the quiet hours (a nudge waits for them to end while it has not expired), at
 * most [NudgeSettings.maxPerDay] a day, a dedupe key only once, and a kind the user ignored three times in a row
 * rests for a week. Nudge text is our own wording plus parsed fields; button prompts never quote third-party text.
 */
object ProactiveEngine {
    const val CHECK_EVERY_MS = 15 * 60_000L
    const val IGNORES_TO_PAUSE = 3
    const val PAUSE_MS = 7 * DAY_MS
    const val REPLY_AFTER_MS = 3 * HOUR_MS
    const val LEAVE_LOOKAHEAD_MS = 2 * HOUR_MS
    const val LEAVE_NOTICE_MS = 10 * 60_000L
    const val LEAVE_BUFFER_MS = 5 * 60_000L
    const val UNUSUAL_FACTOR = 3
    const val ROUTINE_ASKS = 3
    const val ANNIVERSARY_DAYS_BEFORE = 3L
    val SPENDING_AT: LocalTime = LocalTime.of(21, 0)
    val ANNIVERSARY_BEFORE_AT: LocalTime = LocalTime.of(9, 0)

    /** Who wins when the day's cap is near: time-critical first. */
    private val PRIORITY = listOf(
        NudgeKind.LEAVE, NudgeKind.UNUSUAL_PAYMENT, NudgeKind.REPLY, NudgeKind.TODO,
        NudgeKind.ANNIVERSARY, NudgeKind.BRIEFING, NudgeKind.DELIVERY, NudgeKind.ROUTINE,
    )

    fun plan(now: ZonedDateTime, sources: NudgeSources, settings: NudgeSettings, sent: List<SentNudge>): List<Nudge> {
        if (settings.isQuiet(now.toLocalTime())) return emptyList()
        val nowMs = now.toInstant().toEpochMilli()
        val room = settings.maxPerDay - sentOn(now.toLocalDate(), now.zone, sent)
        if (room <= 0) return emptyList()
        val seen = sent.mapTo(HashSet()) { it.dedupeKey }
        val paused = pausedKinds(sent, nowMs)
        return candidates(now, sources, settings)
            .filter { it.kind in settings.enabled && it.kind !in paused && it.dedupeKey !in seen && it.dueAt <= nowMs && nowMs < it.expiresAt }
            .distinctBy { it.dedupeKey }
            .sortedWith(compareBy<Nudge>({ PRIORITY.indexOf(it.kind) }, { it.dueAt }))
            .take(room)
    }

    /** Kinds whose time matters to the minute: their check alarm is exact (RoutineScheduler.setProactive). */
    val EXACT_KINDS = setOf(NudgeKind.LEAVE, NudgeKind.BRIEFING)

    /** How far ahead an [EXACT_KINDS] nudge takes over the alarm, so a late inexact poll cannot skip past it. */
    const val EXACT_WINDOW_MS = 2 * CHECK_EVERY_MS

    /** The next check: [at] in epoch ms; [exact] when it is an [EXACT_KINDS] nudge's due time. */
    data class NextCheck(val at: Long, val exact: Boolean)

    /** The first retry of a missed exact due time; each further failure doubles it. */
    const val RETRY_EXACT_MS = 60_000L

    /**
     * The alarm after a check that failed or ran out of time, [failures] being the failed checks before this one: the
     * [last] computed exact due time while it is still ahead (a leave alarm stays exact); once it has passed, exact
     * retries backing off 1, 2, 4, 8 minutes, then the inexact poll (never a retry every minute for ever).
     */
    fun fallbackCheck(last: NextCheck?, nowMs: Long, failures: Int = 0): NextCheck {
        val poll = NextCheck(nowMs + CHECK_EVERY_MS, exact = false)
        if (last == null) return poll
        val backoff = RETRY_EXACT_MS shl failures.coerceIn(0, 10)
        return when {
            last.exact && last.at > nowMs -> last
            last.exact && backoff < CHECK_EVERY_MS -> NextCheck(nowMs + backoff, exact = true)
            last.exact -> poll
            last.at in (nowMs + 1) until poll.at -> last
            else -> poll
        }
    }

    /**
     * When to look again: in [CHECK_EVERY_MS] at the latest, earlier when a nudge falls due. A leave time or the
     * briefing within [EXACT_WINDOW_MS] gets an exact alarm at its due time. Kinds that are off or resting, and due
     * times inside the quiet hours (they wait for the hours to end anyway), do not wake the phone.
     */
    fun nextCheck(now: ZonedDateTime, sources: NudgeSources, settings: NudgeSettings, sent: List<SentNudge>): NextCheck {
        val nowMs = now.toInstant().toEpochMilli()
        val seen = sent.mapTo(HashSet()) { it.dedupeKey }
        val paused = pausedKinds(sent, nowMs)
        val upcoming = candidates(now, sources, settings).filter {
            it.kind in settings.enabled && it.kind !in paused && it.dedupeKey !in seen && it.dueAt > nowMs && it.dueAt < it.expiresAt &&
                !settings.isQuiet(local(it.dueAt, now.zone).toLocalTime())
        }
        val soonest = upcoming.minOfOrNull { it.dueAt } ?: Long.MAX_VALUE
        // An exact alarm, once one is needed, also covers whatever falls due before it.
        val exact = upcoming.filter { it.kind in EXACT_KINDS && it.dueAt - nowMs <= EXACT_WINDOW_MS }.minOfOrNull { it.dueAt }
        if (exact != null) return NextCheck(minOf(exact, soonest), true)
        return NextCheck(minOf(nowMs + CHECK_EVERY_MS, soonest), false)
    }

    /** Events the leave nudge needs a travel time for: with a place, timed, starting within two hours. */
    fun needsTravel(nowMs: Long, events: List<UpcomingEvent>): List<UpcomingEvent> =
        events.filter { !it.allDay && !it.location.isNullOrBlank() && it.startsAt > nowMs && it.startsAt - nowMs <= LEAVE_LOOKAHEAD_MS }

    fun sentOn(day: LocalDate, zone: ZoneId, sent: List<SentNudge>): Int =
        sent.count { Instant.ofEpochMilli(it.sentAt).atZone(zone).toLocalDate() == day }

    /**
     * Kinds resting now: three ignored in a row (opened ones reset the count) pause the kind for [PAUSE_MS] from
     * the third; the count starts over after a pause.
     */
    fun pausedKinds(sent: List<SentNudge>, nowMs: Long): Set<NudgeKind> {
        val out = HashSet<NudgeKind>()
        for ((kind, list) in sent.groupBy { it.kind }) {
            var streak = 0
            var until = Long.MIN_VALUE
            for (s in list.sortedBy { it.sentAt }) {
                when (s.outcome) {
                    NudgeOutcome.OPENED -> streak = 0
                    NudgeOutcome.IGNORED -> {
                        streak++
                        if (streak >= IGNORES_TO_PAUSE) {
                            until = (s.resolvedAt ?: s.sentAt) + PAUSE_MS
                            streak = 0
                        }
                    }
                    NudgeOutcome.PENDING -> Unit
                }
            }
            if (until > nowMs) out += kind
        }
        return out
    }

    /** Every nudge the sources call for today, due or not, before the settings, the log and the cap. */
    fun candidates(now: ZonedDateTime, sources: NudgeSources, settings: NudgeSettings): List<Nudge> = buildList {
        addAll(briefing(now, sources, settings))
        addAll(leave(now, sources))
        addAll(reply(now, sources))
        addAll(anniversary(now, sources, settings))
        addAll(delivery(now, sources))
        addAll(unusualPayment(now, sources))
        addAll(todo(now, sources, settings))
        addAll(project(now, sources))
        addAll(routine(now, sources))
    }

    // ---- the kinds -------------------------------------------------------------------------------

    private fun briefing(now: ZonedDateTime, s: NudgeSources, settings: NudgeSettings): List<Nudge> {
        val day = now.toLocalDate()
        val at = ms(day.atTime(settings.briefingAt), now.zone)
        val nowMs = ms(now)
        val todayEvents = s.events.filter { !it.allDay && local(it.startsAt, now.zone).toLocalDate() == day && it.startsAt >= nowMs }
            .sortedBy { it.startsAt }
        val parcels = UnderstoodData.parcelsToday(s.parcels, now).size
        val overnightFrom = ms(day.minusDays(1).atTime(settings.quietStart), now.zone)
        val replies = s.notifications.count { it.postedAt >= overnightFrom && s.needsReply(it) }
        val body = BriefingText.body(todayEvents, parcels, replies, now.zone)
        val actions = buildList {
            add(NudgeAction.prompt("Today at a glance", BriefingText.TODAY_PROMPT))
            if (replies > 0) add(NudgeAction.prompt("See replies", BriefingText.REPLY_PROMPT))
        }
        return listOf(Nudge(NudgeKind.BRIEFING, BriefingText.TITLE, body, actions, at, at + 3 * HOUR_MS + 30 * 60_000L, "briefing:$day"))
    }

    private fun leave(now: ZonedDateTime, s: NudgeSources): List<Nudge> = s.events.mapNotNull { e ->
        if (e.allDay || e.location.isNullOrBlank()) return@mapNotNull null
        val est = s.travel[NudgeSources.leaveKey(e)] ?: return@mapNotNull null
        val travelMs = est.minutes * 60_000L
        val depart = e.startsAt - travelMs - LEAVE_BUFFER_MS
        val place = e.location.trim().take(30)
        Nudge(
            NudgeKind.LEAVE,
            tr(
                "Leave at ${hm(depart, now.zone)} to reach ${e.title.trim().take(20)} by ${hm(depart + travelMs, now.zone)}",
                "Leave at ${hm(depart, now.zone)} to reach ${e.title.trim().take(20)} by ${hm(depart + travelMs, now.zone)}",
            ),
            "About ${est.minutes} min to $place · estimated from the distance",
            listOf(
                NudgeAction("Map app", lat = est.lat, lng = est.lng, place = place),
                NudgeAction.prompt(
                    "Send \"10 min late\"",
                    "Write a message saying I'll be 10 minutes late to the ${hm(e.startsAt, now.zone)} event",
                ),
            ),
            dueAt = depart - LEAVE_NOTICE_MS,
            expiresAt = e.startsAt,
            dedupeKey = "leave:${NudgeSources.leaveKey(e)}",
        )
    }

    private fun reply(now: ZonedDateTime, s: NudgeSources): List<Nudge> {
        val nowMs = ms(now)
        return s.notifications.filter { s.needsReply(it) && nowMs - it.postedAt < DAY_MS }.map { n ->
            val who = n.title.trim().ifBlank { n.appLabel }.take(20)
            val at = hm(n.postedAt, now.zone)
            Nudge(
                NudgeKind.REPLY,
                "You haven't replied to $who yet",
                "${n.appLabel.take(20)} · message from $at",
                listOf(
                    NudgeAction.prompt(
                        "Write reply",
                        "Draft a reply to the 1:1 message that arrived in ${n.appLabel.take(20)} at $at",
                    ),
                ),
                dueAt = n.postedAt + REPLY_AFTER_MS,
                expiresAt = n.postedAt + DAY_MS,
                dedupeKey = "reply:${n.key}:${local(n.postedAt, now.zone).toLocalDate()}",
            )
        }
    }

    private fun anniversary(now: ZonedDateTime, s: NudgeSources, settings: NudgeSettings): List<Nudge> {
        val today = now.toLocalDate()
        return MemoryDates.usable(s.memories).filter { it.kind == MemoryKind.PERSON }.flatMap { m ->
            val md = MemoryDates.monthDay(m) ?: return@flatMap emptyList()
            val day = MemoryDates.nextOn(md, today)
            val text = m.text.trim().take(MEMORY_CHARS)
            val dayText = dayText(day)
            buildList {
                val before = day.minusDays(ANNIVERSARY_DAYS_BEFORE)
                if (before == today) {
                    val at = ms(today.atTime(ANNIVERSARY_BEFORE_AT), now.zone)
                    add(
                        Nudge(
                            NudgeKind.ANNIVERSARY, "3 days to go · $dayText", text,
                            listOf(NudgeAction.prompt("Pick a gift", "$text — help me pick a gift"), NudgeAction.later()),
                            at, endOf(today, now.zone), "anniversary:${m.id}:$day:before",
                        ),
                    )
                }
                if (day == today) {
                    val at = ms(today.atTime(settings.briefingAt), now.zone)
                    add(
                        Nudge(
                            NudgeKind.ANNIVERSARY, "It's today · $dayText", text,
                            listOf(NudgeAction.prompt("Draft greeting", "$text — it's today. Draft a greeting message"), NudgeAction.later()),
                            at, endOf(today, now.zone), "anniversary:${m.id}:$day:day",
                        ),
                    )
                }
            }
        }
    }

    private fun delivery(now: ZonedDateTime, s: NudgeSources): List<Nudge> = buildList {
        val nowMs = ms(now)
        for (p in s.parcels) {
            if (p.stage != ParcelStage.OUT_FOR_DELIVERY && p.stage != ParcelStage.DELIVERED && p.stage != ParcelStage.PICKUP_READY) continue
            if (nowMs - p.at > 12 * HOUR_MS) continue
            val title = when (p.stage) {
                ParcelStage.DELIVERED -> "Your parcel has arrived"
                ParcelStage.PICKUP_READY -> "Your parcel is ready for pickup"
                else -> "Your parcel arrives today"
            }
            add(
                Nudge(
                    NudgeKind.DELIVERY,
                    title,
                    "${parcelName(p)} · ${p.stage.label()}",
                    if (p.stage == ParcelStage.DELIVERED) emptyList() else listOf(NudgeAction.prompt("Where is it?", PARCEL_PROMPT)),
                    p.at, p.at + 12 * HOUR_MS, "parcel:${p.id}:${p.stage.wire}",
                ),
            )
        }
        val day = now.toLocalDate()
        val todayAll = s.payments.filter { local(it.at, now.zone).toLocalDate() == day }
        val currency = mainCurrency(todayAll)
        val today = todayAll.filter { it.currency == currency }
        if (today.isNotEmpty()) {
            val at = ms(day.atTime(SPENDING_AT), now.zone)
            val top = today.groupBy { it.merchant ?: "Unknown" }.mapValues { (_, v) -> v.sumOf { it.amountMinor } }.entries
                .sortedByDescending { it.value }.take(3).joinToString(", ") { "${it.key.take(16)} ${Money.format(it.value, currency)}" }
            val total = Money.format(today.sumOf { it.amountMinor }, currency)
            add(
                Nudge(
                    NudgeKind.DELIVERY,
                    tr("${today.size} ${if (today.size == 1) "payment" else "payments"} today · $total"),
                    top,
                    listOf(NudgeAction.prompt("See details", "Summarize today's payments")),
                    at, endOf(day, now.zone), "spending:$day",
                ),
            )
        }
    }

    private fun unusualPayment(now: ZonedDateTime, s: NudgeSources): List<Nudge> {
        val nowMs = ms(now)
        return s.payments.filter { nowMs - it.at in 0 until 12 * HOUR_MS }.mapNotNull { p ->
            val merchant = p.merchant ?: return@mapNotNull null
            val usual = s.payments.filter { it.merchant == merchant && it.currency == p.currency && it.at < p.at && p.at - it.at <= 30 * DAY_MS }
            if (usual.isEmpty()) return@mapNotNull null
            val average = usual.sumOf { it.amountMinor } / usual.size
            if (p.amountMinor <= UNUSUAL_FACTOR * average) return@mapNotNull null
            val amount = Money.format(p.amountMinor, p.currency)
            val avg = Money.format(average, p.currency)
            Nudge(
                NudgeKind.UNUSUAL_PAYMENT, "Larger payment than usual",
                "${merchant.take(16)} $amount · usually $avg",
                listOf(NudgeAction.prompt("See payments", "Check my recent payments")),
                p.at, p.at + 12 * HOUR_MS, "payment:${p.id}",
            )
        }
    }

    private fun project(now: ZonedDateTime, s: NudgeSources): List<Nudge> {
        val today = now.toLocalDate()
        val nowMs = ms(now)
        return s.projects.mapNotNull { project ->
            val updatedDay = Instant.ofEpochMilli(project.updatedAt).atZone(now.zone).toLocalDate()
            if (updatedDay == today || project.checkpointId.isBlank()) return@mapNotNull null
            val checkpoint = project.checkpointSummary?.takeIf { it.isNotBlank() } ?: project.checkpointId
            Nudge(
                NudgeKind.TODO,
                tr("Unfinished project · ${project.name}", "مشروع غير مكتمل · ${project.name}"),
                tr(
                    "${project.name} stopped at $checkpoint. Continue?",
                    "مشروع ${project.name} وقف عند $checkpoint. أكمّله؟",
                ),
                listOf(NudgeAction(label = tr("Open conversation", "فتح المحادثة"), conversationId = project.conversationId)),
                nowMs,
                nowMs + DAY_MS,
                "project:${project.id}:$updatedDay",
            )
        }
    }

    private fun todo(now: ZonedDateTime, s: NudgeSources, settings: NudgeSettings): List<Nudge> {
        val today = now.toLocalDate()
        return MemoryDates.usable(s.memories).filter { it.kind == MemoryKind.TODO }.mapNotNull { m ->
            if (MemoryDates.due(m, now.zone) != today) return@mapNotNull null
            val text = m.text.trim().take(MEMORY_CHARS)
            Nudge(
                NudgeKind.TODO, "Something is due today", text,
                listOf(NudgeAction.prompt("Do it together", "$text — it's due today. Help me"), NudgeAction.later()),
                ms(today.atTime(settings.briefingAt), now.zone), endOf(today, now.zone), "todo:${m.id}:$today",
            )
        }
    }

    private fun routine(now: ZonedDateTime, s: NudgeSources): List<Nudge> {
        val nowMs = ms(now)
        val recent = s.asks.filter { nowMs - it.at in 0 until 7 * DAY_MS && AskKinds.normalize(it.text).isNotEmpty() }
        return recent.groupBy { AskKinds.normalize(it.text) to AskKinds.band(local(it.at, now.zone).hour) }
            .filter { it.value.size >= ROUTINE_ASKS }
            .map { (key, asks) ->
                val latest = asks.maxBy { it.at }
                val sentence = AskKinds.firstSentence(latest.text).take(40)
                val hours = asks.map { local(it.at, now.zone).hour }.sorted()
                val hour = hours[hours.size / 2]
                Nudge(
                    NudgeKind.ROUTINE, "A request you make often",
                    "“$sentence” · ${asks.size} times this week, ${bandEn(key.second)}",
                    listOf(
                        NudgeAction.prompt(
                            "Make it a routine",
                            tr("${BriefingText.ROUTINE_PROMPT_EN} at ${"%02d".format(hour)}:00: $sentence"),
                        ),
                    ),
                    latest.at, latest.at + 7 * DAY_MS, "routine:${key.first}:${key.second}",
                )
            }
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** A 1:1 message still in the shade: one that was read, answered or swiped away (removedAt) needs no nudge. */
    private fun NudgeSources.needsReply(n: StoredNotification) = DigestGroups.needsReply(n, facts[n.key])

    const val PARCEL_PROMPT = "Where are the parcels arriving today?"
    private const val MEMORY_CHARS = 60

    private fun ms(t: ZonedDateTime) = t.toInstant().toEpochMilli()

    private fun ms(t: java.time.LocalDateTime, zone: ZoneId) = t.atZone(zone).toInstant().toEpochMilli()

    private fun endOf(day: LocalDate, zone: ZoneId) = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun local(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone)

    fun hm(at: Long, zone: ZoneId): String = local(at, zone).let { "%02d:%02d".format(it.hour, it.minute) }

    private fun weekday(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, java.util.Locale.US)

    /** Date label follows the selected app language. */
    private fun dayText(day: LocalDate): String = when {
        Lang.arabic -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Lang.locale))
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d", Lang.locale))
    }

    /** A normalized local-time band, rendered as "in the morning". */
    private fun bandEn(band: String): String = "in the $band"

    /** The currency most of [payments] are in (KRW when there are none). */
    fun mainCurrency(payments: List<PaymentRecord>): String =
        payments.groupingBy { it.currency }.eachCount().maxByOrNull { it.value }?.key ?: "KRW"


    fun parcelName(p: ParcelRecord): String = p.carrier ?: p.itemHint?.take(20) ?: "Parcel"
}

/** The briefing's own text (the weather line is added later by the one model call, when it works). */
object BriefingText {
    val TITLE: String get() = "Good morning"
    const val TODAY_PROMPT = "Give me today's weather, schedule, parcels and overnight notifications at a glance"
    const val REPLY_PROMPT = "Summarize the notifications that need a reply"
    const val ROUTINE_PROMPT_EN = "Make a routine: every day"


    fun body(events: List<UpcomingEvent>, parcels: Int, replies: Int, zone: ZoneId): String {
        val parts = ArrayList<String>()
        if (events.isEmpty()) {
            parts += "Nothing left on your schedule today."
        } else {
            val shown = events.take(2).joinToString(", ") { "${ProactiveEngine.hm(it.startsAt, zone)} ${it.title.trim().take(16)}" }
            parts += if (events.size > 2) "$shown and ${events.size - 2} more." else "$shown."
        }
        if (parcels > 0) parts += tr(if (parcels == 1) "1 parcel arriving today." else "$parcels parcels arriving today.")
        if (replies > 0) parts += tr(if (replies == 1) "1 message needs a reply from overnight." else "$replies messages need a reply from overnight.")
        return parts.joinToString(" ")
    }

    /**
     * The one model call of the briefing: today's weather with the hosted web search, from the city and district
     * only. Nothing from notifications, messages or the calendar goes in, and the answer is only shown (cleaned by
     * [weatherLine]); it never enters a conversation, so the web text cannot steer anything.
     */
    val WEATHER_INSTRUCTIONS: String get() = when {
        Lang.arabic -> "اكتب سطرًا عربيًا قصيرًا عن طقس اليوم لإشعار الهاتف: حالة السماء ودرجة الحرارة الصغرى ثم الكبرى بالسيلسيوس، وهل نحتاج إلى مظلة. بحد أقصى 40 حرفًا، بلا روابط أو مصادر أو نص إضافي. ابحث عن توقعات اليوم."
        else -> "You write one short English line about today's weather for a phone notification: the sky, the low→high " +
            "temperature in °C and whether an umbrella is needed, e.g. \"Sunny 4°→13°, no umbrella needed\". " +
            "At most 40 characters. No links, no sources, no other text. Search the web for today's forecast."
    }

    fun weatherAsk(area: String, day: java.time.LocalDate) = "Location: $area\nDate: $day"

    /** A coordinate rounded to 0.01° (about a kilometre) before the reverse lookup: only the district is needed. */
    fun coarse(degrees: Double): Double = Math.round(degrees * 100) / 100.0


    fun area(displayName: String?): String? {
        val parts = displayName.orEmpty().split(",").map { it.trim() }
            .filter { it.isNotEmpty() && it.none(Char::isDigit) && it != "South Korea" && it != "South Korea" }
        val coarse = parts.filter { it.endsWith("District") || it.endsWith("County") || it.endsWith("City") || it.endsWith("State") }
        return coarse.take(2).reversed().joinToString(" ").takeIf { it.isNotBlank() }
    }

    private val LINK = Regex("""\(?\[[^\]]*]\([^)]*\)\)?|https?://\S+""")
    private val MARKUP = Regex("""[*#`_>]""")

    /** The model's answer as a notification title: first line, no links or markup, at most 60 characters. */
    fun weatherLine(raw: String?): String? = raw.orEmpty().lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        ?.replace(LINK, "")?.replace(MARKUP, "")?.replace(Regex("\\s+"), " ")?.trim()?.take(60)?.takeIf { it.isNotEmpty() }
}

private const val HOUR_MS = 60 * 60_000L
private const val DAY_MS = 24 * HOUR_MS
