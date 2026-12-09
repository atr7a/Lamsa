package com.lamsa.agent.voice.live

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.core.content.ContextCompat

/**
 * The live session's audio: microphone captures PCM16 mono 16 kHz ([read]) and the answer plays on a PCM16
 * mono 24 kHz stream ([play]). The mic source asks the system for echo cancellation and noise suppression
 * (and enables the platform effects where the device has them), so the model hears speech, not itself.
 */
class LiveAudio {

    private var record: AudioRecord? = null
    private var track: AudioTrack? = null
    private var recordBuf: ByteArray = ByteArray(0)

    /** Opens both ends; false when the permission is missing or the device refuses the format. */
    @SuppressLint("MissingPermission")
    fun open(context: Context): Boolean {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val inMin = AudioRecord.getMinBufferSize(LiveProtocol.INPUT_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (inMin <= 0) return false
        recordBuf = ByteArray(CHUNK_MS * LiveProtocol.INPUT_SAMPLE_RATE / 1000 * 2)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                LiveProtocol.INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                inMin * 2,
            )
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        android.media.audiofx.AcousticEchoCanceler.create(rec.audioSessionId)
        android.media.audiofx.NoiseSuppressor.create(rec.audioSessionId)

        val outMin = AudioTrack.getMinBufferSize(
            LiveProtocol.OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (outMin <= 0) {
            rec.release()
            return false
        }
        val trk = try {
            AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
                AudioFormat.Builder()
                    .setSampleRate(LiveProtocol.OUTPUT_SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                outMin * 2,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE,
            )
        } catch (e: Exception) {
            rec.release()
            return false
        }
        if (trk.state != AudioTrack.STATE_INITIALIZED) {
            trk.release()
            rec.release()
            return false
        }
        trk.play()
        rec.startRecording()
        record = rec
        track = trk
        return true
    }

    /** One [CHUNK_MS] slice of microphone audio into [buf]; the number of bytes read (0 at the end). */
    fun read(buf: ByteArray): Int = record?.read(buf, 0, buf.size) ?: 0

    /** Queues answer audio (PCM16 24 kHz) for playback. */
    fun play(pcm: ByteArray) {
        track?.write(pcm, 0, pcm.size)
    }

    /** Barge-in: drops everything queued so the model stops mid-word and the ear stays free. */
    fun flushOutput() {
        track?.let { t ->
            runCatching {
                t.pause()
                t.flush()
                t.play()
            }
        }
    }

    fun close() {
        record?.let { runCatching { it.stop() }; it.release() }
        record = null
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    companion object {
        /** One audio chunk: 100 ms of 16 kHz PCM16 = 3200 bytes. */
        const val CHUNK_MS = 100
    }
}
