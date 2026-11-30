package com.phoneuse.coding

import com.phoneuse.security.AuditCategory
import com.phoneuse.security.AuditLog
import com.phoneuse.security.SecretRedactor
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

enum class SandboxMode {
    /** Only read-only & safe build/git commands in [SAFE_ALLOWLIST] run automatically; others require confirmation. */
    STRICT_ALLOWLIST,
    /** Every shell command requires explicit user preview & confirmation. */
    ASK_ALWAYS,
}

data class TerminalResult(
    val command: String,
    val exitCode: Int,
    val output: String,
    val durationMs: Long,
    val timedOut: Boolean = false,
    val blockedReason: String? = null,
)

/**
 * Controlled command runner confined to a project directory.
 * - Blocks destructive system/root escape commands.
 * - Strips sensitive environment variables (API keys, tokens, signing passwords).
 * - Enforces timeout and output caps, and redacts secrets from stdout/stderr.
 */
class SandboxTerminal(
    private val auditLog: AuditLog? = null,
    private val mode: () -> SandboxMode = { SandboxMode.STRICT_ALLOWLIST },
) {
    sealed interface PolicyCheck {
        data object Allowed : PolicyCheck
        data class NeedsConfirmation(val reason: String) : PolicyCheck
        data class Blocked(val reason: String) : PolicyCheck
    }

    /**
     * Decides whether [command] may run without asking. Only one plain read-only command passes: any shell
     * syntax, any path leaving [workingDir] and any program that can run code needs the user's confirmation.
     */
    fun evaluateCommand(command: String, workingDir: File? = null): PolicyCheck {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return PolicyCheck.Blocked("Empty command")

        for (pattern in HARD_BLOCKED_PATTERNS) {
            if (pattern.containsMatchIn(trimmed)) {
                return PolicyCheck.Blocked("Command blocked by security sandbox: matches dangerous pattern")
            }
        }

        if (mode() == SandboxMode.ASK_ALWAYS) {
            return PolicyCheck.NeedsConfirmation("Terminal policy is set to ask before every command")
        }

        if (!PLAIN_COMMAND.matches(trimmed)) {
            return PolicyCheck.NeedsConfirmation("Command contains shell syntax (chaining, quotes, globs or a new line)")
        }
        val tokens = trimmed.split(' ').filter { it.isNotEmpty() }
        val executable = tokens.first()
        if (executable !in SAFE_ALLOWLIST) {
            return PolicyCheck.NeedsConfirmation("Command '$executable' is outside the read-only allowlist")
        }
        if (tokens.drop(1).any { leavesProject(it, workingDir) }) {
            return PolicyCheck.NeedsConfirmation("Command refers to a path outside the project")
        }
        if (executable == "git" && !isReadOnlyGit(tokens.drop(1))) {
            return PolicyCheck.NeedsConfirmation("Only read-only Git commands run without confirmation")
        }
        return PolicyCheck.Allowed
    }

    private fun leavesProject(token: String, workingDir: File?): Boolean {
        if (token.startsWith("-")) return '/' in token || ".." in token
        if (token.startsWith("/") || token.split('/').any { it == ".." }) return true
        if (workingDir == null) return false
        val root = workingDir.canonicalFile
        val target = File(root, token).canonicalFile // follows symlinks
        return target != root && !target.path.startsWith(root.path + File.separator)
    }

    private fun isReadOnlyGit(args: List<String>): Boolean = when (args.firstOrNull()) {
        "--version" -> args.size == 1
        "status", "diff", "log", "show", "rev-parse" -> args.drop(1).none { arg ->
            UNSAFE_GIT_FLAGS.any { arg.startsWith(it) }
        }
        "branch" -> args.drop(1).all { it == "--list" || it == "-a" }
        else -> false
    }

    fun execute(
        workingDir: File,
        command: String,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SEC,
        maxOutputBytes: Int = MAX_OUTPUT_BYTES,
    ): TerminalResult {
        val start = System.currentTimeMillis()
        val check = evaluateCommand(command, workingDir)
        if (check is PolicyCheck.Blocked) {
            auditLog?.record(AuditCategory.SECURITY, "terminal_blocked", command, "blocked", check.reason)
            return TerminalResult(command, -1, check.reason, 0L, blockedReason = check.reason)
        }

        val canonicalDir = workingDir.canonicalFile
        if (!canonicalDir.isDirectory) {
            return TerminalResult(command, -1, "Working directory does not exist", 0L, blockedReason = "missing_dir")
        }

        return try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", command)
                .directory(canonicalDir)
                .redirectErrorStream(true)

            // Fallback to /bin/sh on JVM/Linux host tests
            if (!File("/system/bin/sh").exists()) {
                pb.command("/bin/sh", "-c", command)
            }

            // Strip any sensitive env vars from child process
            val env = pb.environment()
            val sensitiveKeys = env.keys.filter { key ->
                val upper = key.uppercase()
                SENSITIVE_ENV_TOKENS.any { token -> token in upper }
            }
            sensitiveKeys.forEach { env.remove(it) }
            env["LAMSA_SANDBOX"] = "1"
            env["HOME"] = canonicalDir.absolutePath

            val process = pb.start()
            // Drain while the command runs: a full pipe would otherwise block it until the timeout.
            val captured = ByteArrayOutputStream()
            val reader = thread(isDaemon = true) {
                runCatching {
                    val buffer = ByteArray(8192)
                    var n = process.inputStream.read(buffer)
                    while (n >= 0) {
                        synchronized(captured) {
                            val room = maxOutputBytes + 1 - captured.size()
                            if (room > 0) captured.write(buffer, 0, minOf(n, room))
                        }
                        n = process.inputStream.read(buffer)
                    }
                }
            }
            val clampedTimeout = timeoutSeconds.coerceIn(1L, MAX_TIMEOUT_SEC)
            val finished = process.waitFor(clampedTimeout, TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            reader.join(READER_JOIN_MS)

            val rawBytes = synchronized(captured) { captured.toByteArray() }
            val truncated = rawBytes.size > maxOutputBytes
            val text = String(rawBytes, 0, minOf(rawBytes.size, maxOutputBytes), Charsets.UTF_8)
            val redacted = SecretRedactor.redact(text) + if (truncated) "\n... [output truncated at $maxOutputBytes bytes]" else ""
            val dur = System.currentTimeMillis() - start
            if (!finished) {
                auditLog?.record(AuditCategory.TERMINAL, "exec_timeout", command, "timeout", "sec=$clampedTimeout")
                return TerminalResult(command, -1, "$redacted\n[Timed out after ${clampedTimeout}s]", dur, timedOut = true)
            }
            val code = process.exitValue()
            auditLog?.record(AuditCategory.TERMINAL, "exec", command, "exit=$code", "ms=$dur")
            TerminalResult(command, code, redacted, dur)
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - start
            val msg = SecretRedactor.redact(e.message ?: "Execution failed")
            auditLog?.record(AuditCategory.TERMINAL, "exec_error", command, "error", msg)
            TerminalResult(command, -1, "ERROR: $msg", dur)
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_SEC = 30L
        const val MAX_TIMEOUT_SEC = 120L
        const val MAX_OUTPUT_BYTES = 64 * 1024

        val SAFE_ALLOWLIST = setOf("ls", "pwd", "cat", "head", "tail", "wc", "grep", "echo", "diff", "stat", "which", "git")

        private const val READER_JOIN_MS = 1_000L
        private val PLAIN_COMMAND = Regex("""[\p{L}\p{N} _./=:,@+\-]+""")
        private val UNSAFE_GIT_FLAGS = listOf("--output", "--ext-diff", "--textconv", "--exec")
        private val SENSITIVE_ENV_TOKENS = listOf("KEY", "SECRET", "TOKEN", "PASSWORD", "PASS", "AUTH", "RELEASE_")
        private val HARD_BLOCKED_PATTERNS = listOf(
            Regex("""(?i)\brm\s+-[a-z]*r[a-z]*f[a-z]*\s+/(?:\s|$)"""),
            Regex("""(?i)\b(?:su|sudo|doas)\b"""),
            Regex("""(?i)\bchmod\s+777\s+/"""),
            Regex("""(?i)\b(?:mkfs|dd\s+if=|reboot|shutdown)\b"""),
            Regex("""(?i)(?:curl|wget)\b[^|]*\|\s*(?:sh|bash|zsh)"""),
            Regex("""(?i):\(\)\s*\{\s*:\|:\s*&\s*\}\s*;"""),
            Regex("""(?i)/dev/(?:sd|mmcblk|block)"""),
        )
    }
}
