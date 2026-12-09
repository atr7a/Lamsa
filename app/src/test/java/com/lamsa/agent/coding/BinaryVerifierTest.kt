package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BinaryVerifierTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val root: File get() = tmp.root

    private fun writeBinary(content: String, name: String = "python3", makeExecutable: Boolean = true): File {
        val file = File(root, name)
        file.writeText(content)
        file.setExecutable(makeExecutable)
        return file
    }

    private fun expected(file: File, abi: String = "arm64-v8a") = BinaryExpectation(
        sha256 = BinaryVerifier.sha256(file),
        abi = abi,
        version = "3.11.4",
    )

    @Test
    fun `a fully matching binary is verified`() {
        val file = writeBinary("#!/system/bin/sh\necho hi\n")
        val result = BinaryVerifier.verify(file, expected(file), listOf("arm64-v8a", "x86_64"), root)
        assertEquals(VerificationResult.Verified, result)
    }

    @Test
    fun `a tampered binary is rejected by sha mismatch`() {
        val file = writeBinary("original")
        val expectation = expected(file).copy(sha256 = "0".repeat(64))
        val result = BinaryVerifier.verify(file, expectation, listOf("arm64-v8a"), root)
        assertTrue(result is VerificationResult.Rejected)
        assertTrue((result as VerificationResult.Rejected).reasons.first().contains("sha256 mismatch"))
    }

    @Test
    fun `missing execute permission is rejected`() {
        val file = writeBinary("payload", makeExecutable = false)
        val result = BinaryVerifier.verify(file, expected(file), listOf("arm64-v8a"), root)
        assertTrue(result is VerificationResult.Rejected)
        assertTrue((result as VerificationResult.Rejected).reasons.any { it.contains("execute permission") })
    }

    @Test
    fun `unsupported abi and escaped path are rejected`() {
        val file = writeBinary("payload")
        val result = BinaryVerifier.verify(file, expected(file, abi = "riscv64"), listOf("arm64-v8a"), root)
        assertTrue(result is VerificationResult.Rejected)
        assertTrue((result as VerificationResult.Rejected).reasons.any { it.contains("abi") })

        val outside = java.nio.file.Files.createTempDirectory("outside").toFile()
        val escaped = File(outside, "python3").apply { writeText("payload"); setExecutable(true) }
        val escapeResult = BinaryVerifier.verify(escaped, expected(escaped), listOf("arm64-v8a"), root)
        assertTrue(escapeResult is VerificationResult.Rejected)
        assertTrue((escapeResult as VerificationResult.Rejected).reasons.any { it.contains("runtime root") })
    }

    @Test
    fun `empty version is rejected`() {
        val file = writeBinary("payload")
        val expectation = expected(file).copy(version = "")
        val result = BinaryVerifier.verify(file, expectation, listOf("arm64-v8a"), root)
        assertTrue(result is VerificationResult.Rejected)
        assertTrue((result as VerificationResult.Rejected).reasons.any { it.contains("version") })
    }
}
