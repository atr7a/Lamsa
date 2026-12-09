package com.lamsa.agent.core

import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A module whose runs are counted, so the test can prove a blocked tool never reached it. */
private class CountingToolModule(private val name: String) : ToolModule {
    override val specs = listOf(ToolSpec(name, "counting stub", JsonObject(emptyMap())))
    var runs = 0
        private set

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        runs++
        return if (args.containsKey("fail")) ToolResult("ERROR: scripted failure", null, null, null) else ToolResult("OK", null, null, null)
    }
}

/**
 * Stage-1 master-plan gate proof: a tool registered with the resolver can never reach its module while the
 * resolver denies it — not through [ToolExecutor.execute], whatever the arguments, and every run's
 * outcome is recorded back into the resolver.
 */
class CapabilityResolverGateTest {

    private fun executorWith(module: ToolModule, resolver: CapabilityResolver): ToolExecutor = ToolExecutor(
        FakeDeviceController(listOf(com.lamsa.agent.screen.ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
        FakeUserGate(),
        extraModules = listOf(module),
        capabilityResolver = resolver,
    )

    private fun call(name: String): InputItem.FunctionCall =
        InputItem.FunctionCall("c1", name, "{}")

    private fun failingCall(name: String): InputItem.FunctionCall =
        InputItem.FunctionCall("c1", name, """{"fail":"yes"}""")

    @Test
    fun needsPermissionToolNeverReachesItsModule() = runBlocking {
        val module = CountingToolModule("gadget_ping")
        val resolver = CapabilityResolver(
            listOf(
                object : CapabilityProbe {
                    override val id = "gadget"
                    override val version = 1
                    override val tools = setOf("gadget_ping")
                    override fun probe(): ResolverState = ResolverState.NEEDS_PERMISSION
                },
            ),
        )
        val executor = executorWith(module, resolver)

        val result = executor.execute(call("gadget_ping"), current = null)

        assertTrue("Expected a BLOCKED denial, got: ${result.output}", result.output.startsWith("BLOCKED:"))
        assertEquals("A denied tool must never run", 0, module.runs)
    }

    @Test
    fun disabledCapabilityBlocksAndReEnablingLetsTheToolRun() = runBlocking {
        val module = CountingToolModule("gadget_ping")
        val resolver = CapabilityResolver(
            listOf(
                object : CapabilityProbe {
                    override val id = "gadget"
                    override val version = 1
                    override val tools = setOf("gadget_ping")
                    override fun probe(): ResolverState = ResolverState.AVAILABLE
                },
            ),
        )
        val executor = executorWith(module, resolver)

        resolver.setEnabled("gadget", false)
        val blocked = executor.execute(call("gadget_ping"), current = null)
        assertTrue(blocked.output.startsWith("BLOCKED:"))
        assertEquals(0, module.runs)

        resolver.setEnabled("gadget", true)
        val ok = executor.execute(call("gadget_ping"), current = null)
        assertEquals("OK", ok.output)
        assertEquals(1, module.runs)
    }

    @Test
    fun aFailedRunIsRecordedAndBlocksEveryLaterCallOfThatTool() = runBlocking {
        val module = CountingToolModule("gadget_ping")
        val resolver = CapabilityResolver(
            listOf(
                object : CapabilityProbe {
                    override val id = "gadget"
                    override val version = 1
                    override val tools = setOf("gadget_ping")
                    override fun probe(): ResolverState = ResolverState.AVAILABLE
                },
            ),
        )
        val executor = executorWith(module, resolver)

        val failing = executor.execute(failingCall("gadget_ping"), current = null)
        assertTrue("Expected the module's scripted ERROR, got: ${failing.output}", failing.output.startsWith("ERROR"))
        assertEquals(1, module.runs)
        assertEquals(ResolverState.FAILED, resolver.resolve("gadget").state)
        assertTrue(resolver.resolve("gadget").lastFailureReason!!.startsWith("ERROR"))

        val after = executor.execute(call("gadget_ping"), current = null)
        assertTrue("A failed capability must be blocked afterwards, got: ${after.output}", after.output.startsWith("BLOCKED:"))
        assertEquals("The module must not run again while FAILED", 1, module.runs)
    }

    @Test
    fun unregisteredToolsStillRunSoTheGateAddsNoBlindSide() = runBlocking {
        val module = CountingToolModule("free_ping")
        val executor = executorWith(module, CapabilityResolver())

        val ok = executor.execute(call("free_ping"), current = null)
        assertEquals("OK", ok.output)
        assertEquals(1, module.runs)
        assertFalse(ok.output.startsWith("BLOCKED:"))
    }
}
