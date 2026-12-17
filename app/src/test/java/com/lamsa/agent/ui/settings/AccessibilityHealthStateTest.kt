package com.lamsa.agent.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityHealthStateTest {
    @Test
    fun enabledButDisconnectedStillShowsAsSelectedAndNeedsAttention() {
        val state = AccessibilityHealthState.ENABLED_DISCONNECTED

        assertTrue(state.selectedInSystemSettings)
        assertTrue(state.needsAttention)
    }

    @Test
    fun disabledServiceIsNotSelectedAndConnectedServiceNeedsNoAttention() {
        assertFalse(AccessibilityHealthState.RESTRICTED_OR_OFF.selectedInSystemSettings)
        assertFalse(AccessibilityHealthState.CONNECTED_LIVE.needsAttention)
    }
}
