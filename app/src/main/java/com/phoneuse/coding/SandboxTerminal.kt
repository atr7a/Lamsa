package com.phoneuse.coding

import com.phoneuse.security.AuditCategory
import com.phoneuse.security.AuditLog
import com.phoneuse.security.SecretRedactor
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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

    fun evaluateCommand(command: String): PolicyCheck {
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

        val executable = trimmed.split(Regex("""\s+""")).firstOrNull()?.substringAfterLast('/') ?: ""
        val hasShellChain = SHELL_CHAIN_CHARS.any { it in trimmed }
        if (hasShellChain) {
            return PolicyCheck.NeedsConfirmation("Command contains shell chaining or redirection")
        }
        if (executable !in SAFE_ALLOWLIST) {
            return PolicyCheck.NeedsConfirmation("Command '$executable' is outside the read/build allowlist")
        }
        if (executable == "git" && GIT_MUTATING_SUBCOMMANDS.any { Regex("""\bgit\s+$it\b""").containsMatchIn(trimmed) }) {
            return PolicyCheck.NeedsConfirmation("Mutating Git command requires confirmation")
        }
        return PolicyCheck.Allowed
    }

    fun execute(
        workingDir: File,
        command: String,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SEC,
        maxOutputBytes: Int = MAX_OUTPUT_BYTES,
    ): TerminalResult {
        val start = System.currentTimeMillis()
        val check = evaluateCommand(command)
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
            val clampedTimeout = timeoutSeconds.coerceIn(1L, MAX_TIMEOUT_SEC)
            val captured = ByteArrayOutputStream(minOf(maxOutputBytes.coerceAtLeast(0), 8192))
            val truncated = AtomicBoolean(false)
            // Drain stdout/stderr while the process is running. Waiting first can deadlock once the OS pipe fills.
            val reader = Thread({
                process.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    var kept = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val remaining = (maxOutputBytes - kept).coerceAtLeast(0)
                        val accepted = minOf(count, remaining)
                        if (accepted > 0) {
                            captured.write(buffer, 0, accepted)
                            kept += accepted
                        }
                        if (accepted < count) truncated.set(true)
                    }
                }
            }, "lamsa-terminal-output").apply { isDaemon = true }
            reader.start()

            val finished = process.waitFor(clampedTimeout, TimeUnit.SECONDS)
            if (!finished) {
                // Android's Process API does not expose ProcessHandle/descendants. Terminate the shell process
                // directly; do not attempt to address a process tree using unsupported desktop-JVM APIs.
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            }
            reader.join(2_000)
            if (reader.isAlive) {
                runCatching { process.inputStream.close() }
                reader.join(500)
            }

            val text = captured.toByteArray().toString(Charsets.UTF_8)
            val suffix = if (truncated.get()) "\n... [output truncated at $maxOutputBytes bytes]" else ""
            val redacted = SecretRedactor.redact(text) + suffix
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

        val SAFE_ALLOWLIST = setOf(
            "ls", "pwd", "cat", "head", "tail", "wc", "grep", "find", "echo", "diff",
            "stat", "file", "which", "git", "python3", "python", "gradle", "./gradlew", "java", "kotlinc",
        )

        private val GIT_MUTATING_SUBCOMMANDS = setOf("push", "reset", "clean", "rebase", "force", "remote")
        private val SHELL_CHAIN_CHARS = listOf(";", "&&", "||", "|", "`", "$(", ">", ">>")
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
