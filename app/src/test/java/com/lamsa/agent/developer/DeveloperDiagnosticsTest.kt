package com.lamsa.agent.developer

import com.lamsa.agent.coding.InstallHistoryEntry
import com.lamsa.agent.coding.RuntimeManifestEntry
import com.lamsa.agent.coding.RuntimeSessionRecord
import com.lamsa.agent.core.CapabilitySnapshot
import com.lamsa.agent.core.ResolverState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperDiagnosticsTest {

    @Test
    fun `report contains every system section`() {
        val diagnostics = DeveloperDiagnostics(
            runtimeTools = { listOf(DeveloperDiagnostics.RuntimeToolState("python3", present = true, version = "3.11", verified = true)) },
            manifest = { listOf(RuntimeManifestEntry("python3", "3.11", "a".repeat(64), "arm64-v8a", "/x", 1L, 1L)) },
            sessions = { listOf(RuntimeSessionRecord("rs-1", "python3", startedAt = 1L)) },
            capabilities = { listOf(CapabilitySnapshot("module_codingmodule", 1, ResolverState.FAILED, true, null, 5L, "boom")) },
            history = { listOf(InstallHistoryEntry("python3", "install", "ok", "", 1L)) },
        )

        val report = diagnostics.report()
        assertTrue(report.contains("# Lamsa diagnostic report"))
        assertTrue(report.contains("## Runtime tools (1)"))
        assertTrue(report.contains("## Verified binaries (1)"))
        assertTrue(report.contains("## Terminal sessions (1, 1 need recovery)"))
        assertTrue(report.contains("## Capabilities (1)"))
        assertTrue(report.contains("## Runtime install history (1)"))
        assertTrue(report.contains("module_codingmodule: FAILED — boom"))
    }

    @Test
    fun `secrets never survive the export`() {
        val diagnostics = DeveloperDiagnostics(
            runtimeTools = { emptyList() },
            extraSections = { mapOf("Env" to "OPENAI_API_KEY=sk-abcdefghijklmnopqrst\nGH token ghp_abcdefghijklmnopqrst") },
        )

        val report = diagnostics.exportReport()
        assertFalse(report.contains("sk-abcdefghijklmnopqrst"))
        assertFalse(report.contains("ghp_abcdefghijklmnopqrst"))
        assertTrue(report.contains("[REDACTED]"))
    }

    @Test
    fun `an empty system renders a valid report without crashing`() {
        val report = DeveloperDiagnostics().report()
        assertTrue(report.contains("# Lamsa diagnostic report"))
        assertTrue(report.contains("(none registered)"))
    }
}
