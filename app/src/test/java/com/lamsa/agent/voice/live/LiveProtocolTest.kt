package com.lamsa.agent.voice.live

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveProtocolTest {
    private fun obj(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test
    fun `setup carries the resolved model and audio modality only`() {
        val setup = obj(LiveProtocol.setup("gemini-3.8-live"))
        val inner = setup["setup"]!!.jsonObject
        assertEquals("models/gemini-3.8-live", inner["model"]!!.jsonPrimitive.content)
        val config = inner["generationConfig"]!!.jsonObject
        assertTrue(config.toString().contains("AUDIO"))
    }

    @Test
    fun `setup never forces a language`() {
        assertFalse(LiveProtocol.setup("m").contains("languageCodes"))
    }

    @Test
    fun `setup requests both written transcriptions and a reply-in-user-language instruction`() {
        val inner = obj(LiveProtocol.setup("gemini-3.8-live"))["setup"]!!.jsonObject
        assertTrue(inner.containsKey("inputAudioTranscription"))
        assertTrue(inner.containsKey("outputAudioTranscription"))
        assertTrue(inner["systemInstruction"]!!.jsonPrimitive.content.isNotBlank())
    }

    @Test
    fun `audio rides the realtime audio stream, never the ignored mediaChunks key`() {
        val frame = obj(LiveProtocol.audioChunk("QUJD"))
        val audio = frame["realtimeInput"]!!.jsonObject["audio"]!!.jsonObject
        assertEquals("audio/pcm;rate=16000", audio["mimeType"]!!.jsonPrimitive.content)
        assertEquals("QUJD", audio["data"]!!.jsonPrimitive.content)
        assertFalse(frame.toString().contains("mediaChunks"))
    }

    @Test
    fun `a camera frame rides the realtime video stream, never the ignored mediaChunks key`() {
        val frame = obj(LiveProtocol.videoChunk("Sk9QRw=="))
        val video = frame["realtimeInput"]!!.jsonObject["video"]!!.jsonObject
        assertEquals("image/jpeg", video["mimeType"]!!.jsonPrimitive.content)
        assertEquals("Sk9QRw==", video["data"]!!.jsonPrimitive.content)
        assertFalse(frame.toString().contains("mediaChunks"))
    }

    @Test
    fun `a tool response answers by id and name`() {
        val response = obj(LiveProtocol.toolResponse("call-7", "observe", "screen read"))
        val fr = response["toolResponse"]!!.jsonObject["functionResponses"].toString()
        assertTrue(fr.contains("call-7"))
        assertTrue(fr.contains("observe"))
        assertTrue(fr.contains("screen read"))
    }

    @Test
    fun `a tool response without an id omits it`() {
        assertFalse(LiveProtocol.toolResponse(null, "t", "out").contains("id"))
    }

    @Test
    fun `server audio and text parts parse`() {
        val frame = """
            {"serverContent":{"modelTurn":{"parts":[
              {"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAA="}},
              {"text":"hello"}]}}}
        """.trimIndent()
        val events = parseServerEvents(frame)
        assertTrue(events.any { it is LiveServerEvent.Audio && it.base64 == "AAA=" })
        assertTrue(events.any { it is LiveServerEvent.Text && it.text == "hello" })
    }

    @Test
    fun `interrupted, transcriptions and turnComplete parse`() {
        val frame = """
            {"serverContent":{"interrupted":true,
              "inputTranscription":{"text":"hi "},
              "outputTranscription":{"text":"hello"},
              "turnComplete":true}}
        """.trimIndent()
        val events = parseServerEvents(frame)
        assertTrue(events.contains(LiveServerEvent.BargeIn))
        assertTrue(events.contains(LiveServerEvent.TurnComplete))
        assertTrue(events.any { it is LiveServerEvent.InputTranscript && it.text == "hi " })
        assertTrue(events.any { it is LiveServerEvent.OutputTranscript && it.text == "hello" })
    }

    @Test
    fun `a tool call parses with its arguments`() {
        val events = parseServerEvents(
            """{"toolCall":{"functionCalls":[{"id":"9","name":"open_app","args":{"app":"maps"}}]}}""",
        )
        val call = events.filterIsInstance<LiveServerEvent.ToolCall>().single()
        assertEquals("9", call.callId)
        assertEquals("open_app", call.name)
        assertEquals("maps", call.args["app"].toString().trim('"'))
    }

    @Test
    fun `setupComplete, goAway and errors parse`() {
        assertTrue(parseServerEvents("""{"setupComplete":{}}""").contains(LiveServerEvent.SetupComplete))
        val goAway = parseServerEvents("""{"goAway":{"timeLeft":"12"}}""").filterIsInstance<LiveServerEvent.GoAway>().single()
        assertEquals(12L, goAway.timeLeftMs)
        val error = parseServerEvents("""{"error":{"message":"bad key"}}""").filterIsInstance<LiveServerEvent.ServerError>().single()
        assertEquals("bad key", error.message)
    }

    @Test
    fun `a broken frame parses to unknown, never throws`() {
        assertEquals(LiveServerEvent.Unknown, parseServerEvents("not json").single())
    }
}

class LiveBackoffTest {
    @Test
    fun `the first dial waits nothing and drops double up to the cap`() {
        assertEquals(0L, LiveBackoff.delayMs(0))
        assertEquals(1_000L, LiveBackoff.delayMs(1))
        assertEquals(2_000L, LiveBackoff.delayMs(2))
        assertEquals(4_000L, LiveBackoff.delayMs(3))
        assertEquals(LiveBackoff.CAP_MS, LiveBackoff.delayMs(10))
        assertEquals(LiveBackoff.CAP_MS, LiveBackoff.delayMs(100))
    }
}

class LiveVoiceStateTest {
    @Test
    fun `a session goes dialing, live, dropped and back`() {
        var s = reduceLive(LiveVoiceState(), LiveEvent.Dialing)
        assertTrue(s.active)
        s = reduceLive(s, LiveEvent.Ready)
        assertEquals(LivePhase.LIVE, s.phase)
        s = reduceLive(s, LiveEvent.UserHeard("hi"))
        assertEquals("hi", s.userText)
        s = reduceLive(s, LiveEvent.ReplyHeard("hello"))
        assertEquals("hello", s.replyText)
        s = reduceLive(s, LiveEvent.BargeIn)
        assertFalse(s.speaking)
        val user = s.userText
        val reply = s.replyText
        s = reduceLive(s, LiveEvent.TurnDone(user, reply))
        assertEquals("", s.userText)
        s = reduceLive(s, LiveEvent.Dropped("net"))
        assertEquals(LivePhase.RECONNECTING, s.phase)
        assertEquals(1, s.attempt)
        s = reduceLive(s, LiveEvent.Ready)
        assertEquals(0, s.attempt)
        s = reduceLive(s, LiveEvent.Stop)
        assertEquals(LivePhase.IDLE, s.phase)
    }

    @Test
    fun `a hard failure lands in error with the reason`() {
        val s = reduceLive(LiveVoiceState(), LiveEvent.Failed("no key"))
        assertEquals(LivePhase.ERROR, s.phase)
        assertEquals("no key", s.error)
        assertFalse(s.active)
    }

    @Test
    fun `repeated transcription text is not duplicated`() {
        var s = reduceLive(LiveVoiceState(), LiveEvent.Ready)
        s = reduceLive(s, LiveEvent.UserHeard("hello"))
        s = reduceLive(s, LiveEvent.UserHeard("hello"))
        assertEquals("hello", s.userText)
    }
}
