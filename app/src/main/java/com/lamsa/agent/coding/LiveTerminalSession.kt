package com.lamsa.agent.coding

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class TerminalRunStatus { IDLE, RUNNING, DONE, FAILED, CANCELLED, STOPPED }

data class TerminalSessionState(
    val sessionId: String = "",
    val scope: TerminalSessionScope = TerminalSessionScope.USER,
    val command: String = "",
    val status: TerminalRunStatus = TerminalRunStatus.IDLE,
    val lines: List<String> = emptyList(),
    val commandHistory: List<String> = emptyList(),
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val logPath: String = "",
)

/**
 * Controlled streaming command runner for Lamsa with automatic secret redaction,
 * per-session env/TMPDIR/history/`.log` isolation, real process cancellation,
 * and restart recovery via [RuntimeStateStore] (`stopped / needs recovery`, no auto-re-run).
 *
 * Note: This executes commands via `ProcessBuilder` and is intentionally not advertised
 * as a full interactive PTY. For full PTY or elevated workloads, delegate to Termux/Shizuku.
 */
class LiveTerminalSession(
    private val maxDisplayLines: Int = 500,
    /** WP-8: the hidden on-device runtime bin dir, prepended to PATH for every session command. */
    private val runtimeBinDir: File? = null,
    val scope: TerminalSessionScope = TerminalSessionScope.USER,
    private val stateStore: RuntimeStateStore? = null,
    private val logDir: File? = null,
) {

    /** Explicit capability honesty flag: this runner is not a full PTY. */
    val isFullPty: Boolean = false
    val runnerMode: String = "controlled_process_builder"

    private val _state = MutableStateFlow(TerminalSessionState(scope = scope))
    val state: StateFlow<TerminalSessionState> = _state.asStateFlow()

    private val sessionHistory = mutableListOf<String>()

    @Volatile
    private var activeProcess: Process? = null

    fun runCommand(workingDir: File, commandParts: List<String>): TerminalSessionState {
        val sessionId = java.util.UUID.randomUUID().toString().take(8)
        val sessionTmp = runCatching {
            java.nio.file.Files.createTempDirectory("lamsa_live_${scope.name.lowercase()}_${sessionId}_").toFile()
        }.getOrNull()
        val cmdText = redactSecrets(commandParts.joinToString(" "))
        sessionHistory.add(cmdText)
        if (sessionHistory.size > RuntimeStateStore.MAX_COMMAND_HISTORY) {
            sessionHistory.removeAt(0)
        }
        val sessionLogPath = logDir?.let { dir ->
            dir.mkdirs()
            File(dir, logFileName(scope, sessionId)).absolutePath
        }.orEmpty()

        val persisted = stateStore?.openSession(
            tool = commandParts.firstOrNull().orEmpty().ifBlank { "command" },
            logPath = sessionLogPath,
            scope = scope,
            initialCommand = cmdText,
        )

        val startMs = System.currentTimeMillis()
        val buffer = mutableListOf<String>()
        _state.value = TerminalSessionState(
            sessionId = sessionId,
            scope = scope,
            command = cmdText,
            status = TerminalRunStatus.RUNNING,
            commandHistory = sessionHistory.toList(),
            logPath = sessionLogPath,
        )

        return try {
            val pb = ProcessBuilder(commandParts)
                .directory(workingDir)
                .redirectErrorStream(true)
            val env = pb.environment()
            stripSensitiveEnv(env)
            env["LAMSA_SESSION_ID"] = sessionId
            env["LAMSA_SESSION_SCOPE"] = scope.name.lowercase()
            sessionTmp?.let {
                env["TMPDIR"] = it.absolutePath
                env["TMP"] = it.absolutePath
                env["TEMP"] = it.absolutePath
            }
            runtimeBinDir?.let { OnDeviceRuntime.prependPath(env, it) }
            val proc = pb.start()
            activeProcess = proc

            proc.inputStream.bufferedReader(Charsets.UTF_8).useLines { seq ->
                seq.forEach { rawLine ->
                    buffer.add(redactSecrets(rawLine))
                    if (buffer.size > maxDisplayLines) buffer.removeAt(0)
                    _state.value = _state.value.copy(
                        lines = buffer.toList(),
                        durationMs = System.currentTimeMillis() - startMs,
                    )
                }
            }

            val code = proc.waitFor()
            val finalStatus = if (_state.value.status == TerminalRunStatus.CANCELLED) {
                TerminalRunStatus.CANCELLED
            } else if (code == 0) {
                TerminalRunStatus.DONE
            } else {
                TerminalRunStatus.FAILED
            }
            val persistedStatus = when (finalStatus) {
                TerminalRunStatus.CANCELLED -> TerminalLifecycleStatus.CANCELLED
                TerminalRunStatus.DONE -> TerminalLifecycleStatus.COMPLETED
                TerminalRunStatus.STOPPED -> TerminalLifecycleStatus.STOPPED
                else -> TerminalLifecycleStatus.FAILED
            }
            persisted?.let { stateStore?.closeSession(it.id, code, persistedStatus) }

            val done = TerminalSessionState(
                sessionId = sessionId,
                scope = scope,
                command = cmdText,
                status = finalStatus,
                lines = buffer.toList(),
                commandHistory = sessionHistory.toList(),
                exitCode = code,
                durationMs = System.currentTimeMillis() - startMs,
                logPath = sessionLogPath,
            )
            _state.value = done
            if (sessionLogPath.isNotBlank()) {
                runCatching { writeLogFile(File(sessionLogPath), done) }
            }
            done
        } catch (t: Throwable) {
            persisted?.let { stateStore?.closeSession(it.id, -1, TerminalLifecycleStatus.FAILED) }
            val failed = TerminalSessionState(
                sessionId = sessionId,
                scope = scope,
                command = cmdText,
                status = TerminalRunStatus.FAILED,
                lines = buffer + redactSecrets("Error: ${t.message}"),
                commandHistory = sessionHistory.toList(),
                exitCode = -1,
                durationMs = System.currentTimeMillis() - startMs,
                logPath = sessionLogPath,
            )
            _state.value = failed
            if (sessionLogPath.isNotBlank()) {
                runCatching { writeLogFile(File(sessionLogPath), failed) }
            }
            failed
        } finally {
            activeProcess = null
            sessionTmp?.let { runCatching { it.deleteRecursively() } }
        }
    }

    /** Marks interrupted persisted sessions as stopped / needs recovery without auto-re-running them. */
    fun recoverInterruptedSessions(): List<RuntimeSessionRecord> =
        stateStore?.markInterruptedAsStopped().orEmpty()

    fun cancel() {
        activeProcess?.destroyForcibly()
        _state.value = _state.value.copy(status = TerminalRunStatus.CANCELLED)
    }

    fun exportLog(targetDir: File): File {
        targetDir.mkdirs()
        val s = _state.value
        val fileName = logFileName(s.scope, s.sessionId.ifBlank { System.currentTimeMillis().toString() })
        val file = File(targetDir, fileName)
        writeLogFile(file, s)
        return file
    }

    private fun writeLogFile(file: File, s: TerminalSessionState) {
        val content = buildString {
            appendLine("$ ${s.command}")
            appendLine("scope=${s.scope.name.lowercase()} session=${s.sessionId} runner=$runnerMode pty=$isFullPty")
            appendLine("status=${s.status} exit=${s.exitCode} duration=${s.durationMs}ms")
            appendLine("---")
            s.lines.forEach { appendLine(it) }
        }
        file.writeText(content, Charsets.UTF_8)
    }

    companion object {
        private val SENSITIVE_ENV_TOKENS = listOf("KEY", "SECRET", "TOKEN", "PASSWORD", "PASS", "AUTH", "RELEASE_")
        private val secretPatterns = listOf(
            Regex("""(BOT_TOKEN|API_KEY|TOKEN|PASSWORD|SECRET)\s*=\s*\S+""", RegexOption.IGNORE_CASE),
            Regex("""Bearer\s+[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE),
            Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
            Regex("""ghp_[A-Za-z0-9]{16,}"""),
        )

        fun logFileName(scope: TerminalSessionScope, sessionId: String): String =
            "terminal_${scope.name.lowercase()}_${sessionId}.log"

        fun stripSensitiveEnv(env: MutableMap<String, String>) {
            val sensitiveKeys = env.keys.filter { key ->
                val upper = key.uppercase()
                SENSITIVE_ENV_TOKENS.any { token -> token in upper }
            }
            sensitiveKeys.forEach { env.remove(it) }
        }

        fun redactSecrets(line: String): String {
            var clean = line
            for (regex in secretPatterns) {
                clean = regex.replace(clean) { m ->
                    val prefix = m.value.substringBefore("=").takeIf { it != m.value }
                    if (prefix != null) "$prefix=[REDACTED]" else "[REDACTED]"
                }
            }
            return clean
        }
    }
}
