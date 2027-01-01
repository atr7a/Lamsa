package com.lamsa.agent.cards

import com.lamsa.agent.understand.ParcelStage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/**
 * A result card the model shows with `show_card`. Stored with the assistant message as JSON whose `kind`
 * field names the subtype. [validate] returns null when the card can be drawn, else a short reason.
 */
@Serializable
sealed interface CardSpec {
    fun validate(): String?
}

@Serializable
data class LatLng(val lat: Double, val lng: Double)

@Serializable
data class Place(
    val name: String,
    val lat: Double,
    val lng: Double,
    @SerialName("distance_m") val distanceM: Double? = null,
    @SerialName("walk_min") val walkMin: Int? = null,
    @SerialName("status_text") val statusText: String? = null,
    val phone: String? = null,
    val address: String? = null,
)

/** Places on a map. [center] is the user's location or the search origin; it is drawn as the blue dot. */
@Serializable
@SerialName("places")
data class PlacesCard(val title: String, val center: LatLng? = null, val items: List<Place> = emptyList()) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        if (items.size !in 1..MAX_PLACES) return "items must be 1–${MAX_PLACES} (${items.size})"
        center?.let { c -> coordError("center", c.lat, c.lng)?.let { return it } }
        items.forEachIndexed { i, p ->
            if (p.name.isBlank()) return "items[$i].name is empty"
            coordError("items[$i]", p.lat, p.lng)?.let { return it }
            if (p.distanceM != null && !(p.distanceM >= 0)) return "items[$i].distance_m is invalid"
            if (p.walkMin != null && p.walkMin < 0) return "items[$i].walk_min is invalid"
        }
        return null
    }

    companion object {
        const val MAX_PLACES = 10
    }
}

@Serializable
data class RouteLeg(val at: String, val kind: String, val label: String, val detail: String = "")

@Serializable
data class RouteDest(val name: String, val lat: Double? = null, val lng: Double? = null)

/** When to leave and how to get there; [departAt]/[arriveAt] are HH:mm. */
@Serializable
@SerialName("route")
data class RouteCard(
    @SerialName("depart_at") val departAt: String,
    @SerialName("arrive_at") val arriveAt: String,
    val summary: String = "",
    val legs: List<RouteLeg> = emptyList(),
    val dest: RouteDest,
) : CardSpec {
    override fun validate(): String? {
        if (!isClock(departAt)) return "depart_at must be HH:mm ($departAt)"
        if (!isClock(arriveAt)) return "arrive_at must be HH:mm ($arriveAt)"
        if (dest.name.isBlank()) return "dest.name is empty"
        if ((dest.lat == null) != (dest.lng == null)) return "dest needs lat and lng together"
        if (dest.lat != null && dest.lng != null) coordError("dest", dest.lat, dest.lng)?.let { return it }
        capError("legs", legs.size)?.let { return it }
        legs.forEachIndexed { i, leg ->
            if (leg.kind !in LEG_KINDS) return "legs[$i].kind must be one of ${LEG_KINDS.joinToString("|")} (${leg.kind})"
            if (!isClock(leg.at)) return "legs[$i].at must be HH:mm (${leg.at})"
            if (leg.label.isBlank()) return "legs[$i].label is empty"
        }
        return null
    }

    companion object {
        val LEG_KINDS = listOf("walk", "bus", "subway", "train", "car")
    }
}

@Serializable
data class EventConflict(val title: String, val start: String, val end: String)

/** A calendar event preview; [start]/[end] are ISO-8601 (date, local date-time or with offset). */
@Serializable
@SerialName("event")
data class EventCard(
    val title: String,
    val start: String,
    val end: String,
    val location: String? = null,
    @SerialName("reminder_min") val reminderMin: Int? = null,
    val conflicts: List<EventConflict> = emptyList(),
) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        val s = parseIso(start) ?: return "start must be an ISO date-time ($start)"
        val e = parseIso(end) ?: return "end must be an ISO date-time ($end)"
        if (e.isBefore(s)) return "end is before start"
        if (reminderMin != null && reminderMin < 0) return "reminder_min is invalid"
        capError("conflicts", conflicts.size)?.let { return it }
        conflicts.forEachIndexed { i, c ->
            if (parseIso(c.start) == null || parseIso(c.end) == null) return "conflicts[$i] times are not ISO"
        }
        return null
    }
}

@Serializable
data class PhotoFilter(val label: String, val uris: List<String> = emptyList())

/** Photos found on the phone, as MediaStore content:// URIs. Filter URIs must be among [uris]. */
@Serializable
@SerialName("photos")
data class PhotosCard(val title: String, val uris: List<String> = emptyList(), val filters: List<PhotoFilter> = emptyList()) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        if (uris.size !in 1..MAX_PHOTOS) return "uris must be 1–${MAX_PHOTOS} (${uris.size})"
        uris.forEachIndexed { i, u -> if (!isPhotoUri(u)) return "uris[$i] must be a photo library URI (content://media/…)" }
        val all = uris.toSet()
        capError("filters", filters.size)?.let { return it }
        filters.forEachIndexed { i, f ->
            if (f.label.isBlank()) return "filters[$i].label is empty"
            if (f.uris.isEmpty()) return "filters[$i].uris is empty"
            if (f.uris.any { it !in all }) return "filters[$i].uris must be within uris"
        }
        return null
    }

    companion object {
        const val MAX_PHOTOS = 60
    }
}

@Serializable
data class ResultItem(val title: String, val subtitle: String? = null, val meta: String? = null, val url: String? = null)

@Serializable
data class SourceLink(val title: String, val url: String)

/** Web or other search results with their sources. */
@Serializable
@SerialName("results")
data class ResultsCard(val title: String, val items: List<ResultItem> = emptyList(), val sources: List<SourceLink> = emptyList()) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        if (items.size !in 1..MAX_RESULTS) return "items must be 1–${MAX_RESULTS} (${items.size})"
        items.forEachIndexed { i, it ->
            if (it.title.isBlank()) return "items[$i].title is empty"
            if (it.url != null && !isWebUrl(it.url)) return "items[$i].url must be an http(s) URL"
        }
        capError("sources", sources.size)?.let { return it }
        sources.forEachIndexed { i, s -> if (!isWebUrl(s.url)) return "sources[$i].url must be an http(s) URL" }
        return null
    }

    companion object {
        const val MAX_RESULTS = 10
    }
}

/** A text the user may send or keep: a message, an email or a note. */
@Serializable
@SerialName("draft")
data class DraftCard(val channel: String, val to: String? = null, val subject: String? = null, val body: String) : CardSpec {
    override fun validate(): String? {
        if (channel !in CHANNELS) return "channel must be one of ${CHANNELS.joinToString("|")} ($channel)"
        if (body.isBlank()) return "body is empty"
        return null
    }

    companion object {
        val CHANNELS = listOf("sms", "email", "note")
    }
}

@Serializable
data class DigestItem(val who: String? = null, val text: String, val at: String? = null, val action: String? = null)

@Serializable
data class DigestGroup(val label: String, val tone: String, val items: List<DigestItem> = emptyList())

/** Grouped notifications or messages. */
@Serializable
@SerialName("digest")
data class DigestCard(val groups: List<DigestGroup> = emptyList()) : CardSpec {
    override fun validate(): String? {
        if (groups.isEmpty()) return "groups is empty"
        capError("groups", groups.size)?.let { return it }
        groups.forEachIndexed { i, g ->
            capError("groups[$i].items", g.items.size)?.let { return it }
            if (g.label.isBlank()) return "groups[$i].label is empty"
            if (g.tone !in TONES) return "groups[$i].tone must be one of ${TONES.joinToString("|")} (${g.tone})"
            g.items.forEachIndexed { j, it -> if (it.text.isBlank()) return "groups[$i].items[$j].text is empty" }
        }
        return null
    }

    companion object {
        val TONES = listOf("urgent", "money", "info", "muted")
    }
}

@Serializable
data class StatBar(val label: String, val value: Double)

/** One figure with an optional change and bars. */
@Serializable
@SerialName("stat")
data class StatCard(val label: String, val value: String, val delta: String? = null, val bars: List<StatBar> = emptyList()) : CardSpec {
    override fun validate(): String? {
        if (label.isBlank()) return "label is empty"
        if (value.isBlank()) return "value is empty"
        if (bars.size > MAX_BARS) return "bars exceeds the maximum of ${MAX_BARS}"
        bars.forEachIndexed { i, b -> if (!b.value.isFinite() || b.value < 0) return "bars[$i].value is invalid" }
        return null
    }

    companion object {
        const val MAX_BARS = 12
    }
}

/**
 * Made by the app, never by the model (show_card does not accept the kind): a tool needed a runtime permission
 * the settings page to open when they cannot be asked for (permanently denied, or nothing to request, such as
 * notifications below Android 13): [SETTINGS_NOTIFICATIONS], or null for the app's details page. A special access
 * that only a Settings screen grants has no permissions and names its screen: [SETTINGS_NOTIFICATION_LISTENER].
 */
@Serializable
@SerialName("permission")
data class PermissionCard(val label: String, val permissions: List<String>, val settings: String? = null) : CardSpec {
    override fun validate(): String? {
        if (label.isBlank()) return "label is empty"
        if (permissions.any { !it.startsWith("android.permission.") }) return "permissions is invalid"
        if (permissions.isEmpty() && settings == null) return "permissions is empty"
        return null
    }

    companion object {
        const val SETTINGS_NOTIFICATIONS = "notifications"

        /** Notification access (Settings › notification reading), for the notification digest tools. */
        const val SETTINGS_NOTIFICATION_LISTENER = "notification_listener"
    }
}

@Serializable
data class ParcelEvent(val at: String, val text: String)

/**
 * Board "Parcel": one delivery's stage ([status], one of [STAGES]) with its latest steps, newest first.
 */
@Serializable
@SerialName("parcel")
data class ParcelCard(
    val title: String,
    val status: String,
    val carrier: String? = null,
    val tracking: String? = null,
    val source: String? = null,
    val events: List<ParcelEvent> = emptyList(),
) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        if (ParcelStage.of(status) == null) return "status must be one of ${ParcelStage.entries.joinToString("|") { it.wire }} ($status)"
        capError("events", events.size)?.let { return it }
        events.forEachIndexed { i, e -> if (e.text.isBlank()) return "events[$i].text is empty" }
        return null
    }

    /** Older cards stored localized stage labels instead of wire values. */
    fun stage(): ParcelStage? = ParcelStage.of(status) ?: LEGACY[status]

    private companion object {
        val LEGACY = mapOf(
            "\uC811\uC218" to ParcelStage.RECEIVED,
            "\uC774\uB3D9 \uC911" to ParcelStage.IN_TRANSIT,
            "\uBC30\uC1A1 \uCD9C\uBC1C" to ParcelStage.OUT_FOR_DELIVERY,
            "\uB3C4\uCC29" to ParcelStage.DELIVERED,
        )
    }
}

/** Lists other than photo URIs hold at most this many entries. */
const val MAX_LIST = 20

private fun capError(what: String, size: Int): String? =
    if (size > MAX_LIST) "${what} exceeds the maximum of ${MAX_LIST} (${size})" else null

/**
 * Gallery images only: a MediaStore image item, a Photo Picker item, or an image document of the media provider.
 * Other MediaStore collections (files, downloads, audio, video) and other providers are never thumbnailed, copied
 * or shared as photos.
 */
private val PHOTO_URI = Regex(
    """content://(?:""" +
        """media/[A-Za-z0-9_-]+/images/media/\d+""" +
        """|media/picker(?:_get_content)?/\d+/com\.android\.providers\.media\.photopicker/media/\d+""" +
        """|com\.android\.providers\.media\.photopicker/media/\d+""" +
        """|com\.android\.providers\.media\.documents/document/image(?::|%3A)\d+""" +
        """)""",
)

fun isPhotoUri(uri: String): Boolean = PHOTO_URI.matches(uri)

fun isOfficialYoutubePage(raw: String): Boolean {
    val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
    if (uri.scheme != "https") return false
    val host = uri.host?.lowercase().orEmpty()
    val id = when {
        host == "youtu.be" -> uri.path.trim('/').takeIf { it.isNotEmpty() && '/' !in it }
        host in setOf("youtube.com", "www.youtube.com", "m.youtube.com") && uri.path == "/watch" ->
            uri.query.orEmpty().split('&').map { it.split('=', limit = 2) }
                .firstOrNull { it.firstOrNull() == "v" }?.getOrNull(1)
        else -> null
    } ?: return false
    return id.length == 11 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
}

fun isDirectMediaFileUrl(raw: String): Boolean {
    val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
    if (uri.scheme != "https" && uri.scheme != "http") return false
    val path = uri.path.lowercase()
    return listOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "avi", "mp3", "wav", "m4a", "aac", "ogg")
        .any { path.endsWith(".$it") }
}

/** An inline playable video card (local media, a direct media file, or an official YouTube page). */
@Serializable
@SerialName("video")
data class VideoCard(
    val title: String,
    val uri: String,
    val subtitle: String? = null,
    @SerialName("duration_sec") val durationSec: Int? = null,
    @SerialName("source_url") val sourceUrl: String? = null,
) : CardSpec {
    override fun validate(): String? {
        if (title.isBlank()) return "title is empty"
        val u = uri.trim()
        val local = u.startsWith("content://") || u.startsWith("file://")
        if (!local && !isOfficialYoutubePage(u) && !isDirectMediaFileUrl(u)) {
            return "uri must be local media, a direct media file URL, or an official YouTube watch URL; other video pages are not supported"
        }
        if (durationSec != null && durationSec < 0) return "duration_sec must be >= 0"
        return null
    }
}

private val CLOCK = Regex("""([01]?\d|2[0-3]):[0-5]\d""")

internal fun isClock(s: String) = CLOCK.matches(s.trim())

private fun isWebUrl(s: String) = s.startsWith("https://") || s.startsWith("http://")

private fun coordError(what: String, lat: Double, lng: Double): String? = when {
    !(lat in -90.0..90.0) -> "$what.lat must be within -90–90 ($lat)"
    !(lng in -180.0..180.0) -> "$what.lng must be within -180–180 ($lng)"
    else -> null
}

/** Parses an ISO date, local date-time or offset date-time; offsets are converted to the device zone. */
internal fun parseIso(s: String): LocalDateTime? {
    val t = s.trim()
    return try {
        OffsetDateTime.parse(t).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
    } catch (e: DateTimeParseException) {
        try {
            LocalDateTime.parse(t)
        } catch (e: DateTimeParseException) {
            try {
                LocalDate.parse(t).atStartOfDay()
            } catch (e: DateTimeParseException) {
                null
            }
        }
    }
}
