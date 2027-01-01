package com.lamsa.agent.tools

import com.lamsa.agent.coding.MediaEntry
import com.lamsa.agent.coding.OnDeviceRuntime
import com.lamsa.agent.policy.CapabilityAccessGate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaDownloadToolTest {
    @Test fun directDownloadFollowsRedirectAndUsesFinalResponseMetadata() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/final/clip.mp4"))
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "video/mp4")
                .addHeader("Content-Disposition", "attachment; filename=\"clip.mp4\"")
                .setBody("mp4-bytes"),
        )
        server.start()
        val directory = Files.createTempDirectory("lamsa-media-test").toFile()
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                http = OkHttpClient(),
            )
            val result = tool.downloadDirectUrl(server.url("/start").toString())
            assertTrue(result.message, result.ok)
            assertEquals("clip.mp4", result.fileName)
            assertEquals("mp4-bytes".toByteArray().size.toLong(), result.bytesWritten)
            assertEquals("mp4-bytes", result.file?.readText())
        } finally {
            server.shutdown()
            directory.deleteRecursively()
        }
    }

    @Test fun directDownloadReportsHttpErrorAndFinalUrl() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        server.start()
        val directory = Files.createTempDirectory("lamsa-media-test").toFile()
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                http = OkHttpClient(),
            )
            val result = tool.downloadDirectUrl(server.url("/missing.mp4").toString())
            assertFalse(result.ok)
            assertTrue(result.message, result.message.contains("HTTP 404"))
            assertTrue(result.message, result.message.contains("/missing.mp4"))
        } finally {
            server.shutdown()
            directory.deleteRecursively()
        }
    }

    @Test fun htmlPageIsNotSavedAsADownload() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().addHeader("Content-Type", "text/html").setBody("<html>video page</html>"))
        server.start()
        val directory = Files.createTempDirectory("lamsa-media-test").toFile()
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                http = OkHttpClient(),
            )
            val result = tool.downloadDirectUrl(server.url("/watch").toString())
            assertFalse(result.ok)
            assertTrue(result.message, result.message.contains("web page"))
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally {
            server.shutdown()
            directory.deleteRecursively()
        }
    }

    @Test fun youtubePageIsNotPassedToAnExtractorOrSaved() = runTest {
        val directory = Files.createTempDirectory("lamsa-media-test").toFile()
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                http = OkHttpClient(),
            )
            val result = tool.downloadMedia("https://www.youtube.com/watch?v=abcdefghijk")
            assertFalse(result.ok)
            assertTrue(result.message, result.message.contains("not a direct file"))
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun indexedYoutubePageIsStillRejectedInsteadOfReturningCachedMedia() = runTest {
        val directory = Files.createTempDirectory("lamsa-media-test").toFile()
        val cached = File(directory, "old-video.mp4").apply { writeText("old cached media") }
        val url = "https://www.youtube.com/watch?v=abcdefghijk"
        val runtime = OnDeviceRuntime(File(directory, "runtime")).apply {
            recordMedia(
                MediaEntry(
                    url = url,
                    videoId = "abcdefghijk",
                    localPath = cached.absolutePath,
                    sizeBytes = cached.length(),
                    downloadedAt = System.currentTimeMillis(),
                ),
            )
        }
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                runtime = runtime,
            )
            val result = tool.downloadMedia(url)
            assertFalse(result.ok)
            assertTrue(result.message, result.message.contains("not a direct file"))
            assertEquals("old cached media", cached.readText())
        } finally {
            directory.deleteRecursively()
        }
    }
}
