package com.lamsa.agent.coding

import com.lamsa.agent.security.AuditCategory
import com.lamsa.agent.security.AuditLog
import com.lamsa.agent.security.NetworkAllowlist
import com.lamsa.agent.security.SecretRedactor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

@Serializable
data class LocalCommit(
    val id: String,
    val message: String,
    val timestampMs: Long,
    val filesChanged: Int,
)

data class GitStatusSummary(
    val branch: String,
    val initialized: Boolean,
    val usingNativeGit: Boolean,
    val changedFiles: List<String>,
    val remoteUrl: String?,
)

/**
 * Git & repository engine for Lamsa projects.
 * Uses native `git` via [SandboxTerminal] when available on device, and seamlessly falls back to
 * a lightweight pure-Kotlin snapshot/commit log under `.lamsa/vcs/` on stock Android devices without a `git` binary.
 */
class GitEngine(
    private val terminal: SandboxTerminal,
    private val networkAllowlist: NetworkAllowlist,
    private val auditLog: AuditLog? = null,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun hasNativeGit(projectDir: File): Boolean {
        val probe = terminal.execute(projectDir, "git --version", timeoutSeconds = 5)
        return probe.exitCode == 0
    }

    fun initRepo(projectDir: File): String {
        if (!projectDir.exists()) projectDir.mkdirs()
        if (hasNativeGit(projectDir)) {
            val res = terminal.execute(projectDir, "git init")
            val gitDir = File(projectDir, ".git")
            if (res.exitCode == 0 && gitDir.isDirectory) {
                ensureNativeIdentity(projectDir)
                auditLog?.record(AuditCategory.GIT, "init", projectDir.name, "exit=0")
                return res.output.ifBlank { "Initialized Git repository" }
            }
            auditLog?.record(
                AuditCategory.GIT,
                "init_native_fallback",
                projectDir.name,
                "exit=${res.exitCode}, hasGitDir=${gitDir.isDirectory}",
            )
        }
        val vcsDir = File(projectDir, ".lamsa/vcs").apply { mkdirs() }
        val headFile = File(vcsDir, "HEAD")
        if (!headFile.exists()) headFile.writeText("main")
        val logFile = File(vcsDir, "commits.json")
        if (!logFile.exists()) logFile.writeText("[]")
        saveSnapshot(projectDir, File(vcsDir, "snapshot"))
        auditLog?.record(AuditCategory.GIT, "init_local_vcs", projectDir.name, "ok")
        return "Initialized local Lamsa VCS (branch: main)"
    }

    fun status(projectDir: File): GitStatusSummary {
        val remote = readRemoteUrl(projectDir)
        if (hasNativeGit(projectDir) && File(projectDir, ".git").isDirectory) {
            val branchRes = terminal.execute(projectDir, "git rev-parse --abbrev-ref HEAD", timeoutSeconds = 5)
            val statusRes = terminal.execute(projectDir, "git status --short", timeoutSeconds = 5)
            val branch = branchRes.output.trim().ifBlank { "main" }
            val changed = statusRes.output.lines().map { it.trim() }.filter { it.isNotEmpty() }
            return GitStatusSummary(branch, initialized = true, usingNativeGit = true, changedFiles = changed, remoteUrl = remote)
        }
        val vcsDir = File(projectDir, ".lamsa/vcs")
        if (!vcsDir.isDirectory) {
            return GitStatusSummary("main", initialized = false, usingNativeGit = false, changedFiles = emptyList(), remoteUrl = remote)
        }
        val branch = File(vcsDir, "HEAD").takeIf { it.isFile }?.readText()?.trim().orEmpty().ifBlank { "main" }
        val snapDir = File(vcsDir, "snapshot")
        val changed = computeChangedAgainstSnapshot(projectDir, snapDir)
        return GitStatusSummary(branch, initialized = true, usingNativeGit = false, changedFiles = changed, remoteUrl = remote)
    }

    fun diff(projectDir: File): String {
        if (hasNativeGit(projectDir) && File(projectDir, ".git").isDirectory) {
            val res = terminal.execute(projectDir, "git diff", timeoutSeconds = 10)
            return res.output.ifBlank { "(no unstaged changes)" }
        }
        val snapDir = File(projectDir, ".lamsa/vcs/snapshot")
        if (!snapDir.isDirectory) return "(repository not initialized)"
        val changed = computeChangedAgainstSnapshot(projectDir, snapDir)
        if (changed.isEmpty()) return "(no changes)"
        return changed.joinToString("\n\n") { entry ->
            val rel = entry.substringAfter(" ").trim()
            val oldFile = File(snapDir, rel)
            val newFile = File(projectDir, rel)
            val oldText = if (oldFile.isFile) oldFile.readText() else ""
            val newText = if (newFile.isFile) newFile.readText() else ""
            DiffEngine.generateUnifiedDiff(rel, oldText, newText)
        }
    }

    fun commit(projectDir: File, message: String): String {
        val cleanMsg = SecretRedactor.redact(message.trim())
        require(cleanMsg.isNotEmpty()) { "Commit message cannot be empty" }
        if (hasNativeGit(projectDir) && File(projectDir, ".git").isDirectory) {
            ensureNativeIdentity(projectDir)
            terminal.execute(projectDir, "git add -A")
            val safeArg = cleanMsg.replace("\"", "\\\"")
            val res = terminal.execute(projectDir, "git commit -m \"$safeArg\"")
            auditLog?.record(AuditCategory.GIT, "commit", projectDir.name, "exit=${res.exitCode}", cleanMsg)
            return res.output
        }
        val vcsDir = File(projectDir, ".lamsa/vcs")
        if (!vcsDir.isDirectory) initRepo(projectDir)
        val snapDir = File(vcsDir, "snapshot")
        val changed = computeChangedAgainstSnapshot(projectDir, snapDir)
        saveSnapshot(projectDir, snapDir)

        val logFile = File(vcsDir, "commits.json")
        val existing = runCatching {
            json.decodeFromString<List<LocalCommit>>(logFile.readText())
        }.getOrDefault(emptyList()).toMutableList()
        val id = MessageDigest.getInstance("SHA-256")
            .digest("${System.currentTimeMillis()}:$cleanMsg".toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(7)
        existing.add(0, LocalCommit(id, cleanMsg, System.currentTimeMillis(), changed.size))
        logFile.writeText(json.encodeToString(existing))
        auditLog?.record(AuditCategory.GIT, "commit_local", projectDir.name, "ok", "$id: $cleanMsg")
        return "[$id] $cleanMsg (${changed.size} file(s) changed)"
    }

    fun log(projectDir: File, limit: Int = 20): List<LocalCommit> {
        val logFile = File(projectDir, ".lamsa/vcs/commits.json")
        if (!logFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<LocalCommit>>(logFile.readText()).take(limit)
        }.getOrDefault(emptyList())
    }

    fun setRemote(projectDir: File, remoteUrl: String): NetworkAllowlist.Decision {
        val decision = networkAllowlist.checkUrl(remoteUrl)
        if (decision is NetworkAllowlist.Decision.Blocked) {
            auditLog?.record(AuditCategory.SECURITY, "git_remote_blocked", remoteUrl, "blocked", decision.reason)
            return decision
        }
        val cfgDir = File(projectDir, ".lamsa/vcs").apply { mkdirs() }
        File(cfgDir, "remote.txt").writeText(SecretRedactor.redact(remoteUrl.trim()))
        auditLog?.record(AuditCategory.GIT, "set_remote", projectDir.name, "ok", remoteUrl)
        return decision
    }

    /**
     * CI runners and fresh Android workspaces may not have a Git author configured.
     * Set a repository-local identity so commits work without touching global user settings.
     */
    private fun ensureNativeIdentity(projectDir: File) {
        terminal.execute(projectDir, "git config --local user.name \"Lamsa\"")
        terminal.execute(projectDir, "git config --local user.email \"lamsa@localhost\"")
    }

    private fun readRemoteUrl(projectDir: File): String? =
        File(projectDir, ".lamsa/vcs/remote.txt").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    private fun saveSnapshot(projectDir: File, snapDir: File) {
        snapDir.deleteRecursively()
        snapDir.mkdirs()
        projectDir.walkTopDown()
            .onEnter { it.name != ".lamsa" && it.name != ".git" && it.name != "build" }
            .filter { it.isFile }
            .forEach { file ->
                val rel = file.relativeTo(projectDir).path
                val dest = File(snapDir, rel)
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
    }

    private fun computeChangedAgainstSnapshot(projectDir: File, snapDir: File): List<String> {
        val currentFiles = projectDir.walkTopDown()
            .onEnter { it.name != ".lamsa" && it.name != ".git" && it.name != "build" }
            .filter { it.isFile }
            .associateBy { it.relativeTo(projectDir).path.replace(File.separatorChar, '/') }
        val snapFiles = if (snapDir.isDirectory) {
            snapDir.walkTopDown()
                .filter { it.isFile }
                .associateBy { it.relativeTo(snapDir).path.replace(File.separatorChar, '/') }
        } else emptyMap()

        val changes = mutableListOf<String>()
        for ((rel, file) in currentFiles) {
            val prev = snapFiles[rel]
            when {
                prev == null -> changes += "A $rel"
                prev.length() != file.length() || !prev.readBytes().contentEquals(file.readBytes()) -> changes += "M $rel"
            }
        }
        for (rel in snapFiles.keys) {
            if (rel !in currentFiles) changes += "D $rel"
        }
        return changes.sorted()
    }
}
