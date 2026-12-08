package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OnDeviceRuntimeTest {

    private fun newRuntime(): Pair<OnDeviceRuntime, File> {
        val root = Files.createTempDirectory("lamsa-runtime").toFile()
        return OnDeviceRuntime(root) to root
    }

    @Test
    fun markInstalledThenSkipsReinstall() {
        val (runtime, root) = newRuntime()
        assertFalse(runtime.isInstalled("python3"))
        assertEquals(RuntimeBootstrap.plans().size, 6)

        val binary = File(root, "bin/python3").apply { parentFile.mkdirs(); writeText("elf") }
        val outcome = runtime.ensureInstalled("python3", version = "3.12", path = binary.absolutePath) { null }
        assertEquals(OnDeviceRuntime.RESULT_INSTALLED, outcome)
        assertTrue(runtime.isInstalled("python3"))

        var installRuns = 0
        val again = runtime.ensureInstalled("python3") { installRuns++; null }
        assertEquals(OnDeviceRuntime.RESULT_CACHED, again)
        assertEquals(0, installRuns)
        assertTrue(File(root, "installed_tools.json").isFile)
    }

    @Test
    fun installFailureIsNotIndexed() {
        val (runtime, _) = newRuntime()
        val outcome = runtime.ensureInstalled("7z") { "no network" }
        assertEquals("no network", outcome)
        assertFalse(runtime.isInstalled("7z"))
        assertNull(runtime.installedTools().firstOrNull { it.name == "7z" })
    }

    @Test
    fun installedRequiresBinaryOnDisk() {
        val (runtime, root) = newRuntime()
        val binary = File(root, "bin/yt-dlp").apply { parentFile.mkdirs(); writeText("x") }
        runtime.markInstalled("yt-dlp", path = binary.absolutePath)
        assertTrue(runtime.isInstalled("yt-dlp"))
        binary.delete()
        assertFalse(runtime.isInstalled("yt-dlp"))
    }

    @Test
    fun mediaIndexRoundTripAndLookup() {
        val (runtime, root) = newRuntime()
        val file = File(root, "media/song.mp3").apply { parentFile.mkdirs(); writeText("audio") }
        runtime.recordMedia(
            MediaEntry(
                url = "https://youtu.be/dQw4w9WgXcQ",
                videoId = "dQw4w9WgXcQ",
                title = "song.mp3",
                localPath = file.absolutePath,
                sizeBytes = 5L,
                downloadedAt = 1L,
            ),
        )
        assertNotNull(runtime.findMedia(url = "https://youtu.be/dQw4w9WgXcQ"))
        assertNotNull(runtime.findMedia(videoId = "dQw4w9WgXcQ"))
        assertNull(runtime.findMedia(url = "https://example.com/other.mp3"))

        file.delete()
        assertNull(runtime.findMedia(url = "https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test
    fun recordMediaReplacesSameUrlEntry() {
        val (runtime, root) = newRuntime()
        val file = File(root, "media/a.mp4").apply { parentFile.mkdirs(); writeText("v") }
        runtime.recordMedia(MediaEntry("https://x/a.mp4", "", "a", file.absolutePath, 1L, 1L))
        runtime.recordMedia(MediaEntry("https://x/a.mp4", "", "a2", file.absolutePath, 2L, 2L))
        val all = runtime.mediaEntries()
        assertEquals(1, all.size)
        assertEquals(2L, all.single().sizeBytes)
    }

    @Test
    fun corruptIndexFilesYieldEmpty() {
        val (runtime, root) = newRuntime()
        File(root, "installed_tools.json").writeText("corrupt{")
        File(root, "media_index.json").writeText("[broken")
        assertTrue(runtime.installedTools().isEmpty())
        assertTrue(runtime.mediaEntries().isEmpty())
        assertFalse(runtime.isInstalled("git"))
        assertNull(runtime.findMedia(url = "https://x/1.mp4"))
    }

    @Test
    fun prependPathOnlyWhenBinDirExists() {
        val (runtime, root) = newRuntime()
        val env = mutableMapOf<String, String>("PATH" to "/system/bin")
        runtime.applyEnvironment(env)
        assertEquals("/system/bin", env["PATH"])

        runtime.binDir.mkdirs()
        runtime.applyEnvironment(env)
        assertTrue(env["PATH"]!!.startsWith(runtime.binDir.absolutePath))
        assertEquals(root.absolutePath, env["LAMSA_RUNTIME"])
    }

    @Test
    fun bootstrapRecordsBundledToolsWithoutSpawning() {
        val (runtime, root) = newRuntime()
        val terminal = SandboxTerminal()
        val result = RuntimeBootstrap.bootstrap(terminal, root, runtime, listOf("yt-dlp", "ffmpeg", "python3"))
        assertEquals(OnDeviceRuntime.RESULT_INSTALLED, result["yt-dlp"])
        assertEquals(OnDeviceRuntime.RESULT_INSTALLED, result["ffmpeg"])
        assertTrue(runtime.isInstalled("yt-dlp"))
        assertTrue(runtime.isInstalled("ffmpeg"))
        // A non-bundled tool without a device binary is reported, never silently cached.
        assertFalse(result["python3"] == OnDeviceRuntime.RESULT_CACHED)

        val again = RuntimeBootstrap.bootstrap(terminal, root, runtime, listOf("yt-dlp"))
        assertEquals(OnDeviceRuntime.RESULT_CACHED, again["yt-dlp"])
    }
}
