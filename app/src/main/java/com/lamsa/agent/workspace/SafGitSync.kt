package com.lamsa.agent.workspace

import java.io.File
import java.security.MessageDigest

/**
 * Storage Access Framework (SAF) & Workspace Git Sync manifest planner.
 * Computes deterministic SHA-256 digests over tracked workspace files (respecting `.lamsaignore`)
 * to compute Added / Modified / Deleted sync deltas without requiring Root access.
 */
object SafGitSync {

    data class SyncDelta(
        val added: List<String>,
        val modified: List<String>,
        val deleted: List<String>,
    )

    fun computeManifest(manager: PosixWorkspaceManager, workspaceRoot: File): Map<String, String> {
        val root = workspaceRoot.canonicalFile
        return manager.listTrackedFiles().associate { file ->
            val rel = file.relativeTo(root).path.replace('\\', '/')
            rel to sha256(file.readBytes())
        }
    }

    fun diffManifests(previous: Map<String, String>, current: Map<String, String>): SyncDelta {
        val added = current.keys.filter { it !in previous }.sorted()
        val deleted = previous.keys.filter { it !in current }.sorted()
        val modified = current.keys.filter { it in previous && previous[it] != current[it] }.sorted()
        return SyncDelta(added = added, modified = modified, deleted = deleted)
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
