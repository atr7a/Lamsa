package com.lamsa.agent.core

import com.lamsa.agent.cards.CardJson
import com.lamsa.agent.cards.CardParse
import com.lamsa.agent.cards.VideoCard
import com.lamsa.agent.tools.RoutineEngineTool
import com.lamsa.agent.tools.VideosTool
import com.lamsa.agent.ui.cards.YoutubeUrlParser
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterFixAndVideoCardTest {

    @Test
    fun routineParserHandlesNaturalEnglishAmPmAndArabicHours() {
        val en = RoutineEngineTool.parseRule("At 8 AM enable focus mode")
        assertNotNull(en)
        assertEquals("time", en!!.triggerType)
        assertEquals("08:00", en.triggerValue)

        val enPm = RoutineEngineTool.parseRule("Every day at 9 pm activate sleep")
        assertNotNull(enPm)
        assertEquals("21:00", enPm!!.triggerValue)

        val ar = RoutineEngineTool.parseRule("الساعة 8 صباحاً فعّل وضع التركيز")
        assertNotNull(ar)
        assertEquals("time", ar!!.triggerType)
        assertEquals("08:00", ar.triggerValue)

        val arPm = RoutineEngineTool.parseRule("عند الساعة 10 مساءً فعّل وضع النوم")
        assertNotNull(arPm)
        assertEquals("22:00", arPm!!.triggerValue)
    }

    @Test
    fun doomLoopDetectorBreaksRepeatedAssistantProse() {
        val detector = DoomLoopDetector(maxConsecutiveRepeats = 2)
        val line = "تمام، نكمل المرحلة الثانية بالدليل الحرفي — أختبر البطاقات بالصيغة الصحيحة"
        assertFalse(detector.recordAssistantText(line).blocked)
        assertFalse(detector.recordAssistantText(line).blocked)
        val third = detector.recordAssistantText(line)
        assertTrue(third.blocked)
        assertTrue(third.pivotHint!!.contains("Repetition loop detected"))
    }

    @Test
    fun videoCardParsesAndValidatesLocalAndStreamUris() {
        val raw = """{"kind":"video","title":"Demo Clip","uri":"https://cdn.example.com/demo.mp4","duration_sec":42}"""
        val parsed = CardJson.parse(raw)
        assertTrue(parsed is CardParse.Ok)
        val card = (parsed as CardParse.Ok).card as VideoCard
        assertEquals("Demo Clip", card.title)
        assertEquals(42, card.durationSec)
    }

    @Test
    fun videoPageIsReportedAsAnErrorRatherThanAnExtractedFile() = runTest {
        val context = object : ToolContext {
            override val screen = null
            override suspend fun settled(head: String, afterTool: String?, launched: String?) =
                ToolResult(head, null, null, null)
        }
        val result = VideosTool(context = null).run(
            VideosTool.TOOL_EXTRACT,
            buildJsonObject { put("url", "https://www.youtube.com/watch?v=abcdefghijk") },
            context,
        )

        assertTrue(result.output.startsWith("ERROR:"))
        assertTrue(result.output.contains("No stream extractor"))
    }

    @Test
    fun youtubeLinksUseOfficialEmbedAndRejectLookalikeHosts() {
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abcdefghijk?playsinline=1",
            YoutubeUrlParser.embedUrl("https://youtu.be/abcdefghijk"),
        )
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abcdefghijk?playsinline=1",
            YoutubeUrlParser.embedUrl("https://www.youtube.com/watch?v=abcdefghijk"),
        )
        assertEquals(null, YoutubeUrlParser.embedUrl("https://youtube.com.example.org/watch?v=abcdefghijk"))
    }
}
