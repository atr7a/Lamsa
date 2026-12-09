package com.lamsa.agent.perception

import com.lamsa.agent.perception.UiRecoveryLadder.Attempt
import com.lamsa.agent.perception.UiRecoveryLadder.Level
import com.lamsa.agent.perception.UiRecoveryLadder.LadderCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRecoveryLadderTest {

    private val full = LadderCapabilities(
        accessibilityConnected = true,
        imeShown = true,
        visionUsable = true,
        shizukuBound = true,
        webviewAvailable = true,
        virtualDisplayProbed = true,
    )

    @Test
    fun `order follows the strict L1 to L7 sequence when everything is available`() {
        assertEquals(
            listOf(
                Level.L1_INTENT, Level.L2_ACCESSIBILITY, Level.L3_IME, Level.L4_VISION,
                Level.L5_SHIZUKU, Level.L6_WEBVIEW, Level.L7_VIRTUAL_DISPLAY,
            ),
            UiRecoveryLadder.order(full),
        )
    }

    @Test
    fun `a missing accessibility drops L2 and vision takes over`() {
        val caps = full.copy(accessibilityConnected = false, shizukuBound = false)
        val order = UiRecoveryLadder.order(caps)
        assertTrue(Level.L2_ACCESSIBILITY !in order)
        assertTrue(Level.L5_SHIZUKU !in order)
        assertTrue(Level.L4_VISION in order)
    }

    @Test
    fun `L7 never appears without a real capability probe`() {
        val caps = full.copy(virtualDisplayProbed = false)
        assertTrue(Level.L7_VIRTUAL_DISPLAY !in UiRecoveryLadder.order(caps))
        val plan = UiRecoveryLadder.plan(caps)
        assertTrue(plan.attempts.none { it.level == Level.L7_VIRTUAL_DISPLAY })
    }

    @Test
    fun `each strategy gets exactly two attempts then the ladder moves on`() {
        val caps = full.copy(virtualDisplayProbed = false)
        val plan = UiRecoveryLadder.plan(caps)
        assertEquals(12, plan.attempts.size)
        assertEquals(2, plan.attempts.count { it.level == Level.L2_ACCESSIBILITY })

        var attempt: Attempt? = null
        repeat(13) { attempt = UiRecoveryLadder.nextAfter(attempt, caps) }
        assertNull("the ladder is exhausted after two attempts per level", attempt)
        assertTrue(UiRecoveryLadder.exhaustedMessage("tap #3").contains("exhausted"))
    }
}
