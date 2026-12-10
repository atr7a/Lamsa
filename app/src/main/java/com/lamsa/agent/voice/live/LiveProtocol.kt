package com.lamsa.agent.voice.live

import com.lamsa.agent.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The BidiGenerateContent wire protocol, pure and testable: what the client sends ([LiveProtocol]) and what
 * the server's messages become ([LiveServerEvent]). The model name only travels through [LiveProtocol.setup] —
 * it is resolved at runtime ([com.lamsa.agent.models.BestModelResolver]); no language is ever forced.
 */
object LiveProtocol {
    const val WS_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    /** Input is PCM16 mono 16 kHz; the model answers PCM16 mono 24 kHz. */
    const val INPUT_SAMPLE_RATE = 16_000
    const val OUTPUT_SAMPLE_RATE = 24_000

    fun url(apiKey: String) = "$WS_URL?key=$apiKey"

    /**
     * The setup message. Deliberately without languageCodes (the model follows the user's speech) and without
     * anything account- or model-specific beyond the resolved model name. The written transcriptions are
     * requested explicitly — without them the server never sends inputTranscription/outputTranscription —
     * and the system instruction keeps the answers in the user's language.
     */
    fun setup(model: String): String = buildJsonObject {
        put("setup", buildJsonObject {
            put("model", "models/$model")
            put("generationConfig", buildJsonObject {
                put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
            })
            put("systemInstruction", tr("Always reply in the language the user speaks or writes."))
            put("inputAudioTranscription", buildJsonObject { })
            put("outputAudioTranscription", buildJsonObject { })
        })
    }.toString()

    /** A chunk of captured microphone audio: base64 PCM16 16 kHz mono on the realtime audio stream. */
    fun audioChunk(base64Pcm: String): String = buildJsonObject {
        put("realtimeInput", buildJsonObject {
            put("audio", buildJsonObject {
                put("mimeType", "audio/pcm;rate=$INPUT_SAMPLE_RATE")
                put("data", base64Pcm)
            })
        })
    }.toString()

    /** A live camera frame, base64 JPEG (≤ 768 px, one frame per beat — a glance, never a recording). */
    fun videoChunk(base64Jpeg: String): String = buildJsonObject {
        put("realtimeInput", buildJsonObject {
            put("video", buildJsonObject {
                put("mimeType", "image/jpeg")
                put("data", base64Jpeg)
            })
        })
    }.toString()

    /** Marks the end of the user's audio (a manual stop). */
    fun audioStreamEnd(): String =
        """{"realtimeInput":{"audioStreamEnd":true}}"""

    /** The answer to a server tool call; [output] is the executor's honest result text. */
    fun toolResponse(callId: String?, name: String, output: String): String = buildJsonObject {
        put("toolResponse", buildJsonObject {
            put("functionResponses", buildJsonArray {
                add(buildJsonObject {
                    if (callId != null) put("id", callId)
                    put("name", name)
                    put("response", buildJsonObject { put("output", output) })
                })
            })
        })
    }.toString()

    /** Sends the user's typed words into the session as a text turn. */
    fun textTurn(text: String): String = buildJsonObject {
        put("clientContent", buildJsonObject {
            put("turns", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", text) }) })
                })
            })
            put("turnComplete", true)
        })
    }.toString()
}

/** One server message, or several when a serverContent carries audio, text and a flag together. */
sealed interface LiveServerEvent {
    data object SetupComplete : LiveServerEvent
    data class Audio(val base64: String) : LiveServerEvent
    data class Text(val text: String) : LiveServerEvent

    /** The user spoke over the model: its remaining audio must be dropped (barge-in). */
    data object BargeIn : LiveServerEvent
    data object TurnComplete : LiveServerEvent
    data class InputTranscript(val text: String) : LiveServerEvent
    data class OutputTranscript(val text: String) : LiveServerEvent
    data class ToolCall(val callId: String?, val name: String, val args: JsonObject) : LiveServerEvent
    data class GoAway(val timeLeftMs: Long?) : LiveServerEvent
    data class ServerError(val message: String) : LiveServerEvent
    data object Unknown : LiveServerEvent
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** Parses one server frame into its events; anything unreadable parses to [LiveServerEvent.Unknown]. */
fun parseServerEvents(frame: String): List<LiveServerEvent> {
    val root = try {
        json.parseToJsonElement(frame).jsonObject
    } catch (e: Exception) {
        return listOf(LiveServerEvent.Unknown)
    }
    val events = mutableListOf<LiveServerEvent>()
    when {
        root.containsKey("setupComplete") -> events.add(LiveServerEvent.SetupComplete)
        root.containsKey("toolCall") -> root["toolCall"]?.jsonObject?.get("functionCalls")?.jsonArray?.forEach { call ->
            val o = call as? JsonObject ?: return@forEach
            events.add(
                LiveServerEvent.ToolCall(
                    callId = o.string("id"),
                    name = o.string("name") ?: "",
                    args = o["args"] as? JsonObject ?: JsonObject(emptyMap()),
                ),
            )
        }
        root.containsKey("goAway") -> events.add(
            LiveServerEvent.GoAway(root["goAway"]?.jsonObject?.get("timeLeft")?.jsonPrimitive?.content?.toLongOrNull()),
        )
        root.containsKey("error") -> events.add(
            LiveServerEvent.ServerError(root["error"]?.jsonObject?.string("message") ?: "server error"),
        )
        root.containsKey("serverContent") -> {
            val content = root["serverContent"]?.jsonObject ?: JsonObject(emptyMap())
            if (content["interrupted"]?.jsonPrimitive?.content == "true") events.add(LiveServerEvent.BargeIn)
            content["inputTranscription"]?.jsonObject?.string("text")?.let {
                if (it.isNotEmpty()) events.add(LiveServerEvent.InputTranscript(it))
            }
            content["outputTranscription"]?.jsonObject?.string("text")?.let {
                if (it.isNotEmpty()) events.add(LiveServerEvent.OutputTranscript(it))
            }
            content["modelTurn"]?.jsonObject?.get("parts")?.jsonArray?.forEach { part ->
                val o = part as? JsonObject ?: return@forEach
                (o["inlineData"] as? JsonObject)?.let { inline ->
                    val data = inline.string("data")
                    if (!data.isNullOrEmpty()) events.add(LiveServerEvent.Audio(data))
                }
                o.string("text")?.let { if (it.isNotEmpty()) events.add(LiveServerEvent.Text(it)) }
            }
            if (content["turnComplete"]?.jsonPrimitive?.content == "true") events.add(LiveServerEvent.TurnComplete)
        }
    }
    return events.ifEmpty { listOf(LiveServerEvent.Unknown) }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.content
