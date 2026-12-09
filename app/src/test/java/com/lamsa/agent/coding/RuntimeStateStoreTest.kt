package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RuntimeStateStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 1_000_000L

    private fun store(): RuntimeStateStore = RuntimeStateStore(tmp.newFolder()) { ++clock }

    @Test
    fun `manifest roundtrips and replaces by tool name`() {
        val store = store()
        store.recordManifest(RuntimeManifestEntry("python3", "3.11", "abc123", "arm64-v8a", "/data/x/python3", 12_345L, 5L))
        store.recordManifest(RuntimeManifestEntry("git", "2.40", "def456", "arm64-v8a", "/data/x/git", 99L, 6L))
        store.recordManifest(RuntimeManifestEntry("python3", "3.12", "abc789", "arm64-v8a", "/data/x/python3", 13_000L, 7L))

        val manifest = store.manifest()
        assertEquals(2, manifest.size)
        val python = store.manifestFor("python3")
        assertEquals("3.12", python?.version)
        assertEquals("abc789", python?.sha256)
    }

    @Test
    fun `history is newest first and capped`() {
        val store = store()
        repeat(RuntimeStateStore.MAX_HISTORY + 20) { index ->
            store.recordHistory("tool$index", "install", if (index % 2 == 0) "ok" else "error", "d".repeat(500))
        }
        val history = store.history()
        assertEquals(RuntimeStateStore.MAX_HISTORY, history.size)
        assertEquals("tool${RuntimeStateStore.MAX_HISTORY + 19}", history.first().tool)
        assertTrue(history.first().detail.length <= RuntimeStateStore.MAX_DETAIL_CHARS)
    }

    @Test
    fun `session lifecycle marks recovery candidates`() {
        val store = store()
        val session = store.openSession("python3", logPath = "/data/x/log.txt")
        assertTrue(store.unrecoveredSessions().any { it.id == session.id })
        assertTrue(session.needsRecovery)

        store.closeSession(session.id, exitCode = 0)
        assertTrue(store.unrecoveredSessions().isEmpty())
        assertEquals(0, store.sessions().first { it.id == session.id }.exitCode)
    }

    @Test
    fun `corrupt state files are tolerated as empty`() {
        val root = tmp.newFolder()
        File(root, "runtime_manifest.json").writeText("{corrupt")
        File(root, "runtime_install_history.json").writeText("[broken")
        File(root, "runtime_sessions.json").writeText("nonsense")
        val store = RuntimeStateStore(root)

        assertTrue(store.manifest().isEmpty())
        assertTrue(store.history().isEmpty())
        assertTrue(store.sessions().isEmpty())
        assertNull(store.manifestFor("python3"))
        assertFalse(store.openSession("git").needsRecovery.not())
    }
}
