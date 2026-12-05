package com.lamsa.agent.core

import com.lamsa.agent.memory.PersistentChatMemoryStore
import com.lamsa.agent.perception.VisionGroundingEngine
import com.lamsa.agent.tools.SovereignToolKitExecutor
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficialReleaseV2Test {
    @get:Rule val temp = TemporaryFolder()

    @Test fun visionGroundingResolvesExactCenterAndVerifiesTap() {
        val before = listOf(
            VisionGroundingEngine.UiNodeBounds("btn_play", "Play Level", 100, 200, 300, 280, clickable = true),
            VisionGroundingEngine.UiNodeBounds("btn_shop", "Shop", 320, 200, 460, 280, clickable = true),
        )
        val hit = VisionGroundingEngine.resolveExactTarget(before, "Play Level")
        assertNotNull(hit)
        assertEquals(200, hit!!.tapX)
        assertEquals(240, hit.tapY)
        assertTrue(hit.confidence >= 0.95f)

        val after = listOf(
            VisionGroundingEngine.UiNodeBounds("hud_moves", "Moves: 25", 20, 40, 200, 90, clickable = false),
        )
        val verify = VisionGroundingEngine.verifyTapEffect(before, after)
        assertTrue(verify.changed)
        assertTrue(verify.addedLabels.contains("Moves: 25"))

        val noChange = VisionGroundingEngine.verifyTapEffect(before, before)
        assertFalse(noChange.changed)
    }

    @Test fun persistentChatMemorySurvivesReloadAndCompactsOlderTurns() {
        val dbFile = File(temp.newFolder("mem"), "chat_memory.jsonl")
        val store1 = PersistentChatMemoryStore(dbFile)
        repeat(10) { i ->
            store1.append(PersistentChatMemoryStore.MemoryTurn("user", "Step $i request details"))
            store1.append(PersistentChatMemoryStore.MemoryTurn("assistant", "Completed step $i successfully"))
        }

        // Simulate app restart with a fresh store instance
        val store2 = PersistentChatMemoryStore(dbFile)
        assertEquals(20, store2.loadAll().size)
        val summary = store2.buildCompactedMemorySummary(recentKeepCount = 4, maxChars = 600)
        assertTrue(summary.contains("Step 0"))
        assertTrue(summary.length <= 660)
    }

    @Test fun zipExtractUnpacksSafelyAndWebSearchParsesRealHttpJson() = runBlocking {
        val root = temp.newFolder("tools_v2")
        val zipFile = File(root, "bundle.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("hello.txt"))
            zos.write("hello world".toByteArray())
            zos.closeEntry()
        }

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "Heading": "Kotlin",
                      "AbstractText": "Kotlin is a cross-platform, statically typed language.",
                      "AbstractURL": "https://kotlinlang.org",
                      "RelatedTopics": [
                        {"Text": "Jetpack Compose UI toolkit", "FirstURL": "https://developer.android.com/compose"}
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            val exec = SovereignToolKitExecutor(root, http = OkHttpClient())
            val extracted = exec.execute(SovereignToolCall("zip_extract", mapOf("path" to "bundle.zip", "dest" to "out")))
            assertTrue(extracted.success)
            assertTrue(File(root, "out/hello.txt").readText() == "hello world")

            val web = exec.performWebSearch("Kotlin", apiBaseUrl = server.url("/").toString())
            assertTrue(web.contains("Kotlin"))
            assertTrue(web.contains("Jetpack Compose"))
        } finally {
            server.shutdown()
        }
    }
}
