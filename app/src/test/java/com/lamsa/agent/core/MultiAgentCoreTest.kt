package com.lamsa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiAgentCoreTest {
    @Test fun taskLedgerPreservesExactNumericFactsAndSubtasks() {
        val ledger = TaskLedger("Check router and Wi-Fi channels")
        ledger.setSubtasks(listOf("Ping router" to "Reachable", "Scan channels" to "Best channel"))
        ledger.updateSubtask(1, SubtaskStatus.DONE)
        ledger.recordNumericFact("router_ping_ms", "4")
        ledger.recordNumericFact("best_channel", "11")
        ledger.recordStep("lan_ping", ExecutionPath.DIRECT_INTERNAL, "192.168.1.1:80 in 4ms", true, 4L)

        val block = ledger.renderContextBlock()
        assertTrue(block.contains("router_ping_ms = 4"))
        assertTrue(block.contains("best_channel = 11"))
        assertTrue(block.contains("[DONE] #1 Ping router"))
        assertEquals(1, ledger.stepsSnapshot().size)
    }

    @Test fun plannerDecomposesMultiStepArabicAndEnglishGoals() {
        val tools = listOf("wifi_scan_channels", "lan_http_request", "flashlight", "tap", "get_screen")
        val plan = PlannerAgent.buildPlan("افحص قنوات الواي فاي ثم شغل الكشاف", tools)
        assertEquals(2, plan.size)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, plan[0].path)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, plan[1].path)
    }

    @Test fun verifierCriticSwitchesStrategyAfterRepeatedGuiFailures() {
        val eval = VerifierCritic.evaluateStep(
            toolName = "tap",
            output = "ERROR: node not clickable",
            expectedPostCondition = "Button pressed",
            consecutiveFailures = 2,
            screenChanged = false,
        )
        assertEquals(CriticVerdict.SWITCH_TO_VISION_OCR, eval.verdict)

        val captcha = VerifierCritic.evaluateStep(
            toolName = "get_screen",
            output = "Please complete reCAPTCHA",
            expectedPostCondition = "Form submitted",
            consecutiveFailures = 0,
            screenChanged = false,
        )
        assertEquals(CriticVerdict.HANDOFF_TO_USER, captcha.verdict)
    }
}
