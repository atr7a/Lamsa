package com.lamsa.agent.skills

import com.lamsa.agent.core.AgentEvent
import com.lamsa.agent.core.AgentLoop
import com.lamsa.agent.core.AgentPrompt
import com.lamsa.agent.core.Personalization
import com.lamsa.agent.core.ExecutionPath
import com.lamsa.agent.core.FakeDeviceController
import com.lamsa.agent.core.FakeUserGate
import com.lamsa.agent.core.SteeringQueue
import com.lamsa.agent.core.TaskLedger
import com.lamsa.agent.core.ToolExecutor
import com.lamsa.agent.model.InputItem
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelTurn
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.screen.ScreenSnapshot
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Scripts turns in order and records every (instructions, input) pair the loop sent. */
private class ScriptedModel(private val turns: MutableList<ModelTurn>) : ModelClient {
    var calls = 0
        private set
    val prompts = mutableListOf<String>()
    val inputs = mutableListOf<List<InputItem>>()

    override suspend fun next(
        instructions: String,
        input: List<InputItem>,
        tools: List<ToolSpec>,
        onTextDelta: (String) -> Unit,
    ): ModelTurn {
        calls++
        prompts += instructions
        inputs += input.toList()
        return turns.removeFirstOrNull() ?: turns.lastOrNull() ?: ModelTurn(null, emptyList(), null)
    }
}

/**
 * Directive §4.3/§13-B: a skill that is installed but cannot be invoked by the agent is not complete.
 * This proves the full loop on the real classes: real vault install layout → SkillLoader.mergedCatalog
 * (exactly as AgentRunner.wiring does) → AgentPrompt.build catalog → model picks the skill → runs its
 * instructed tool through ToolExecutor → TaskLedger records the verified step.
 */
class SkillAgentToolLoopTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun installVaultSkill(slug: String, name: String, description: String, body: String): File {
        val root = tmp.newFolder("app-root")
        val dir = File(GitHubSkillSourceRegistry.vaultDir(root), slug)
        dir.mkdirs()
        File(dir, "SKILL.md").writeText(
            """
            ---
            name: $name
            description: $description
            ---

            $body
            """.trimIndent(),
        )
        return root
    }

    private fun executor() = ToolExecutor(
        FakeDeviceController(listOf(ScreenSnapshot("com.lamsa.mobile", 1080, 2400, emptyList()))),
        FakeUserGate(),
    )

    @Test
    fun installedSkillReachesThePromptAndDrivesARealVerifiedToolLoop() = runTest {
        val root = installVaultSkill(
            slug = "task-planner",
            name = "task-planner",
            description = "Turns a multi-step user request into an ordered, checkable plan before doing anything.",
            body = "When the user gives a task with several steps: call update_plan with every step in order (pending), then confirm the plan in your reply.",
        )
        val skills = SkillLoader.mergedCatalog(listOf(File(root, "lamsa_skills"), GitHubSkillSourceRegistry.vaultDir(root)))
        assertEquals("the installed vault skill must be in the agent-facing catalog", 1, skills.size)

        val instructions = AgentPrompt.build(Personalization(), memoryOn = false, autoRemember = false, webSearch = false, skills = skills)
        assertTrue(AgentPrompt.skillCatalog(skills)!!.contains("task-planner"))

        val model = ScriptedModel(
            mutableListOf(
                ModelTurn(
                    null,
                    listOf(
                        InputItem.FunctionCall(
                            "c1",
                            "update_plan",
                            """{"steps":[{"text":"draft the outline","status":"in_progress"},{"text":"write the sections","status":"pending"}]}""",
                        ),
                    ),
                    null,
                ),
                ModelTurn("Per the task-planner skill: the plan is saved with 2 steps and I start with the outline.", emptyList(), null),
            ),
        )
        val ledger = TaskLedger("what is my device state")
        val events = AgentLoop(model, executor(), SteeringQueue(), instructions = instructions, taskLedger = ledger)
            .run(history = emptyList(), message = "what is my device state", observeFirst = false)
            .toList()

        assertEquals(2, model.calls)
        assertTrue(
            "the first prompt must carry the installed skill catalog",
            model.prompts[0].contains("task-planner"),
        )
        val finished = events.filterIsInstance<AgentEvent.Finished>().single()
        assertTrue(finished.summary.contains("task-planner"))
        val badges = events.filterIsInstance<AgentEvent.ToolBadge>().map { it.badge }
        assertTrue(
            "expected a succeeded update_plan badge, got: " +
                badges.joinToString("|") { b -> b.toolName + "=" + b.status + ":" + b.detail.take(80) },
            badges.any { it.toolName == "update_plan" && it.status == com.lamsa.agent.app.ToolBadgeStatus.SUCCEEDED },
        )
        val step = ledger.stepsSnapshot().single()
        assertEquals("update_plan", step.toolName)
        assertTrue(step.succeeded)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, step.path)
    }

    @Test
    fun skillLoopWithNoInstalledSkillsKeepsThePromptWithoutACatalog() = runTest {
        val model = ScriptedModel(mutableListOf(ModelTurn("done", emptyList(), null)))
        val instructions = AgentPrompt.build(
            Personalization(),
            memoryOn = false,
            autoRemember = false,
            webSearch = false,
            skills = SkillLoader.mergedCatalog(listOf(tmp.newFolder("empty-root"))),
        )
        val events = AgentLoop(model, executor(), SteeringQueue(), instructions = instructions)
            .run(history = emptyList(), message = "hello", observeFirst = false)
            .toList()

        assertEquals(1, model.calls)
        assertTrue(!model.prompts[0].contains("Installed skills"))
        assertTrue(events.filterIsInstance<AgentEvent.Finished>().single().summary == "done")
    }
}
