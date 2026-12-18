package com.lamsa.agent.coding

import com.lamsa.agent.policy.PermissionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SandboxTerminalIsolationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `sandbox terminal assigns isolated session env and reports non-zero exit clearly`() {
        val dir = tmp.newFolder("proj")
        val terminal = SandboxTerminal(permissionMode = { PermissionMode.ALLOW_ALWAYS })

        val r1 = terminal.execute(dir, "echo \$LAMSA_SESSION_ID:\$TMPDIR")
        val r2 = terminal.execute(dir, "echo \$LAMSA_SESSION_ID:\$TMPDIR")

        assertEquals(0, r1.exitCode)
        assertEquals(0, r2.exitCode)
        val id1 = r1.output.trim().substringBefore(':')
        val id2 = r2.output.trim().substringBefore(':')
        assertTrue(id1.isNotBlank())
        assertNotEquals(id1, id2)

        val err = terminal.execute(dir, "exit 7")
        assertEquals(7, err.exitCode)
        assertFalse(err.output.isBlank())
    }

    @Test
    fun `sandbox terminal reports success stdout and failure stderr with exit code`() {
        val dir = tmp.newFolder("terminal-results")
        val terminal = SandboxTerminal(permissionMode = { PermissionMode.ALLOW_ALWAYS })

        val success = terminal.execute(dir, "printf 'hello\\n'")
        assertEquals(0, success.exitCode)
        assertEquals("hello", success.stdout.trim())
        assertEquals("", success.stderr)

        val failure = terminal.execute(dir, "printf 'boom\\n' >&2; exit 7")
        assertEquals(7, failure.exitCode)
        assertTrue(failure.stderr.contains("boom"))
        assertEquals("boom", failure.stderr.trim())
    }

    @Test
    fun `sandbox terminal drains output beyond capture limit and preserves exit status`() {
        val dir = tmp.newFolder("terminal-output-cap")
        val terminal = SandboxTerminal(permissionMode = { PermissionMode.ALLOW_ALWAYS })

        val result = terminal.execute(dir, "yes x | head -c 200000", maxOutputBytes = 1024)

        assertEquals(0, result.exitCode)
        assertTrue(result.stdout.toByteArray(Charsets.UTF_8).size <= 1024)
        assertTrue(result.stdout.isNotEmpty())
    }

    @Test
    fun `sandbox terminal enforces timeout and real cancellation`() {
        val dir = tmp.newFolder("terminal-stop")
        val terminal = SandboxTerminal(permissionMode = { PermissionMode.ALLOW_ALWAYS })

        val timedOut = terminal.execute(dir, "sleep 2", timeoutSeconds = 1)
        assertTrue(timedOut.timedOut)
        assertEquals(-1, timedOut.exitCode)

        var cancelledResult: com.lamsa.agent.coding.TerminalResult? = null
        val thread = Thread {
            cancelledResult = terminal.execute(dir, "sleep 10", timeoutSeconds = 30)
        }
        thread.start()
        Thread.sleep(200)
        terminal.cancelActiveProcess()
        thread.join(5_000)
        assertFalse(thread.isAlive)
        assertTrue(cancelledResult?.cancelled == true)
    }
}
