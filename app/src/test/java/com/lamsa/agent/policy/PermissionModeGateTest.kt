package com.lamsa.agent.policy

import com.lamsa.agent.coding.SandboxMode
import com.lamsa.agent.coding.SandboxTerminal
import com.lamsa.agent.core.ConfirmPolicyGate
import com.lamsa.agent.core.FakeUserGate
import com.lamsa.agent.risk.RiskCategory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-3 acceptance: the run permission modes, including the medium GUIDED default.
 * - ALLOW_THIS_TASK / ALLOW_ALWAYS skip confirmation cards for CHANGE and DELETE only.
 * - SEND, MONEY, SECURITY and CREDENTIAL work always ask, in every mode.
 * - The terminal skips allowlist/chaining confirmations under ALLOW_*, but the hard security
 *   wall (su/sudo, rm -rf /, fork bombs, ...) still blocks.
 * - UserAutonomyPolicy allows DESTRUCTIVE under ALLOW_*; FINANCIAL and friends still confirm.
 */
class PermissionModeGateTest {
    private fun gate(mode: PermissionMode, confirmSend: Boolean = true, claimed: Boolean = false) =
        ConfirmPolicyGate(FakeUserGate(), claimed = claimed, confirmSend = { confirmSend }, permissionMode = { mode })

    @Test fun allowedByPermissionModeCoversOnlyChangeAndDelete() {
        for (mode in listOf(PermissionMode.ALLOW_THIS_TASK, PermissionMode.ALLOW_ALWAYS)) {
            assertTrue(allowedByPermissionMode(mode, RiskCategory.CHANGE))
            assertTrue(allowedByPermissionMode(mode, RiskCategory.DELETE))
            assertFalse(allowedByPermissionMode(mode, RiskCategory.SEND))
            assertFalse(allowedByPermissionMode(mode, RiskCategory.MONEY))
            assertFalse(allowedByPermissionMode(mode, RiskCategory.SECURITY))
        }
        for (category in RiskCategory.entries) {
            assertFalse(allowedByPermissionMode(PermissionMode.ASK_ALWAYS, category))
        }
    }

    @Test fun guidedAllowsEditsButKeepsDeleteConfirmation() = runTest {
        val inner = FakeUserGate()
        val g = ConfirmPolicyGate(inner, confirmSend = { true }, permissionMode = { PermissionMode.GUIDED })
        assertTrue(g.confirm(RiskCategory.CHANGE, "rewrite portfolio.html"))
        assertTrue(g.confirm(RiskCategory.DELETE, "remove old files"))
        assertEquals(1, inner.confirms.size)
        assertTrue(allowedByPermissionMode(PermissionMode.GUIDED, RiskCategory.CHANGE))
        assertFalse(allowedByPermissionMode(PermissionMode.GUIDED, RiskCategory.DELETE))
    }

    @Test fun allowAlwaysSkipsChangeAndDeleteCards() = runTest {
        val inner = FakeUserGate()
        val g = ConfirmPolicyGate(inner, confirmSend = { true }, permissionMode = { PermissionMode.ALLOW_ALWAYS })
        assertTrue(g.confirm(RiskCategory.CHANGE, "rewrite build.gradle.kts"))
        assertTrue(g.confirm(RiskCategory.DELETE, "remove the stale output directory"))
        assertTrue("no card reached the user for CHANGE/DELETE", inner.confirms.isEmpty())
    }

    @Test fun askAlwaysStillAsksForChangeAndDelete() = runTest {
        val inner = FakeUserGate()
        val g = ConfirmPolicyGate(inner, confirmSend = { true }, permissionMode = { PermissionMode.ASK_ALWAYS })
        assertTrue(g.confirm(RiskCategory.CHANGE, "rewrite build.gradle.kts"))
        assertTrue(g.confirm(RiskCategory.DELETE, "remove the stale output directory"))
        assertEquals(listOf(RiskCategory.CHANGE, RiskCategory.DELETE), inner.confirms.map { it.first })
    }

    @Test fun moneySecurityAndSendAlwaysAskEvenUnderAllowAlways() = runTest {
        val inner = FakeUserGate()
        val g = ConfirmPolicyGate(inner, confirmSend = { true }, permissionMode = { PermissionMode.ALLOW_ALWAYS })
        assertTrue(g.confirm(RiskCategory.MONEY, "pay 12.00 USD"))
        assertTrue(g.confirm(RiskCategory.SECURITY, "grant accessibility service"))
        assertTrue(g.confirm(RiskCategory.SEND, "send the message"))
        assertEquals(
            "MONEY/SECURITY/SEND cards still reached the user",
            listOf(RiskCategory.MONEY, RiskCategory.SECURITY, RiskCategory.SEND),
            inner.confirms.map { it.first },
        )
    }

    @Test fun unclaimedSendStillAsksUnderAllowAlways() = runTest {
        val inner = FakeUserGate()
        val g = ConfirmPolicyGate(inner, claimed = false, confirmSend = { false }, permissionMode = { PermissionMode.ALLOW_ALWAYS })
        assertTrue(g.confirm(RiskCategory.SEND, "model-written message"))
        assertEquals(listOf(RiskCategory.SEND), inner.confirms.map { it.first })
    }

    @Test fun terminalSkipsAllowlistUnderAllowAlwaysButKeepsHardWall() {
        val terminal = SandboxTerminal(
            mode = { SandboxMode.STRICT_ALLOWLIST },
            permissionMode = { PermissionMode.ALLOW_ALWAYS },
        )
        assertEquals(
            SandboxTerminal.PolicyCheck.Allowed,
            terminal.evaluateCommand("curl https://example.com/data.json -o out.json"),
        )
        assertEquals(
            SandboxTerminal.PolicyCheck.Allowed,
            terminal.evaluateCommand("echo hi > notes.txt && cat notes.txt"),
        )
        assertTrue(terminal.evaluateCommand("sudo rm -rf /") is SandboxTerminal.PolicyCheck.Blocked)
        assertTrue(terminal.evaluateCommand("su root") is SandboxTerminal.PolicyCheck.Blocked)
        assertTrue(
            terminal.evaluateCommand(":(){ :|:& };:") is SandboxTerminal.PolicyCheck.Blocked,
        )
    }

    @Test fun terminalUnderAskAlwaysPermissionsKeepsTheAllowlist() {
        val terminal = SandboxTerminal(
            mode = { SandboxMode.STRICT_ALLOWLIST },
            permissionMode = { PermissionMode.ASK_ALWAYS },
        )
        assertTrue(
            terminal.evaluateCommand("curl https://example.com/data.json -o out.json")
                is SandboxTerminal.PolicyCheck.NeedsConfirmation,
        )
    }

    @Test fun autonomyAllowsDestructiveOnlyUnderAllowModes() {
        for (mode in listOf(PermissionMode.ALLOW_THIS_TASK, PermissionMode.ALLOW_ALWAYS)) {
            assertEquals(
                PolicyDecision.ALLOW,
                UserAutonomyPolicy.evaluate(AutonomyLevel.GUIDED, true, true, OperationRisk.DESTRUCTIVE, mode),
            )
        }
        assertEquals(
            PolicyDecision.REQUIRE_CONFIRMATION,
            UserAutonomyPolicy.evaluate(AutonomyLevel.GUIDED, true, true, OperationRisk.DESTRUCTIVE),
        )
    }

    @Test fun autonomyStillConfirmsFinancialSecurityAndCredentialsUnderAllowAlways() {
        val critical = listOf(
            OperationRisk.FINANCIAL,
            OperationRisk.SECURITY_SENSITIVE,
            OperationRisk.CREDENTIAL_ENTRY,
            OperationRisk.EXTERNAL_SIDE_EFFECT,
        )
        for (risk in critical) {
            assertEquals(
                "$risk must confirm even under ALLOW_ALWAYS",
                PolicyDecision.REQUIRE_CONFIRMATION,
                UserAutonomyPolicy.evaluate(AutonomyLevel.FULL_POWER_USER, true, true, risk, PermissionMode.ALLOW_ALWAYS),
            )
        }
    }
}
