package com.lamsa.agent.control

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Real Shizuku executor backed by dev.rikka.shizuku:api.
 * Drains stdout and stderr concurrently BEFORE waiting for exit so large outputs (like dumpsys)
 * never fill the OS pipe buffer or trigger `process hasn't exited`.
 */
class RikkaShizukuExecutor(
    private val timeoutSeconds: Long = 15L,
    private val maxOutputBytes: Int = 65_536,
) : ShizukuCommandExecutor {

    override fun isAvailable(): Boolean = runCatching {
        Shizuku.pingBinder() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    override fun unavailableReason(): String = runCatching {
        when {
            !Shizuku.pingBinder() -> "Shizuku service is not running. Start Shizuku first."
            Shizuku.isPreV11() -> "This Shizuku version is too old; update Shizuku to API v11 or newer."
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Shizuku permission has not been granted to Lamsa. Approve it in Shizuku's Authorized Apps list."
            else -> "Shizuku is available."
        }
    }.getOrElse { "Unable to inspect Shizuku state: ${it.message ?: it.javaClass.simpleName}" }

    override fun requestPermissionIfNeeded(): Boolean = runCatching {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
        Shizuku.requestPermission(SHIZUKU_REQ_CODE)
        true
    }.getOrDefault(false)

    override fun exec(command: String): Result<String> = runCatching {
        check(Shizuku.pingBinder()) { "Shizuku service is not running. Start Shizuku first." }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            runCatching { Shizuku.requestPermission(SHIZUKU_REQ_CODE) }
            throw SecurityException("Shizuku permission not yet granted for Lamsa. Approve Lamsa in the Shizuku dialog or Authorized Apps list.")
        }
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process

        var stdout = ""
        var stderr = ""
        val outReader = thread(start = true, isDaemon = true) {
            stdout = readBounded(process.inputStream, maxOutputBytes)
        }
        val errReader = thread(start = true, isDaemon = true) {
            stderr = readBounded(process.errorStream, 16_384)
        }

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        var exitCode: Int? = null
        while (System.nanoTime() < deadline) {
            exitCode = runCatching { process.exitValue() }.getOrNull()
            if (exitCode != null) break
            Thread.sleep(40)
        }
        if (exitCode == null) {
            runCatching { process.destroyForcibly() }
            outReader.join(500)
            errReader.join(500)
            if (stdout.isNotBlank()) {
                return@runCatching "$stdout\n[truncated after ${timeoutSeconds}s timeout]"
            }
            throw IllegalStateException("Shizuku command timed out after ${timeoutSeconds}s")
        }

        outReader.join(1_000)
        errReader.join(1_000)

        if (exitCode != 0 && stdout.isEmpty()) {
            throw IllegalStateException("Shizuku exit=$exitCode: ${stderr.ifBlank { "no output" }}")
        }
        buildString {
            if (stdout.isNotEmpty()) append(stdout)
            if (stderr.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("stderr: ").append(stderr)
            }
        }.ifBlank { "OK (exit=0)" }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): String = runCatching {
        val buf = ByteArray(4096)
        val sb = StringBuilder()
        var total = 0
        var truncated = false
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            if (total < maxBytes) {
                val keep = minOf(n, maxBytes - total)
                sb.append(String(buf, 0, keep, Charsets.UTF_8))
                total += keep
                if (keep < n) truncated = true
            } else {
                truncated = true
            }
        }
        val text = sb.toString().trim()
        if (truncated) "$text\n[output truncated at $maxBytes bytes]" else text
    }.getOrDefault("")

    companion object {
        private const val SHIZUKU_REQ_CODE = 7791
    }
}
