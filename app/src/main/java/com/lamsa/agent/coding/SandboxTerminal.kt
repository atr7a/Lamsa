package com.lamsa.agent.coding

import com.lamsa.agent.policy.PermissionMode
import com.lamsa.agent.security.AuditCategory
import com.lamsa.agent.security.AuditLog
import com.lamsa.agent.security.SecretRedactor
import java.io.File
import java.util.concurrent.TimeUnit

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
    val stdout: String = "",
    val stderr: String = "",
    val cancelled: Boolean = false,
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
    /** WP-3: under ALLOW_* permissions, non-destructive commands outside the allowlist run without a card. */
    private val permissionMode: () -> PermissionMode = { PermissionMode.ASK_ALWAYS },
    /** WP-8: the hidden on-device runtime bin dir, prepended to PATH so installed tools resolve. */
    private val runtimeBinDir: File? = null,
) {
    @Volatile private var activeProcess: Process? = null
    @Volatile private var cancelRequested: Boolean = false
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

        // WP-3: a power user's ALLOW_* choice skips the allowlist/chaining confirmations, but the hard
        // security wall above (su/sudo, rm -rf /, fork bombs, ...) still blocks destructive commands.
        if (permissionMode() != PermissionMode.ASK_ALWAYS) {
            return PolicyCheck.Allowed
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

    @Synchronized
    fun execute(
        workingDir: File,
        command: String,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SEC,
        maxOutputBytes: Int = MAX_OUTPUT_BYTES,
    ): TerminalResult {
        cancelRequested = false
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

        val sessionId = java.util.UUID.randomUUID().toString().take(8)
        val sessionDir = runCatching {
            java.nio.file.Files.createTempDirectory("lamsa_term_${sessionId}_").toFile()
        }.getOrNull()

        return try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", command)
                .directory(canonicalDir)
                .redirectErrorStream(false)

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
            env["LAMSA_SESSION_ID"] = sessionId
            env["LAMSA_WORKSPACE"] = canonicalDir.absolutePath
            val isolatedHome = sessionDir ?: canonicalDir
            env["HOME"] = isolatedHome.absolutePath
            env["TMPDIR"] = isolatedHome.absolutePath
            env["TMP"] = isolatedHome.absolutePath
            env["TEMP"] = isolatedHome.absolutePath
            runtimeBinDir?.let { OnDeviceRuntime.prependPath(env, it) }

            val process = pb.start()
            activeProcess = process
            if (cancelRequested) process.destroyForcibly()
            val clampedTimeout = timeoutSeconds.coerceIn(1L, MAX_TIMEOUT_SEC)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
            val outputLimit = maxOutputBytes.coerceAtLeast(0)
            val stdoutFuture = pool.submit<String> { readAndDrain(process.inputStream, outputLimit) }
            val stderrFuture = pool.submit<String> { readAndDrain(process.errorStream, outputLimit) }
            val finished = process.waitFor(clampedTimeout, TimeUnit.SECONDS)
            if (cancelRequested) {
                val partialOut = runCatching { stdoutFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
                val partialErr = runCatching { stderrFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
                pool.shutdownNow()
                val dur = System.currentTimeMillis() - start
                auditLog?.record(AuditCategory.TERMINAL, "exec_cancel", command, "cancelled", "session=$sessionId")
                return TerminalResult(
                    command, -1, "Cancelled",
                    dur,
                    cancelled = true,
                    stdout = SecretRedactor.redact(partialOut),
                    stderr = SecretRedactor.redact(partialErr),
                )
            }
            if (!finished) {
                process.destroyForcibly()
                val partialOut = runCatching { stdoutFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
                val partialErr = runCatching { stderrFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
                pool.shutdownNow()
                val dur = System.currentTimeMillis() - start
                auditLog?.record(AuditCategory.TERMINAL, "exec_timeout", command, "timeout", "sec=$clampedTimeout,session=$sessionId")
                return TerminalResult(
                    command, -1,
                    "Timed out after ${clampedTimeout}s; session=$sessionId",
                    dur,
                    timedOut = true,
                    stdout = SecretRedactor.redact(partialOut),
                    stderr = SecretRedactor.redact(partialErr),
                )
            }
            val stdout = runCatching { stdoutFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
            val stderr = runCatching { stderrFuture.get(2L, TimeUnit.SECONDS) }.getOrDefault("")
            pool.shutdown()
            val redactedOut = SecretRedactor.redact(stdout)
            val redactedErr = SecretRedactor.redact(stderr)
            val code = process.exitValue()
            val dur = System.currentTimeMillis() - start
            val formatted = buildString {
                if (redactedOut.isNotBlank()) append(redactedOut)
                if (redactedErr.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(redactedErr)
                }
                if (code != 0 && isEmpty()) append("[Command exited with code $code; no output]")
            }.trim()
            auditLog?.record(AuditCategory.TERMINAL, "exec", command, "exit=$code", "ms=$dur,session=$sessionId")
            TerminalResult(command, code, formatted, dur, stdout = redactedOut, stderr = redactedErr)
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - start
            val msg = SecretRedactor.redact(e.message ?: "Execution failed")
            auditLog?.record(AuditCategory.TERMINAL, "exec_error", command, "error", "session=$sessionId,$msg")
            TerminalResult(command, -1, "ERROR: $msg", dur)
        } finally {
            activeProcess = null
            sessionDir?.let { runCatching { it.deleteRecursively() } }
        }
    }

    fun cancelActiveProcess() {
        cancelRequested = true
        activeProcess?.destroyForcibly()
    }

    private fun readAndDrain(stream: java.io.InputStream, limit: Int): String {
        val captured = java.io.ByteArrayOutputStream(minOf(limit, 8 * 1024))
        val buffer = ByteArray(8 * 1024)
        stream.use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                val remaining = limit - captured.size()
                if (remaining > 0) captured.write(buffer, 0, minOf(count, remaining))
            }
        }
        return captured.toByteArray().toString(Charsets.UTF_8)
    }

    companion object {
        const val DEFAULT_TIMEOUT_SEC = 30L
        const val MAX_TIMEOUT_SEC = 120L
        const val MAX_OUTPUT_BYTES = 64 * 1024

        val SAFE_ALLOWLIST = setOf(
            "ls", "pwd", "cat", "head", "tail", "wc", "grep", "find", "echo", "diff",
            "stat", "file", "which", "git", "python3", "python", "gradle", "./gradlew", "java", "kotlinc",
            "yt-dlp", "ffmpeg", "7z", "7za",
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
