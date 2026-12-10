package com.lamsa.agent.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Directive §7 UI honesty: the status line reflects what verifyServer actually proved. */
class McpVerificationLabelTest {

    @Test
    fun verifiedStateShowsTheProofNotJustACount() {
        val label = verificationLabel(
            McpVerification(McpVerificationState.VERIFIED_WITH_TEST_CALL, 12, "get_page", "page text"),
        )
        assertTrue(label, label.startsWith("Verified"))
        assertTrue(label, label.contains("12"))
        assertTrue(label, label.contains("get_page"))
    }

    @Test
    fun discoveredOnlyExplainsWhyThereIsNoVerification() {
        val failed = verificationLabel(
            McpVerification(McpVerificationState.DISCOVERED_ONLY, 3, "delete_all", "boom"),
        )
        assertTrue(failed, failed.startsWith("Discovered only"))
        assertTrue(failed, failed.contains("delete_all"))
        assertTrue(failed, failed.contains("boom"))

        val noSafeTool = verificationLabel(
            McpVerification(McpVerificationState.DISCOVERED_ONLY, 5, null, "no safe tool"),
        )
        assertTrue(noSafeTool, noSafeTool.contains("no safe read-only tool to test"))
    }

    @Test
    fun failedStateCarriesThePreciseReason() {
        val label = verificationLabel(McpVerification(McpVerificationState.FAILED, 0, null, "connection refused"))
        assertEquals("Connection failed: connection refused", label)
    }
}
