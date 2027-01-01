package com.lamsa.agent.tools

import com.lamsa.agent.policy.CapabilityAccessGate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DownloadResumeTest {
    @Test
    fun interruptedDownloadResumesFromPartialBytes() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setBody("abc")
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Length", "10"),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setBody("defghij")
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Range", "bytes 3-9/10")
                .setHeader("Content-Length", "7"),
        )
        server.start()
        val directory = Files.createTempDirectory("lamsa-resume-test").toFile()
        try {
            val tool = MediaDownloadTool(
                outputDirProvider = { directory },
                gateProvider = { CapabilityAccessGate.allowAllForManualUserAction() },
                http = OkHttpClient(),
            )
            val url = server.url("/file.mp4").toString()

            val first = tool.downloadDirectUrl(url)
            val partial = directory.listFiles().orEmpty().single { it.name.endsWith(".part") }
            assertFalse(first.ok)
            assertEquals("abc", partial.readText())

            val second = tool.downloadDirectUrl(url)

            assertTrue(second.message, second.ok)
            assertEquals("abcdefghij", second.file?.readText())
            server.takeRequest()
            assertEquals("bytes=3-", server.takeRequest().getHeader("Range"))
        } finally {
            server.shutdown()
            directory.deleteRecursively()
        }
    }
}
