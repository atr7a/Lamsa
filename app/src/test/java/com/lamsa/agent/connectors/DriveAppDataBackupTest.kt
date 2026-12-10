package com.lamsa.agent.connectors

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The appDataFolder backup client against a fake Drive REST endpoint: create when no backup exists,
 * update-in-place when one does (no duplicates), honest HTTP errors, and a token on every request.
 */
class DriveAppDataBackupTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(token: String = "test-token") = DriveAppDataBackup(
        http = OkHttpClient(),
        accessTokenProvider = { token },
        apiBaseUrl = server.url("/drive/v3").toString().trimEnd('/'),
        uploadBaseUrl = server.url("/upload/drive/v3").toString().trimEnd('/'),
    )

    @Test
    fun `first upload creates the file in the appDataFolder space`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files": []}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"id":"f1","name":"lamsa-backup-latest.enc.json","size":"128","modifiedTime":"2026-12-10T10:00:00Z"}""",
            ),
        )
        val file = client().uploadBackup(ByteArray(64) { 7 })
        assertEquals("f1", file.id)
        assertEquals(128L, file.sizeBytes)

        val list = server.takeRequest()
        assertTrue(list.path!!.contains("spaces=appDataFolder"))
        assertTrue(list.getHeader("Authorization")!!.endsWith("test-token"))

        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertTrue(create.body.readUtf8().contains("appDataFolder"))
    }

    @Test
    fun `next upload updates the existing file instead of duplicating it`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"files": [{"id":"f1","name":"lamsa-backup-latest.enc.json","size":"9","modifiedTime":"z"}]}"""),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"id":"f1","name":"lamsa-backup-latest.enc.json","size":"256","modifiedTime":"2026-12-10T11:00:00Z"}""",
            ),
        )
        val file = client().uploadBackup(ByteArray(128) { 1 })
        assertEquals("f1", file.id)
        assertEquals(256L, file.sizeBytes)

        server.takeRequest()
        val update = server.takeRequest()
        assertEquals("PATCH", update.method)
        assertTrue(update.path!!.startsWith("/upload/drive/v3/files/f1"))
        val body = update.body.readUtf8()
        assertTrue(!body.contains("appDataFolder\"") || body.contains("\"name\""))
    }

    @Test
    fun `download returns the exact bytes and a server error surfaces as an exception`() = runBlocking {
        val payload = ByteArray(16) { it.toByte() }
        server.enqueue(
            MockResponse().setBody(okio.Buffer().write(payload)).setHeader("Content-Type", "application/octet-stream"),
        )
        val bytes = client().downloadBackup("f1")
        assertTrue(payload.contentEquals(bytes))
        val req = server.takeRequest()
        assertTrue(req.path!!.contains("/files/f1"))
        assertTrue(req.path!!.contains("alt=media"))

        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"insufficientPermissions"}"""))
        var failed = false
        try {
            client().downloadBackup("f1")
        } catch (e: java.io.IOException) {
            failed = true
            assertTrue(e.message!!.contains("403"))
        }
        assertTrue(failed)
    }

    @Test
    fun `list reports the real backup metadata`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"files":[{"id":"f9","name":"lamsa-backup-latest.enc.json","size":"42","modifiedTime":"2026-12-10T09:00:00Z"}]}""",
            ),
        )
        val backups = client().listBackups()
        assertEquals(1, backups.size)
        assertEquals("f9", backups[0].id)
        assertEquals(42L, backups[0].sizeBytes)
        assertEquals("2026-12-10T09:00:00Z", backups[0].modifiedTime)
    }
}
