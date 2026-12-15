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
}
