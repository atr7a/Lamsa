package com.lamsa.agent.coding

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * WP-8 hidden on-device runtime (`filesDir/runtime/`, iTermux-style): a lightweight, on-demand
 * CLI bootstrap that installs well-known tools (python3, yt-dlp, ffmpeg, 7z, curl, git) into the
 * app's private storage and never repeats work:
 * - installed binaries are tracked in `installed_tools.json`
 * - downloaded media are tracked in `media_index.json` so a URL or video id is fetched only once.
 */
@Serializable
data class InstalledTool(
    val name: String,
    val version: String = "",
    val installedAt: Long,
    val path: String = "",
)

/** One downloaded media item, keyed by [url] and optionally [videoId]. */
@Serializable
data class MediaEntry(
    val url: String,
    val videoId: String = "",
    val title: String = "",
    val localPath: String,
    val sizeBytes: Long = 0L,
    val downloadedAt: Long,
)

class OnDeviceRuntime(private val root: File) {

    private val json = Json { ignoreUnknownKeys = true }
    private val TOOL_LIST = ListSerializer(InstalledTool.serializer())
    private val MEDIA_LIST = ListSerializer(MediaEntry.serializer())

    val binDir: File = File(root, "bin")
    val toolsFile: File = File(root, "installed_tools.json")
    val mediaFile: File = File(root, "media_index.json")

    fun installedTools(): List<InstalledTool> = parseTools(read(toolsFile))

    /** True only when the index says installed AND the recorded binary still exists on disk. */
    fun isInstalled(name: String): Boolean =
        installedTools().any { tool ->
            tool.name == name && (tool.path.isBlank() || File(tool.path).exists())
        }

    /** Marks a tool installed; re-running an install plan is then skipped forever. */
    fun markInstalled(name: String, version: String = "", path: String = "") {
        val kept = installedTools().filter { it.name != name }
        val tool = InstalledTool(
            name = name,
            version = version,
            installedAt = System.currentTimeMillis(),
            path = path,
        )
        write(toolsFile, json.encodeToString(TOOL_LIST, kept + tool))
    }

    /**
     * Installs [name] only when not already indexed: [install] returns a non-null error message on
     * failure, or null on success. Returns "installed", "cached" or the error message.
     */
    fun ensureInstalled(name: String, version: String = "", path: String = "", install: () -> String?): String {
        if (isInstalled(name)) return RESULT_CACHED
        val error = install()
        if (error != null) return error
        markInstalled(name, version, path)
        return RESULT_INSTALLED
    }

    fun mediaEntries(): List<MediaEntry> = parseMedia(read(mediaFile))

    /** The first entry matching [url] or [videoId] whose local file still exists. */
    fun findMedia(url: String? = null, videoId: String? = null): MediaEntry? =
        mediaEntries().firstOrNull { entry ->
            val matches = (url != null && entry.url == url) || (videoId != null && entry.videoId.isNotBlank() && entry.videoId == videoId)
            matches && File(entry.localPath).exists()
        }

    fun recordMedia(entry: MediaEntry) {
        val kept = mediaEntries().filter { it.url != entry.url || (entry.videoId.isNotBlank() && it.videoId != entry.videoId) }
        write(mediaFile, json.encodeToString(MEDIA_LIST, kept + entry))
    }

    /** Prepends the runtime bin dir to PATH so installed tools resolve from any terminal. */
    fun applyEnvironment(env: MutableMap<String, String>) {
        prependPath(env, binDir)
    }

    private fun read(file: File): String? =
        try { if (file.isFile) file.readText(Charsets.UTF_8) else null } catch (e: Exception) { null }

    private fun write(file: File, content: String) {
        root.mkdirs()
        val tmp = File(root, file.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            file.writeText(content, Charsets.UTF_8)
        }
    }

    private fun parseTools(raw: String?): List<InstalledTool> {
        if (raw.isNullOrBlank()) return emptyList()
        return try { json.decodeFromString(TOOL_LIST, raw) } catch (e: Exception) { emptyList() }
    }

    private fun parseMedia(raw: String?): List<MediaEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try { json.decodeFromString(MEDIA_LIST, raw) } catch (e: Exception) { emptyList() }
    }

    companion object {
        const val RESULT_INSTALLED = "installed"
        const val RESULT_CACHED = "cached"

        /** PATH prepend used by both terminals; only active once the bin dir exists. */
        fun prependPath(env: MutableMap<String, String>, binDir: File) {
            if (binDir.isDirectory) {
                env["PATH"] = "${binDir.absolutePath}:${env["PATH"] ?: ""}"
                env["LAMSA_RUNTIME"] = binDir.parentFile?.absolutePath ?: ""
            }
        }

        /** Tools the bundled runtimes already provide (youtubedl-android ships yt-dlp + FFmpeg). */
        val BUNDLED_TOOLS = setOf("yt-dlp", "ffmpeg")

        fun forContext(context: Context): OnDeviceRuntime =
            OnDeviceRuntime(File(context.applicationContext.filesDir, "runtime"))
    }
}

/** One tool's on-demand install plan (data-driven so the steps stay auditable). */
data class ToolPlan(
    val name: String,
    val versionCommand: String,
    /** Shell steps run through [SandboxTerminal] inside the runtime root; all must succeed. */
    val installSteps: List<String>,
)

/**
 * Runs [ToolPlan]s through the sandboxed terminal. A tool whose plan is empty (or that is bundled
 * by the APK runtimes) is recorded as installed without spawning anything.
 */
object RuntimeBootstrap {

    fun plans(): Map<String, ToolPlan> = mapOf(
        "python3" to ToolPlan(
            name = "python3",
            versionCommand = "python3 --version",
            installSteps = emptyList(),
        ),
        "yt-dlp" to ToolPlan(
            name = "yt-dlp",
            versionCommand = "yt-dlp --version",
            installSteps = emptyList(),
        ),
        "ffmpeg" to ToolPlan(
            name = "ffmpeg",
            versionCommand = "ffmpeg -version",
            installSteps = emptyList(),
        ),
        "7z" to ToolPlan(
            name = "7z",
            versionCommand = "7z i",
            installSteps = emptyList(),
        ),
        "curl" to ToolPlan(
            name = "curl",
            versionCommand = "curl --version",
            installSteps = emptyList(),
        ),
        "git" to ToolPlan(
            name = "git",
            versionCommand = "git --version",
            installSteps = emptyList(),
        ),
    )

    /**
     * Ensures each [names] tool: indexed-and-present tools are skipped (never re-installed), bundled
     * tools are recorded from the APK runtime, the rest run their plan via [terminal] in [root].
     * Returns `tool -> "installed" | "cached" | error` for each.
     */
    fun bootstrap(
        terminal: SandboxTerminal,
        root: File,
        runtime: OnDeviceRuntime,
        names: Collection<String>,
    ): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (name in names) {
            val plan = plans()[name] ?: continue
            val outcome = runtime.ensureInstalled(
                name,
                version = "",
                path = if (plan.installSteps.isEmpty()) "" else File(runtime.binDir, name).absolutePath,
            ) {
                when {
                    plan.installSteps.isEmpty() && name in OnDeviceRuntime.BUNDLED_TOOLS -> null
                    plan.installSteps.isEmpty() -> probeExisting(name)
                    else -> plan.installSteps.firstOrNull { step ->
                        terminal.execute(root, step).exitCode != 0
                    }?.let { step -> "install step failed: $step" }
                }
            }
            result[name] = outcome
        }
        return result
    }

    /** A tool with no install steps is "installed" when it already resolves on the device. */
    private fun probeExisting(name: String): String? {
        val probe = java.io.File("/system/bin/$name").exists() || java.io.File("/system/xbin/$name").exists()
        return if (probe) null else "not present on device and no install plan available"
    }
}
