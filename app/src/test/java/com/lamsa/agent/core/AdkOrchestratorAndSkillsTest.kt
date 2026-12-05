package com.lamsa.agent.core

import com.lamsa.agent.integrations.McpClient
import com.lamsa.agent.skills.SkillLoader
import com.lamsa.agent.tools.CodingTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AdkOrchestratorAndSkillsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun orchestratorDelegatesAndAppliesResilienceHooks() {
        val orchestrator = AdkOrchestrator(maxContextChars = 200)
        assertEquals("lamsa_planner", orchestrator.routeSubAgent("خطط لمشروع أندرويد").name)
        assertEquals("lamsa_critic", orchestrator.routeSubAgent("verify build output").name)
        assertEquals("lamsa_executor", orchestrator.routeSubAgent("run file search").name)

        // Doom-loop hook via beforeToolCall
        assertFalse(orchestrator.beforeToolCall("lamsa_executor", "app_list", "{}").blocked)
        assertFalse(orchestrator.beforeToolCall("lamsa_executor", "app_list", "{}").blocked)
        assertTrue(orchestrator.beforeToolCall("lamsa_executor", "app_list", "{}").blocked)

        // Runtime 429 fallback via onModelError
        val backup = orchestrator.onModelError("lamsa_executor", "nvidia/nemotron-3.5-super-vl:free", 429)
        assertEquals("google/gemma-4-31b-it:free", backup)

        // Context compaction hook
        val huge = (1..50).joinToString("\n") { "Screen node line $it with extra metadata" }
        val compacted = orchestrator.compactContextIfNeeded("lamsa_executor", huge)
        assertTrue(compacted.contains("compacted:"))
    }

    @Test fun codingToolsReadEditSearchAndPreventTraversal() {
        val root = temp.newFolder("workspace")
        File(root, "Main.kt").writeText("fun main() { println(\"old\") }")
        val tools = CodingTools(root)

        assertTrue(tools.listFiles().contains("Main.kt"))
        assertTrue(tools.readFile("Main.kt").contains("old"))
        val diff = tools.editFile("Main.kt", "old", "lamsa")
        assertTrue(diff.contains("UPDATED Main.kt"))
        assertTrue(tools.searchCode("lamsa").any { it.startsWith("Main.kt:1:") })

        var blocked = false
        try {
            tools.readFile("../outside.txt")
        } catch (_: IllegalArgumentException) {
            blocked = true
        }
        assertTrue(blocked)
    }

    @Test fun skillLoaderParsesAndMatchesDynamicSkillMarkdown() {
        val skillsDir = temp.newFolder("skills")
        val researchDir = File(skillsDir, "deep-web-research").apply { mkdirs() }
        File(researchDir, "SKILL.md").writeText(
            """
            ---
            name: deep-web-research
            description: Multi-step verified web research skill
            triggers: research, ابحث بعمق, مقارنة
            ---
            # Instructions
            1. Gather primary sources.
            2. Cross-verify dates and specs.
            """.trimIndent(),
        )
        val loader = SkillLoader(skillsDir)
        val matched = loader.matchForPrompt("ابحث بعمق عن أفضل معالجات الهواتف")
        assertEquals(1, matched.size)
        assertEquals("deep-web-research", matched.first().name)
        assertTrue(matched.first().instructions.contains("Gather primary sources"))
    }

    @Test fun mcpClientListsAndCallsToolsOverJsonRpc() {
        val client = McpClient { req ->
            if (req.contains("tools/list")) {
                """{"jsonrpc":"2.0","id":1,"result":{"tools":[{"name":"observe","description":"Read UI tree"}]}}"""
            } else {
                """{"jsonrpc":"2.0","id":2,"result":{"isError":false,"content":[{"type":"text","text":"OK: observed"}]}}"""
            }
        }
        val tools = client.listTools()
        assertEquals(1, tools.size)
        assertEquals("observe", tools.first().name)

        val result = client.callTool("observe", mapOf("depth" to 3))
        assertFalse(result.isError)
        assertEquals("OK: observed", result.contentText)
    }
}
