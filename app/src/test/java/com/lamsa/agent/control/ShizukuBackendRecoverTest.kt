package com.lamsa.agent.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuBackendRecoverTest {

    private class FakeExecutor(
        private var available: Boolean = false,
        private var granted: Boolean = false,
    ) : ShizukuCommandExecutor {
        override fun isAvailable(): Boolean = available
        override fun unavailableReason(): String = "Fake: Shizuku not running."
        override fun requestPermissionIfNeeded(): Boolean {
            if (granted) {
                available = true
                return true
            }
            return false
        }
        override fun exec(command: String): Result<String> = Result.success("ok")
        fun grant() {
            granted = true
        }
    }

    @Test fun recoverReportsDisabledWhenCapabilityOff() {
        val backend = ShizukuBackend(executor = FakeExecutor(), enabledProvider = { false })
        assertFalse(backend.isReady())
        assertTrue(backend.recover().contains("disabled"))
    }

    @Test fun recoverReportsUnboundWhenExecutorMissing() {
        val backend = ShizukuBackend(executor = null, enabledProvider = { true })
        assertTrue(backend.recover().contains("not bound"))
    }

    @Test fun recoverRequestsPermissionAndConfirmsAfterGrant() {
        val exec = FakeExecutor()
        val backend = ShizukuBackend(executor = exec, enabledProvider = { true })
        val first = backend.recover()
        assertEquals("Fake: Shizuku not running.", first)
        exec.grant()
        assertTrue(backend.recover().contains("request sent"))
        assertTrue(backend.recover().contains("ready"))
        assertTrue(backend.isReady())
    }

    @Test fun recoverIsNoopWhenAlreadyReady() {
        val backend = ShizukuBackend(executor = FakeExecutor(available = true), enabledProvider = { true })
        assertEquals("Shizuku is ready.", backend.recover())
    }
}
