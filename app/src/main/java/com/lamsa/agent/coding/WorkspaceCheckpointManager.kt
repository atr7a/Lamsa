package com.lamsa.agent.coding

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@Serializable
data class CheckpointFileEntry(
    val absolutePath: String,
    val displayPath: String,
    val existedBefore: Boolean,
    val backupName: String? = null,
)

@Serializable
data class CheckpointManifest(
    val id: String,
    val createdAtMs: Long,
    val label: String,
    val entries: List<CheckpointFileEntry> = emptyList(),
)

data class RestoreResult(
    val checkpointId: String,
    val restoredFiles: Int,
    val deletedNewFiles: Int,
    val paths: List<String>,
) {
    val totalAffected: Int get() = restoredFiles + deletedNewFiles
}

/**
 * Automatic pre-edit snapshot manager for workspace and coding operations.
 * Snapshots each modified/created file once before its first mutation in a run,
 * enabling 1-tap rollback from chat replies.
 */
class WorkspaceCheckpointManager(
    baseDir: File,
) {
    private val rootDir = File(baseDir, ".lamsa_internal/checkpoints").apply { mkdirs() }
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    inner class Session(
        val checkpointId: String,
        private val label: String,
        private val sessionDir: File,
    ) {
        private val lock = Any()
        private val entries = LinkedHashMap<String, CheckpointFileEntry>()
        private val createdAtMs = System.currentTimeMillis()

        fun snapshotBeforeModify(targetFile: File, displayPath: String = targetFile.name) {
            val canonical = runCatching { targetFile.canonicalFile }.getOrDefault(targetFile.absoluteFile)
            val key = canonical.path
            synchronized(lock) {
                if (entries.containsKey(key)) return
                sessionDir.mkdirs()
                val existed = canonical.exists() && canonical.isFile
                val backupName = if (existed) {
                    val safeIdx = entries.size + 1
                    val name = "bkp_${safeIdx}_${canonical.name.take(40).replace(Regex("[^A-Za-z0-9._-]"), "_")}"
                    canonical.copyTo(File(sessionDir, name), overwrite = true)
                    name
                } else {
                    null
                }
                entries[key] = CheckpointFileEntry(
                    absolutePath = key,
                    displayPath = displayPath.ifBlank { canonical.name },
                    existedBefore = existed,
                    backupName = backupName,
                )
                writeManifestLocked()
            }
        }

        fun touchedCount(): Int = synchronized(lock) { entries.size }

        fun summaryText(): String? = synchronized(lock) {
            if (entries.isEmpty()) return null
            val list = entries.values.toList()
            val first = list.first().displayPath.substringAfterLast('/')
            if (list.size == 1) first else "$first +${list.size - 1}"
        }

        private fun writeManifestLocked() {
            val manifest = CheckpointManifest(
                id = checkpointId,
                createdAtMs = createdAtMs,
                label = label,
                entries = entries.values.toList(),
            )
            File(sessionDir, MANIFEST_FILE).writeText(json.encodeToString(manifest), Charsets.UTF_8)
        }
    }

    fun beginSession(label: String): Session {
        pruneOldCheckpoints()
        val id = "chk_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val sessionDir = File(rootDir, id)
        return Session(id, label, sessionDir)
    }

    fun activateSession(session: Session) {
        activeSessionRef.set(session)
    }

    fun clearActiveSession(session: Session) {
        activeSessionRef.compareAndSet(session, null)
    }

    fun loadManifest(checkpointId: String): CheckpointManifest? {
        val manifestFile = File(File(rootDir, sanitizeId(checkpointId)), MANIFEST_FILE)
        if (!manifestFile.isFile) return null
        return runCatching {
            json.decodeFromString<CheckpointManifest>(manifestFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun restore(checkpointId: String): RestoreResult? {
        val sessionDir = File(rootDir, sanitizeId(checkpointId))
        val manifest = loadManifest(checkpointId) ?: return null
        var restored = 0
        var deleted = 0
        val affected = ArrayList<String>()

        for (entry in manifest.entries.asReversed()) {
            val target = File(entry.absolutePath)
            if (!entry.existedBefore) {
                if (target.exists() && target.delete()) {
                    deleted++
                    affected += entry.displayPath
                }
            } else {
                val backupName = entry.backupName ?: continue
                val backupFile = File(sessionDir, backupName)
                if (backupFile.isFile) {
                    target.parentFile?.mkdirs()
                    backupFile.copyTo(target, overwrite = true)
                    restored++
                    affected += entry.displayPath
                }
            }
        }
        return RestoreResult(
            checkpointId = manifest.id,
            restoredFiles = restored,
            deletedNewFiles = deleted,
            paths = affected.reversed(),
        )
    }

    private fun pruneOldCheckpoints() {
        val dirs = rootDir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() } ?: return
        if (dirs.size <= MAX_CHECKPOINTS) return
        dirs.drop(MAX_CHECKPOINTS).forEach { runCatching { it.deleteRecursively() } }
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "invalid" }

    companion object {
        private const val MANIFEST_FILE = "manifest.json"
        private const val MAX_CHECKPOINTS = 30
        private val activeSessionRef = AtomicReference<Session?>(null)

        fun snapshotActive(targetFile: File, displayPath: String = targetFile.name) {
            runCatching {
                activeSessionRef.get()?.snapshotBeforeModify(targetFile, displayPath)
            }
        }
    }
}
