package com.lamsa.agent.phone

import android.view.KeyEvent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A volume the user can set: [id] is the tool argument, [label] its name in replies. */
enum class VolumeStream(val id: String, val label: String) {
    MEDIA("media", "media"),
    RING("ring", "ring"),
    ALARM("alarm", "alarm"),
    CALL("call", "call"),
    ;

    companion object {
        fun of(id: String): VolumeStream? = entries.firstOrNull { it.id == id }
    }
}

enum class RingerMode(val id: String, val label: String) {
    SOUND("sound", "sound"),
    VIBRATE("vibrate", "vibrate"),
    SILENT("silent", "silent"),
    ;

    companion object {
        fun of(id: String): RingerMode? = entries.firstOrNull { it.id == id }
    }
}

/** A media button: [keyCode] is its KeyEvent code, [phrase] what the reply says was asked for. */
enum class MediaAction(val id: String, val keyCode: Int, val phrase: String) {
    PLAY("play", KeyEvent.KEYCODE_MEDIA_PLAY, "play"),
    PAUSE("pause", KeyEvent.KEYCODE_MEDIA_PAUSE, "pause"),
    TOGGLE("toggle", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "play/pause toggle"),
    NEXT("next", KeyEvent.KEYCODE_MEDIA_NEXT, "next track"),
    PREVIOUS("previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS, "previous track"),
    STOP("stop", KeyEvent.KEYCODE_MEDIA_STOP, "stop"),
    ;

    companion object {
        fun of(id: String): MediaAction? = entries.firstOrNull { it.id == id }
    }
}

/** What became of a torch change. */
enum class TorchResult { DONE, NO_FLASH, IN_USE, FAILED }

data class BatteryLevel(val percent: Int, val charging: Boolean)

/**
 * The phone's quick controls and state, through public APIs that need no runtime permission; Android's is
 * [AndroidControlsSource]. A status read may throw or answer null: the tool then leaves that field out.
 */
interface ControlsSource {
    /** Turns the back camera's flash on or off. */
    fun torch(on: Boolean): TorchResult

    /** True when the device has one fixed volume (a TV, some tablets): nothing below can change. */
    fun volumeFixed(): Boolean

    fun maxVolume(stream: VolumeStream): Int

    fun volume(stream: VolumeStream): Int

    /** Throws [SecurityException] when the change would switch Do Not Disturb (the app has no policy access). */
    fun setVolume(stream: VolumeStream, level: Int)

    fun ringer(): RingerMode?

    /** Throws [SecurityException] like [setVolume]. */
    fun setRinger(mode: RingerMode)

    /** Presses and releases a media button; whichever player holds the media session gets it. */
    fun mediaKey(keyCode: Int)

    fun musicActive(): Boolean

    fun battery(): BatteryLevel?

    fun doNotDisturb(): Boolean?

    fun airplaneMode(): Boolean

    /** "wifi", "cellular", "other" (connected some other way) or "none". */
    fun network(): String

    fun freeStorageBytes(): Long
}

/**
 * flashlight, set_volume, media_control and device_status: one-call controls that need no screen work. Nothing
 * here asks for confirmation, since every change is harmless and undone by the opposite call. [pause] waits for
 * a player to react before media_control reads whether sound is playing.
 */
class ControlsTool(
    private val source: ControlsSource,
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
) {
    fun flashlight(on: Boolean): PhoneReply = when (source.torch(on)) {
        TorchResult.DONE -> PhoneReply.Ok(if (on) "OK: flashlight on" else "OK: flashlight off")
        TorchResult.NO_FLASH -> PhoneReply.Failed("This phone has no flashlight (camera flash)")
        TorchResult.IN_USE -> PhoneReply.Failed("Another app is using the camera, so the flashlight cannot change. Close the camera app and try again.")
        TorchResult.FAILED -> PhoneReply.Failed("Could not change the flashlight")
    }

    /** Sets [stream]'s level to [percent] of its maximum and/or the ringer mode; a blank [stream] is media. */
    fun volume(stream: String?, percent: Int?, ringer: String?): PhoneReply {
        val target = stream.wire()?.let { VolumeStream.of(it) ?: return PhoneReply.Failed("stream must be one of ${VolumeStream.entries.map { s -> s.id }}") }
            ?: VolumeStream.MEDIA
        val mode = ringer.wire()?.let { RingerMode.of(it) ?: return PhoneReply.Failed("ringer must be one of ${RingerMode.entries.map { m -> m.id }}") }
        if (percent == null && mode == null) return PhoneReply.Failed("percent or ringer required")
        if (percent != null && percent !in 0..100) return PhoneReply.Failed("percent must be 0-100")
        if (source.volumeFixed()) return PhoneReply.Failed("This device has fixed volume; it cannot be changed")

        var levelNow: String? = null
        var ringerSet = false
        try {
            if (mode != null) {
                source.setRinger(mode)
                val now = source.ringer()
                if (now != null && now != mode) return PhoneReply.Failed("Ringer mode did not change (now: ${now.label}). $USE_QUICK_SETTINGS")
                ringerSet = true
            }
            if (percent != null) {
                val max = source.maxVolume(target)
                if (max <= 0) return PhoneReply.Failed("Could not read ${target.label} volume")
                val wanted = level(percent, max)
                source.setVolume(target, wanted)
                // Read back: the phone may keep a minimum (alarm, call) or refuse the change in its current mode.
                val now = source.volume(target)
                levelNow = "${target.label} volume ${percentOf(now, max)}% ($now/$max)" +
                    if (now == wanted) "" else " — differs from the requested $percent% (this stream's allowed range or the current mode may be why)"
            }
        } catch (e: SecurityException) {
            return PhoneReply.Failed(DND_BLOCKED + if (ringerSet) " (ringer mode changed to ${mode?.label})" else "")
        }
        // The ringer is read last: a ring level of 0 or above 0 moves it too.
        val ringerNow = if (mode == null) null else "ringer ${(runCatching { source.ringer() }.getOrNull() ?: mode).label}"
        return PhoneReply.Ok("OK: " + listOfNotNull(ringerNow, levelNow).joinToString(", "))
    }

    /**
     * Sends a media button. Nothing tells the app whether a player took it, so the reply says only that it was
     * asked for, plus whether sound is playing a moment later.
     */
    fun media(action: String): PhoneReply {
        val a = action.wire()?.let { MediaAction.of(it) } ?: return PhoneReply.Failed("action must be one of ${MediaAction.entries.map { it.id }}")
        try {
            source.mediaKey(a.keyCode)
        } catch (e: RuntimeException) {
            return PhoneReply.Failed("Could not send the media button")
        }
        pause(SETTLE_MS)
        val playing = runCatching { source.musicActive() }.getOrNull()
        val state = when {
            playing == null -> ""
            a == MediaAction.PLAY && !playing -> " No sound yet: no player may have received it; if needed, open a music app and play."
            (a == MediaAction.PAUSE || a == MediaAction.STOP) && playing -> " Sound is still playing: the app may not honor the media button."
            playing -> " Sound is playing now."
            else -> " No sound is playing now."
        }
        return PhoneReply.Ok("OK: requested ${a.phrase} (cannot tell whether a player received it).$state")
    }

    /** The phone's state as compact JSON; a value the phone would not give is left out. */
    fun status(): PhoneReply {
        val json = buildJsonObject {
            read { source.battery() }?.let { b ->
                putJsonObject("battery") {
                    put("percent", b.percent)
                    put("charging", b.charging)
                }
            }
            val volumes = STATUS_STREAMS.mapNotNull { s -> read { percentOrNull(source.volume(s), source.maxVolume(s)) }?.let { s.id to it } }
            if (volumes.isNotEmpty()) putJsonObject("volume") { volumes.forEach { (id, percent) -> put(id, percent) } }
            read { source.ringer() }?.let { put("ringer", it.id) }
            read { source.doNotDisturb() }?.let { put("do_not_disturb", it) }
            read { source.airplaneMode() }?.let { put("airplane_mode", it) }
            read { source.network() }?.let { put("network", it) }
            // Decimal gigabytes with one decimal, as the phone's own storage screen counts.
            read { source.freeStorageBytes() }?.takeIf { it >= 0 }?.let { put("storage_free_gb", (it / 1e8).roundToLong() / 10.0) }
        }
        if (json.isEmpty()) return PhoneReply.Failed("Could not read the phone status")
        return PhoneReply.Ok(json.toString())
    }

    private inline fun <T : Any> read(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        null
    }

    /** A tool argument as its lower-case id; blank reads as not given. */
    private fun String?.wire(): String? = this?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun percentOrNull(level: Int, max: Int): Int? = if (max > 0) percentOf(level, max) else null

    companion object {
        /** How long a player gets to react before media_control reads whether sound is playing. */
        const val SETTLE_MS = 400L

        private val STATUS_STREAMS = listOf(VolumeStream.MEDIA, VolumeStream.RING, VolumeStream.ALARM)

        private const val USE_QUICK_SETTINGS = "Open Quick Settings on the screen to change it directly."

        /** For the model: Android refused because the change would switch Do Not Disturb, which only the user can allow. */
        const val DND_BLOCKED = "This change switches Do Not Disturb, so the app needs the phone settings' 'Do Not Disturb access' permission before it can do it. " +
            "Until allowed, $USE_QUICK_SETTINGS"

        /** [percent] of [max] as a volume step, rounded; anything above 0% is at least step 1 (never silent). */
        fun level(percent: Int, max: Int): Int {
            val scaled = (percent * max / 100.0).roundToInt()
            return if (percent > 0 && scaled == 0) 1 else scaled
        }

        fun percentOf(level: Int, max: Int): Int = (level * 100.0 / max).roundToInt().coerceIn(0, 100)
    }
}
