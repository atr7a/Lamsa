package com.lamsa.agent.coding

import java.io.File
import java.security.MessageDigest

/**
 * Stage-4 binary verification: a downloaded runtime binary is only accepted when every hard fact
 * checks out — HTTPS is enforced by the download layer, here we verify content (SHA-256),
 * architecture (ABI), execute permission, a version string, and that the binary stayed inside the
 * private runtime root. A tool is NEVER reported as "installed" before this passes.
 */
data class BinaryExpectation(
    val sha256: String,
    val abi: String,
    val version: String = "",
    val minSizeBytes: Long = 1L,
)

sealed interface VerificationResult {
    data object Verified : VerificationResult
    data class Rejected(val reasons: List<String>) : VerificationResult
}

object BinaryVerifier {

    /** Verifies [file] against [expected]; [allowedAbis] mirrors `Build.SUPPORTED_ABIS` on device. */
    fun verify(
        file: File,
        expected: BinaryExpectation,
        allowedAbis: Collection<String>,
        runtimeRoot: File,
    ): VerificationResult {
        val reasons = mutableListOf<String>()

        if (!file.isFile) {
            return VerificationResult.Rejected(listOf("binary does not exist: ${file.name}"))
        }
        if (file.length() < expected.minSizeBytes) {
            reasons += "binary too small (${file.length()} bytes, expected >= ${expected.minSizeBytes})"
        }
        if (expected.abi !in allowedAbis) {
            reasons += "abi '${expected.abi}' is not supported by this device (${allowedAbis.joinToString(", ")})"
        }
        if (!file.canExecute()) {
            reasons += "binary lacks the execute permission"
        }
        if (expected.version.isBlank()) {
            reasons += "version string is empty; refusing to mark an unversioned binary installed"
        }
        val actualSha = sha256(file)
        if (!actualSha.equals(expected.sha256, ignoreCase = true)) {
            reasons += "sha256 mismatch (expected ${expected.sha256.take(12)}…, got ${actualSha.take(12)}…)"
        }
        if (!isInside(file, runtimeRoot)) {
            reasons += "binary escaped the runtime root: ${file.path}"
        }

        return if (reasons.isEmpty()) VerificationResult.Verified else VerificationResult.Rejected(reasons)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Canonical-path containment: the binary must resolve inside the private runtime root. */
    fun isInside(file: File, runtimeRoot: File): Boolean {
        val canonical = file.canonicalFile
        val root = runtimeRoot.canonicalFile
        return canonical.path.startsWith(root.path + File.separator) || canonical.path == root.path
    }
}
