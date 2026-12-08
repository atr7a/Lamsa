package com.lamsa.agent.coding

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class TerminalRunStatus { IDLE, RUNNING, DONE, FAILED, CANCELLED }

data class TerminalSessionState(
    val command: String = "",
    val status: TerminalRunStatus = TerminalRunStatus.IDLE,
    val lines: List<String> = emptyList(),
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
)

/**
 * Live streaming terminal session for Lamsa with automatic secret redaction,
 * real process cancellation, and `.log` file export.
 */
class LiveTerminalSession(
    private val maxDisplayLines: Int = 500,
    /** WP-8: the hidden on-device runtime bin dir, prepended to PATH for every session command. */
    private val runtimeBinDir: File? = null,
) {

    private val _state = MutableStateFlow(TerminalSessionState())
    val state: StateFlow<TerminalSessionState> = _state.asStateFlow()

    @Volatile
    private var activeProcess: Process? = null

    fun runCommand(workingDir: File, commandParts: List<String>): TerminalSessionState {
        val cmdText = redactSecrets(commandParts.joinToString(" "))
        val startMs = System.currentTimeMillis()
        val buffer = mutableListOf<String>()
        _state.value = TerminalSessionState(command = cmdText, status = TerminalRunStatus.RUNNING)

        return try {
            val pb = ProcessBuilder(commandParts)
                .directory(workingDir)
                .redirectErrorStream(true)
            runtimeBinDir?.let { OnDeviceRuntime.prependPath(pb.environment(), it) }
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
            val done = TerminalSessionState(
                command = cmdText,
                status = finalStatus,
                lines = buffer.toList(),
                exitCode = code,
                durationMs = System.currentTimeMillis() - startMs,
            )
            _state.value = done
            done
        } catch (t: Throwable) {
            val failed = TerminalSessionState(
                command = cmdText,
                status = TerminalRunStatus.FAILED,
                lines = buffer + redactSecrets("Error: ${t.message}"),
                exitCode = -1,
                durationMs = System.currentTimeMillis() - startMs,
            )
            _state.value = failed
            failed
        } finally {
            activeProcess = null
        }
    }

    fun cancel() {
        activeProcess?.destroyForcibly()
        _state.value = _state.value.copy(status = TerminalRunStatus.CANCELLED)
    }

    fun exportLog(targetDir: File): File {
        targetDir.mkdirs()
        val file = File(targetDir, "terminal_${System.currentTimeMillis()}.log")
        val s = _state.value
        val content = buildString {
            appendLine("$ ${s.command}")
            appendLine("status=${s.status} exit=${s.exitCode} duration=${s.durationMs}ms")
            appendLine("---")
            s.lines.forEach { appendLine(it) }
        }
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    companion object {
        private val secretPatterns = listOf(
            Regex("""(BOT_TOKEN|API_KEY|TOKEN|PASSWORD|SECRET)\s*=\s*\S+""", RegexOption.IGNORE_CASE),
            Regex("""Bearer\s+[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE),
            Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
            Regex("""ghp_[A-Za-z0-9]{16,}"""),
        )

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
