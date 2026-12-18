package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LamsaShellPolicyTest {

    @Test
    fun `bottom navigation uses five traditional tabs without center orb`() {
        assertFalse(LamsaShellPolicy.HAS_CENTER_L_ORB)
        assertEquals(5, LamsaShellPolicy.bottomTabs.size)
        assertEquals(
            listOf("الرئيسية", "المحادثات", "المشاريع", "المهارات", "الإعدادات"),
            LamsaShellPolicy.bottomTabs.map { it.labelAr },
        )
        assertTrue(LamsaShellPolicy.MIN_TOUCH_TARGET_DP >= 48)
        assertTrue(LamsaShellPolicy.MIN_CONTRAST_RATIO >= 4.5)
    }

    @Test
    fun `capability gating hides unverified tools`() {
        val visible = LamsaShellPolicy.visibleCapabilities(
            listOf(
                CapabilityStatus("terminal", "الطرفية", "Terminal", isVerifiedLive = true),
                CapabilityStatus("fake_pty", "طرفية كاملة", "Full PTY", isVerifiedLive = false),
            ),
        )
        assertEquals(listOf("terminal"), visible.map { it.toolId })
    }

    @Test
    fun `stripToolCallLeakage removes raw terminal_run json from assistant prose`() {
        val raw = "سأفحص الملفات الآن.\nterminal_run {\"cmd\": \"ls -la\"}\nانتهى الفحص."
        val clean = LamsaShellPolicy.stripToolCallLeakage(raw)
        assertFalse(clean.contains("terminal_run"))
        assertTrue(clean.contains("سأفحص الملفات الآن."))
        assertTrue(clean.contains("انتهى الفحص."))
    }

    @Test
    fun `execution summary uses single source of truth driven by real exit codes`() {
        assertEquals(UnifiedCardStatus.SUCCEEDED, LamsaShellPolicy.resolveStepStatus(exitCode = 0))
        assertEquals(UnifiedCardStatus.FAILED, LamsaShellPolicy.resolveStepStatus(exitCode = 1))
        assertEquals(UnifiedCardStatus.RUNNING, LamsaShellPolicy.resolveStepStatus(exitCode = null))
        assertEquals(UnifiedCardStatus.CANCELLED, LamsaShellPolicy.resolveStepStatus(exitCode = 137, cancelled = true))

        val summary = LamsaShellPolicy.summarizeExecution(
            listOf(
                UnifiedExecutionStep("1", "build", UnifiedCardStatus.SUCCEEDED, exitCode = 0),
                UnifiedExecutionStep("2", "test", UnifiedCardStatus.FAILED, exitCode = 1),
            ),
        )
        assertEquals(UnifiedCardStatus.FAILED, summary.status)
        assertEquals(2, summary.completedCount)
        assertEquals(0, summary.activeCount)
        assertEquals(2, summary.totalCount)
    }
}
