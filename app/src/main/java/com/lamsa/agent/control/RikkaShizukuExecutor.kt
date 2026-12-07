package com.lamsa.agent.control

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * Real Shizuku executor backed by dev.rikka.shizuku:api.
 * Automatically checks binder availability, requests user authorization inside Shizuku when needed,
 * and executes allowlisted commands through Shizuku's privileged shell process.
 */
class RikkaShizukuExecutor(
    private val timeoutSeconds: Long = 15L,
) : ShizukuCommandExecutor {

    override fun isAvailable(): Boolean = runCatching {
        if (!Shizuku.pingBinder()) return false
        if (Shizuku.isPreV11()) return false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            true
        } else {
            runCatching { Shizuku.requestPermission(SHIZUKU_REQ_CODE) }
            false
        }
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
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw IllegalStateException("Shizuku command timed out after ${timeoutSeconds}s")
        }
        val stdout = process.inputStream.bufferedReader().readText().trim()
        val stderr = process.errorStream.bufferedReader().readText().trim()
        val exitCode = process.exitValue()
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

    companion object {
        private const val SHIZUKU_REQ_CODE = 7791
    }
}
