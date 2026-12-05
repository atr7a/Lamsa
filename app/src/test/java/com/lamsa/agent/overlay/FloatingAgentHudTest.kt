package com.lamsa.agent.overlay

import com.lamsa.agent.core.ExecutionPath
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingAgentHudTest {
    @Test fun distinguishesDirectInternalFromVisualScreenModes() {
        val hud = FloatingAgentHudController()
        hud.showStep(ExecutionPath.DIRECT_INTERNAL, "LanHttpTool GET 192.168.1.1")
        assertEquals(HudExecutionMode.DIRECT_INTERNAL_ONE_STEP, hud.state.value.mode)
        assertEquals("Direct Internal (1-Step)", FloatingAgentHudController.modeBadge(hud.state.value.mode, arabic = false))
        assertEquals("تنفيذ داخلي مباشر (خطوة واحدة)", FloatingAgentHudController.modeBadge(hud.state.value.mode, arabic = true))

        hud.showStep(ExecutionPath.GUI_VISION, "Tap Play button")
        assertEquals(HudExecutionMode.VISUAL_SCREEN_CONTROL, hud.state.value.mode)
        assertEquals("تنفيذ بصري على الشاشة", FloatingAgentHudController.modeBadge(hud.state.value.mode, arabic = true))
    }

    @Test fun pauseAndResumeSuspendsAndResumesCleanly() = runTest {
        val hud = FloatingAgentHudController()
        hud.showStep(ExecutionPath.GUI_VISION, "Waiting")
        hud.pause()
        assertTrue(hud.state.value.paused)

        val waiter = async { hud.awaitIfPaused(); "resumed" }
        assertFalse(waiter.isCompleted)
        hud.resume()
        assertEquals("resumed", waiter.await())
    }
}
