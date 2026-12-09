package com.lamsa.agent.coding

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Stage-4 runtime state: the three state files that complete the five-file contract beside
 * [OnDeviceRuntime]'s `installed_tools.json` and `media_index.json`:
 * - `runtime_manifest.json` — every binary the runtime ever verified (SHA-256, ABI, size, path).
 * - `runtime_install_history.json` — append-only audit of install/verify/exec outcomes.
 * - `runtime_sessions.json` — terminal session records so interrupted sessions can be recovered.
 */
@Serializable
data class RuntimeManifestEntry(
    val name: String,
    val version: String = "",
    val sha256: String = "",
    val abi: String = "",
    val path: String = "",
    val sizeBytes: Long = 0L,
    val verifiedAt: Long,
)

@Serializable
data class InstallHistoryEntry(
    val tool: String,
    val action: String,
    val outcome: String,
    val detail: String = "",
    val at: Long,
)

@Serializable
data class RuntimeSessionRecord(
    val id: String,
    val tool: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val exitCode: Int? = null,
    val logPath: String = "",
) {
    /** A session that never got a clean close is the recovery candidate after a restart. */
    val needsRecovery: Boolean get() = endedAt == null || exitCode == null
}

class RuntimeStateStore(private val root: File, private val now: () -> Long = System::currentTimeMillis) {

    private val json = Json { ignoreUnknownKeys = true }
    private val MANIFEST_LIST: KSerializer<List<RuntimeManifestEntry>> = ListSerializer(RuntimeManifestEntry.serializer())
    private val HISTORY_LIST: KSerializer<List<InstallHistoryEntry>> = ListSerializer(InstallHistoryEntry.serializer())
    private val SESSION_LIST: KSerializer<List<RuntimeSessionRecord>> = ListSerializer(RuntimeSessionRecord.serializer())

    val manifestFile: File = File(root, "runtime_manifest.json")
    val historyFile: File = File(root, "runtime_install_history.json")
    val sessionsFile: File = File(root, "runtime_sessions.json")

    fun manifest(): List<RuntimeManifestEntry> = parse(MANIFEST_LIST, manifestFile)

    fun manifestFor(name: String): RuntimeManifestEntry? = manifest().firstOrNull { it.name == name }

    /** Records (or replaces) a verified binary; the manifest holds one entry per tool name. */
    fun recordManifest(entry: RuntimeManifestEntry) {
        val kept = manifest().filter { it.name != entry.name }
        write(manifestFile, json.encodeToString(MANIFEST_LIST, kept + entry))
    }

    fun history(): List<InstallHistoryEntry> = parse(HISTORY_LIST, historyFile)

    /** Appends an audit entry, newest first, capped so the file cannot grow unbounded. */
    fun recordHistory(tool: String, action: String, outcome: String, detail: String = "") {
        val entry = InstallHistoryEntry(
            tool = tool,
            action = action,
            outcome = outcome,
            detail = detail.take(MAX_DETAIL_CHARS),
            at = now(),
        )
        write(historyFile, json.encodeToString(HISTORY_LIST, (listOf(entry) + history()).take(MAX_HISTORY)))
    }

    fun sessions(): List<RuntimeSessionRecord> = parse(SESSION_LIST, sessionsFile)

    fun openSession(tool: String, logPath: String = ""): RuntimeSessionRecord {
        val record = RuntimeSessionRecord(
            id = newSessionId(),
            tool = tool,
            startedAt = now(),
            logPath = logPath,
        )
        write(sessionsFile, json.encodeToString(SESSION_LIST, sessions() + record))
        return record
    }

    fun closeSession(id: String, exitCode: Int) {
        val updated = sessions().map { session ->
            if (session.id == id && session.needsRecovery) {
                session.copy(endedAt = now(), exitCode = exitCode)
            } else {
                session
            }
        }
        write(sessionsFile, json.encodeToString(SESSION_LIST, updated.takeLast(MAX_SESSIONS)))
    }

    /** Sessions an interrupted run left open — shown for recovery after a restart. */
    fun unrecoveredSessions(): List<RuntimeSessionRecord> = sessions().filter { it.needsRecovery }

    private fun <T> parse(serializer: KSerializer<List<T>>, file: File): List<T> {
        val raw = try { if (file.isFile) file.readText(Charsets.UTF_8) else null } catch (e: Exception) { null }
        if (raw.isNullOrBlank()) return emptyList()
        return try { json.decodeFromString(serializer, raw) } catch (e: Exception) { emptyList() }
    }

    private fun write(file: File, content: String) {
        root.mkdirs()
        val tmp = File(root, file.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            file.writeText(content, Charsets.UTF_8)
        }
    }

    private fun newSessionId(): String = "rs-${now().toString(36)}-${(0..0xFFFF).random().toString(16).padStart(4, '0')}"

    companion object {
        const val MAX_HISTORY = 200
        const val MAX_SESSIONS = 100
        const val MAX_DETAIL_CHARS = 300

        fun forRuntime(runtimeRoot: File, now: () -> Long = System::currentTimeMillis) =
            RuntimeStateStore(runtimeRoot, now)
    }
}
