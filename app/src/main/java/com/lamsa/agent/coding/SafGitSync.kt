package com.lamsa.agent.coding

import java.io.File
import java.security.MessageDigest

/**
 * Abstraction over Android Storage Access Framework (SAF) external directories,
 * enabling deterministic unit testing on JVM and clean wiring to `DocumentFile` on Android.
 */
interface SafMirrorAdapter {
    fun hasExternalGitDirectory(): Boolean
    fun listRelativeFiles(): List<SafFileEntry>
    fun readBytes(relativePath: String): ByteArray?
    fun writeBytes(relativePath: String, content: ByteArray)
}

data class SafFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
)

data class SyncConflict(
    val relativePath: String,
    val baselineSha256: String,
    val externalSha256: String,
    val localSha256: String,
)

data class SafSyncReport(
    val externalGitReadOnly: Boolean,
    val filesCopied: List<String>,
    val filesSkippedIgnored: List<String>,
    val conflicts: List<SyncConflict> = emptyList(),
    val checkpointId: String? = null,
)

/**
 * Zero-dependency shadow checkpoint & one-tap Rewind manager for internal POSIX workspaces.
 * Stores immutable file snapshots inside `.lamsa-checkpoints/<id>/` so Rewind works reliably
 * on Android even before offline PRoot/Git binaries are installed.
 */
class ShadowCheckpointManager(
    private val workspaceManager: PosixWorkspaceManager,
) {
    fun createCheckpoint(handle: PosixWorkspaceManager.WorkspaceHandle, label: String): String {
        val safeLabel = label.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40)
        val id = "${System.currentTimeMillis()}_$safeLabel"
        val snapshotDir = File(handle.checkpointDir, id).apply { mkdirs() }
        val manifest = mutableListOf<String>()

        for (relPath in workspaceManager.listTrackedFiles(handle)) {
            val src = workspaceManager.resolveSafe(handle, relPath)
            val dst = File(snapshotDir, relPath)
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
            manifest.add(relPath)
        }
        File(snapshotDir, MANIFEST_FILE).writeText(manifest.joinToString("\n"))
        return id
    }

    fun rewind(handle: PosixWorkspaceManager.WorkspaceHandle, checkpointId: String): Boolean {
        val snapshotDir = File(handle.checkpointDir, checkpointId)
        val manifestFile = File(snapshotDir, MANIFEST_FILE)
        if (!snapshotDir.isDirectory || !manifestFile.exists()) return false

        val snapshotFiles = manifestFile.readLines().filter { it.isNotBlank() }.toSet()
        val currentFiles = workspaceManager.listTrackedFiles(handle).toSet()

        // Remove files added after the checkpoint
        for (extra in currentFiles - snapshotFiles) {
            val target = workspaceManager.resolveSafe(handle, extra)
            if (target.exists()) target.delete()
        }

        // Restore exact snapshot file contents
        for (relPath in snapshotFiles) {
            val src = File(snapshotDir, relPath)
            if (src.exists()) {
                val dst = workspaceManager.resolveSafe(handle, relPath)
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
        }
        return true
    }

    fun listCheckpoints(handle: PosixWorkspaceManager.WorkspaceHandle): List<String> =
        handle.checkpointDir
            .listFiles()
            ?.filter { it.isDirectory && File(it, MANIFEST_FILE).exists() }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()

    companion object {
        private const val MANIFEST_FILE = ".checkpoint-manifest"
    }
}

/**
 * Bidirectional SAF <-> Internal POSIX Workspace synchronizer following `docs/WORKSPACE.md`:
 * - External `.git` folders are strictly read-only to avoid corrupting desktop Git history.
 * - `.lamsaignore` and 25MB binary limits are enforced on both pull and push.
 * - SHA-256 baseline comparison prevents silent overwrites when an external app edits a file.
 */
class SafGitSync(
    private val workspaceManager: PosixWorkspaceManager,
    private val checkpointManager: ShadowCheckpointManager = ShadowCheckpointManager(workspaceManager),
) {
    fun pullFromSaf(
        handle: PosixWorkspaceManager.WorkspaceHandle,
        saf: SafMirrorAdapter,
    ): SafSyncReport {
        val externalGitPresent = saf.hasExternalGitDirectory()
        val copied = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val baseline = loadBaseline(handle).toMutableMap()

        for (entry in saf.listRelativeFiles()) {
            if (workspaceManager.shouldIgnore(handle, entry.relativePath, entry.sizeBytes)) {
                skipped.add(entry.relativePath)
                continue
            }
            val bytes = saf.readBytes(entry.relativePath) ?: continue
            val dst = workspaceManager.resolveSafe(handle, entry.relativePath)
            dst.parentFile?.mkdirs()
            dst.writeBytes(bytes)
            baseline[entry.relativePath] = sha256Hex(bytes)
            copied.add(entry.relativePath)
        }

        saveBaseline(handle, baseline)
        val cpId = checkpointManager.createCheckpoint(handle, "saf_pull")
        return SafSyncReport(
            externalGitReadOnly = externalGitPresent,
            filesCopied = copied.sorted(),
            filesSkippedIgnored = skipped.sorted(),
            checkpointId = cpId,
        )
    }

    fun pushToSaf(
        handle: PosixWorkspaceManager.WorkspaceHandle,
        saf: SafMirrorAdapter,
    ): SafSyncReport {
        val externalGitPresent = saf.hasExternalGitDirectory()
        val baseline = loadBaseline(handle).toMutableMap()
        val pushed = mutableListOf<String>()
        val conflicts = mutableListOf<SyncConflict>()

        for (relPath in workspaceManager.listTrackedFiles(handle)) {
            if (relPath == PosixWorkspaceManager.LAMSA_IGNORE_FILE ||
                relPath == PosixWorkspaceManager.LAMSA_MEMORY_FILE
            ) {
                continue
            }
            val localFile = workspaceManager.resolveSafe(handle, relPath)
            val localBytes = localFile.readBytes()
            val localHash = sha256Hex(localBytes)
            val baseHash = baseline[relPath]

            if (baseHash == localHash) continue // Unchanged locally

            val externalBytes = saf.readBytes(relPath)
            val externalHash = externalBytes?.let { sha256Hex(it) }

            if (baseHash != null && externalHash != null && externalHash != baseHash && externalHash != localHash) {
                conflicts.add(
                    SyncConflict(
                        relativePath = relPath,
                        baselineSha256 = baseHash,
                        externalSha256 = externalHash,
                        localSha256 = localHash,
                    ),
                )
                continue
            }

            saf.writeBytes(relPath, localBytes)
            baseline[relPath] = localHash
            pushed.add(relPath)
        }

        saveBaseline(handle, baseline)
        return SafSyncReport(
            externalGitReadOnly = externalGitPresent,
            filesCopied = pushed.sorted(),
            filesSkippedIgnored = emptyList(),
            conflicts = conflicts,
        )
    }

    private fun loadBaseline(handle: PosixWorkspaceManager.WorkspaceHandle): Map<String, String> {
        val file = File(handle.checkpointDir, BASELINE_FILE)
        if (!file.exists()) return emptyMap()
        return file.readLines()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
            }
            .toMap()
    }

    private fun saveBaseline(handle: PosixWorkspaceManager.WorkspaceHandle, baseline: Map<String, String>) {
        val file = File(handle.checkpointDir, BASELINE_FILE)
        val body = baseline.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" }
        file.writeText(body)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BASELINE_FILE = ".saf-baseline.sha256"
    }
}
