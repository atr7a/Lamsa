package com.lamsa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiAgentCoreTest {
    @Test fun taskLedgerPreservesExactNumericFactsAndSubtasks() {
        val ledger = TaskLedger("Check battery and activate focus profile")
        ledger.setSubtasks(listOf("Read battery status" to "78 percent", "Activate focus profile" to "Enabled"))
        ledger.updateSubtask(1, SubtaskStatus.DONE)
        ledger.recordNumericFact("battery_percent", "78")
        ledger.recordNumericFact("free_storage_mb", "4096")
        ledger.recordStep("device_status", ExecutionPath.DIRECT_INTERNAL, "Battery 78%", true, 4L)

        val block = ledger.renderContextBlock()
        assertTrue(block.contains("battery_percent = 78"))
        assertTrue(block.contains("free_storage_mb = 4096"))
        assertTrue(block.contains("[DONE] #1 Read battery status"))
        assertEquals(1, ledger.stepsSnapshot().size)
    }

    @Test fun plannerDecomposesMultiStepArabicAndEnglishGoals() {
        val tools = listOf("notifications_recent", "flashlight", "tap", "get_screen")
        val plan = PlannerAgent.buildPlan("لخص الإشعارات ثم شغل الكشاف", tools)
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
