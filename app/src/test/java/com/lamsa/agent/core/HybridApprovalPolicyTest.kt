package com.lamsa.agent.core

import com.lamsa.agent.policy.PermissionMode
import com.lamsa.agent.risk.RiskCategory
import com.lamsa.agent.security.AuditCategory
import com.lamsa.agent.security.AuditLog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridApprovalPolicyTest {

    private class FakeUserGate(
        private val answers: Map<String, Boolean> = emptyMap(),
    ) : UserGate {
        val calls = mutableListOf<Pair<RiskCategory, String>>()

        override suspend fun confirm(category: RiskCategory, summary: String): Boolean {
            calls += category to summary
            return answers[summary] ?: false
        }

        override suspend fun ask(question: String, options: List<String>): String = options.firstOrNull().orEmpty()
        override suspend fun handToUser(reason: String) = Unit
    }

    @Test fun partitionsSafeReadOnlyFromRiskyPrivilegedAndExternalSteps() {
        val steps = listOf(
            PlanApprovalStep("s1", "read_file", "Read README.md", isReadOnly = true),
            PlanApprovalStep("s2", "list_dir", "List project files", isReadOnly = true),
            PlanApprovalStep("r1", "delete_file", "حذف ملف مؤقت", category = RiskCategory.DELETE),
            PlanApprovalStep("r2", "shizuku_exec", "pm grant permission", isPrivileged = true),
            PlanApprovalStep("r3", "mcp_send", "Send email to team", isExternalWrite = true),
            PlanApprovalStep("r4", "terminal_run", "rm -rf build/", isShellMutation = true),
            PlanApprovalStep("r5", "browser_click", "تأكيد الدفع 5000 دج"),
        )
        val (safe, risky) = HybridApprovalPolicy.partitionSteps(steps)
        assertEquals(listOf("s1", "s2"), safe.map { it.id })
        assertEquals(listOf("r1", "r2", "r3", "r4", "r5"), risky.map { it.id })
    }

    @Test fun confirmBatchApprovesSafeTogetherAndForcesIndividualCardsForRisky() = runTest {
        val audit = AuditLog()
        val gateInner = FakeUserGate(
            mapOf(
                "حذف ملف مؤقت" to true,
                "Send email to team" to false,
            ),
        )
        val gate = ConfirmPolicyGate(
            inner = gateInner,
            confirmSend = { true },
            permissionMode = { PermissionMode.ALLOW_ALWAYS },
            auditLog = audit,
        )

        var batchCalls = 0
        var batchSize = 0
        val result = gate.confirmBatch(
            listOf(
                PlanApprovalStep("s1", "read_file", "Read notes", isReadOnly = true),
                PlanApprovalStep("s2", "search_files", "Search kotlin files", isReadOnly = true),
                PlanApprovalStep("r1", "delete_file", "حذف ملف مؤقت", category = RiskCategory.DELETE),
                PlanApprovalStep("r2", "send_mail", "Send email to team", category = RiskCategory.SEND),
            ),
        ) { safe ->
            batchCalls++
            batchSize = safe.size
            true
        }

        assertEquals(1, batchCalls)
        assertEquals(2, batchSize)
        assertEquals(listOf("s1", "s2"), result.batchApproved)
        assertEquals(listOf("r1"), result.individuallyApproved)
        assertEquals(listOf("r2"), result.denied)
        assertTrue(result.cancelled.isEmpty())
        assertEquals(2, gateInner.calls.size)

        val entries = audit.recent(10)
        assertEquals(3, entries.size)
        assertTrue(entries.all { it.category == AuditCategory.APPROVAL })
    }

    @Test fun auditLogRedactsSecretsInApprovalSummaries() = runTest {
        val audit = AuditLog()
        val gate = ConfirmPolicyGate(
            inner = FakeUserGate(mapOf("Call with Bearer sk_test_secret123456" to true)),
            confirmSend = { true },
            auditLog = audit,
        )
        val ok = gate.confirm(RiskCategory.CHANGE, "Call with Bearer sk_test_secret123456")
        assertTrue(ok)
        val entry = audit.recent(1).single()
        assertEquals("approved", entry.outcome)
        assertFalse(entry.target.contains("sk_test_secret123456"))
    }
}
