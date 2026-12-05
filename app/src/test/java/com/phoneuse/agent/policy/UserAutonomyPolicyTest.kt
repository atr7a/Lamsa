package com.phoneuse.agent.policy

import org.junit.Assert.assertEquals
import org.junit.Test

class UserAutonomyPolicyTest {
    @Test fun tenIndependentCapabilitiesExistAndAreNamed() {
        assertEquals(10, ToolCapability.entries.size)
        assertEquals(10, ToolCapability.entries.map { it.preferenceKey }.distinct().size)
    }

    @Test fun disabledCapabilityAndMissingPermissionAlwaysBlock() {
        assertEquals(
            PolicyDecision.BLOCKED_DISABLED,
            UserAutonomyPolicy.evaluate(AutonomyLevel.FULL_POWER_USER, false, true, OperationRisk.READ_ONLY),
        )
        assertEquals(
            PolicyDecision.BLOCKED_PERMISSION,
            UserAutonomyPolicy.evaluate(AutonomyLevel.FULL_POWER_USER, true, false, OperationRisk.READ_ONLY),
        )
    }

    @Test fun guidedRequiresConfirmationForLocalChanges() {
        assertEquals(
            PolicyDecision.REQUIRE_CONFIRMATION,
            UserAutonomyPolicy.evaluate(AutonomyLevel.GUIDED, true, true, OperationRisk.REVERSIBLE_LOCAL),
        )
    }

    @Test fun autonomousAllowsReversibleLocalWorkButConfirmsExternalEffects() {
        assertEquals(
            PolicyDecision.ALLOW,
            UserAutonomyPolicy.evaluate(AutonomyLevel.AUTONOMOUS, true, true, OperationRisk.REVERSIBLE_LOCAL),
        )
        assertEquals(
            PolicyDecision.REQUIRE_CONFIRMATION,
            UserAutonomyPolicy.evaluate(AutonomyLevel.AUTONOMOUS, true, true, OperationRisk.EXTERNAL_SIDE_EFFECT),
        )
    }

    @Test fun everyModeKeepsCriticalActionsBehindConfirmation() {
        val critical = listOf(
            OperationRisk.EXTERNAL_SIDE_EFFECT,
            OperationRisk.FINANCIAL,
            OperationRisk.DESTRUCTIVE,
            OperationRisk.SECURITY_SENSITIVE,
            OperationRisk.CREDENTIAL_ENTRY,
        )
        for (level in AutonomyLevel.entries) {
            for (risk in critical) {
                assertEquals(
                    "$level must confirm $risk",
                    PolicyDecision.REQUIRE_CONFIRMATION,
                    UserAutonomyPolicy.evaluate(level, true, true, risk),
                )
            }
        }
    }
}
