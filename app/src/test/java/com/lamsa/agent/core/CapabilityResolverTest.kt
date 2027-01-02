package com.lamsa.agent.core

import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A probe whose state the test drives directly. */
private class TestProbe(
    override val id: String,
    override val tools: Set<String> = emptySet(),
    override val version: Int = 1,
    private var state: ResolverState = ResolverState.AVAILABLE,
) : CapabilityProbe {
    override fun probe(): ResolverState = state

    fun set(state: ResolverState) {
        this.state = state
    }
}

private class StateProbe(private val state: ResolverState) : CapabilityProbe {
    override val id = "probe_${state.name.lowercase()}"
    override val version = 3
    override val tools = setOf("tool_${state.name.lowercase()}")
    override fun probe(): ResolverState = state
}

class CapabilityResolverTest {

    @Test
    fun unknownCapabilityResolvesAsNotInstalledAndUnknownToolPasses() {
        val resolver = CapabilityResolver()
        val snapshot = resolver.resolve("nope")
        assertEquals(ResolverState.NOT_INSTALLED, snapshot.state)
        assertEquals(0, snapshot.version)
        assertFalse(resolver.isEnabled("nope"))
        assertNull("an unregistered tool must pass the gate", resolver.checkTool("anything_at_all"))
        resolver.recordSuccess("anything_at_all")
        resolver.recordFailure("anything_at_all", "ignored")
        assertNull("records for unknown tools must be no-ops", resolver.checkTool("anything_at_all"))
    }

    @Test
    fun availableAndReadyAndDegradedAllowTheirTools() {
        val resolver = CapabilityResolver(
            listOf(StateProbe(ResolverState.AVAILABLE), StateProbe(ResolverState.READY), StateProbe(ResolverState.DEGRADED)),
        )
        assertNull(resolver.checkTool("tool_available"))
        assertNull(resolver.checkTool("tool_ready"))
        assertNull(resolver.checkTool("tool_degraded"))
        assertEquals(3, resolver.resolve("probe_available").version)
    }

    @Test
    fun needsPermissionNotInstalledAndUnavailableDenyWithTheirOwnReason() {
        val resolver = CapabilityResolver(
            listOf(
                StateProbe(ResolverState.NEEDS_PERMISSION),
                StateProbe(ResolverState.NOT_INSTALLED),
                StateProbe(ResolverState.UNAVAILABLE),
            ),
        )
        assertTrue(resolver.checkTool("tool_needs_permission")!!.contains("needs a permission"))
        assertTrue(resolver.checkTool("tool_not_installed")!!.contains("not installed"))
        assertTrue(resolver.checkTool("tool_unavailable")!!.contains("unavailable"))
        assertTrue(resolver.checkTool("tool_unavailable")!!.startsWith("BLOCKED:"))
    }

    @Test
    fun failedStateBlocksUntilASuccessClearsIt() {
        val probe = TestProbe("flaky", tools = setOf("flaky_run"))
        val resolver = CapabilityResolver(listOf(probe), clock = { 1000L })
        assertNull(resolver.checkTool("flaky_run"))

        resolver.recordFailure("flaky_run", "boom: connection dropped")
        val failed = resolver.resolve("flaky")
        assertEquals(ResolverState.FAILED, failed.state)
        assertEquals(1000L, failed.lastFailureAtMs)
        assertEquals("boom: connection dropped", failed.lastFailureReason)
        assertTrue(resolver.checkTool("flaky_run")!!.contains("failed on its last run"))

        resolver.recordSuccess("flaky_run")
        val recovered = resolver.resolve("flaky")
        assertEquals(ResolverState.AVAILABLE, recovered.state)
        assertEquals(1000L, recovered.lastSuccessAtMs)
        assertNull(recovered.lastFailureReason)
        assertNull(resolver.checkTool("flaky_run"))
    }

    @Test
    fun resourceErrorIsRecordedWithoutBlockingTheNextRequest() {
        val resolver = CapabilityResolver(listOf(TestProbe("web", tools = setOf("webfetch"))), clock = { 1000L })
        resolver.noteError("webfetch", "ERROR: HTTP 404")
        assertEquals(ResolverState.AVAILABLE, resolver.resolve("web").state)
        assertEquals("ERROR: HTTP 404", resolver.resolve("web").lastFailureReason)
        assertNull(resolver.checkTool("webfetch"))
    }

    @Test
    fun failureReasonIsTruncated() {
        val resolver = CapabilityResolver(listOf(TestProbe("t", tools = setOf("t_run"))), clock = { 5L })
        resolver.recordFailure("t_run", "x".repeat(500))
        assertEquals(200, resolver.resolve("t").lastFailureReason!!.length)
    }

    @Test
    fun disableBlocksEvenAnAvailableCapabilityAndReEnableRestoresIt() {
        val resolver = CapabilityResolver(listOf(TestProbe("sw", tools = setOf("sw_run"))))
        assertTrue(resolver.isEnabled("sw"))
        assertNull(resolver.checkTool("sw_run"))

        resolver.setEnabled("sw", false)
        assertEquals(ResolverState.UNAVAILABLE, resolver.resolve("sw").state)
        assertTrue(resolver.checkTool("sw_run")!!.contains("disabled"))
        try {
            resolver.require("sw_run")
            org.junit.Assert.fail("require must throw when the capability is disabled")
        } catch (e: CapabilityNotReadyException) {
            assertEquals("sw", e.id)
        }

        resolver.setEnabled("sw", true)
        assertEquals(ResolverState.AVAILABLE, resolver.resolve("sw").state)
        assertNull(resolver.checkTool("sw_run"))
    }

    @Test
    fun setEnabledIgnoresUnknownCapabilityAndReRegisterKeepsUserChoice() {
        val resolver = CapabilityResolver()
        resolver.setEnabled("ghost", false)
        assertFalse(resolver.isEnabled("ghost"))

        val probe = TestProbe("sw", tools = setOf("sw_run"))
        resolver.register(probe)
        assertTrue(resolver.isEnabled("sw"))
        resolver.setEnabled("sw", false)
        resolver.register(TestProbe("sw", tools = setOf("sw_run")))
        assertFalse("re-registering must not silently re-enable", resolver.isEnabled("sw"))
    }

    @Test
    fun probeThrowingMarksTheCapabilityFailed() {
        val resolver = CapabilityResolver(
            listOf(
                object : CapabilityProbe {
                    override val id = "broken"
                    override val version = 1
                    override val tools = setOf("broken_run")
                    override fun probe(): ResolverState = error("probe exploded")
                },
            ),
        )
        assertEquals(ResolverState.FAILED, resolver.resolve("broken").state)
        assertTrue(resolver.checkTool("broken_run")!!.startsWith("BLOCKED:"))
    }

    @Test
    fun requireThrowsOnlyWhenNotReady() {
        val resolver = CapabilityResolver(listOf(TestProbe("ok", tools = setOf("ok_run"))))
        resolver.require("ok_run")
        resolver.require("unregistered_tool")

        resolver.recordFailure("ok_run", "dead")
        try {
            resolver.require("ok_run")
            org.junit.Assert.fail("require must throw for a failed capability")
        } catch (e: CapabilityNotReadyException) {
            assertEquals(ResolverState.FAILED, resolveState(resolver, e.id))
        }
    }

    private fun resolveState(resolver: CapabilityResolver, id: String): ResolverState = resolver.resolve(id).state

    @Test
    fun forModulesGuardsExactlyTheOfferedTools() {
        val module = StubToolModule("modone", setOf("modone_a", "modone_b"))
        val empty = StubToolModule("modtwo", emptySet())
        val resolver = CapabilityResolver.forModules(listOf(module, empty))

        assertNull(resolver.checkTool("modone_a"))
        assertNull(resolver.checkTool("modone_b"))
        assertEquals("module_stubtoolmodule", resolver.resolve("module_stubtoolmodule").id)
        assertEquals(ResolverState.AVAILABLE, resolver.resolve("module_stubtoolmodule").state)
        assertNull("an empty module offers nothing to guard", resolver.checkTool("modtwo_tool"))
    }

    @Test
    fun snapshotCarriesFullHistory() {
        val resolver = CapabilityResolver(listOf(TestProbe("hist", tools = setOf("hist_run"))), clock = { 42L })
        resolver.recordSuccess("hist_run")
        resolver.recordFailure("hist_run", "later failure")
        val snapshot = resolver.resolve("hist")
        assertEquals("hist", snapshot.id)
        assertEquals(1, snapshot.version)
        assertEquals(ResolverState.FAILED, snapshot.state)
        assertTrue(snapshot.enabled)
        assertEquals(42L, snapshot.lastSuccessAtMs)
        assertEquals(42L, snapshot.lastFailureAtMs)
        assertEquals("later failure", snapshot.lastFailureReason)
    }
}

/** Minimal module used only to exercise [CapabilityResolver.forModules]. */
private class StubToolModule(private val prefix: String, override val offered: Set<String>) : ToolModule {
    override val specs = listOf(
        ToolSpec("${prefix}_a", "stub", JsonObject(emptyMap())),
        ToolSpec("${prefix}_b", "stub", JsonObject(emptyMap())),
        ToolSpec("${prefix}_tool", "stub", JsonObject(emptyMap())),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult =
        ToolResult("stub", null, null, null)
}
