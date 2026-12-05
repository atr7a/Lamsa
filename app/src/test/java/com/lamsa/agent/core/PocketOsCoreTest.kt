package com.lamsa.agent.core

import com.lamsa.agent.integrations.McpConfigLoader
import com.lamsa.agent.workspace.PosixWorkspaceManager
import com.lamsa.agent.workspace.SafGitSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PocketOsCoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun loopGuardRespectsFlowAskModesAndSecurityGates() {
        val guard = PocketOsLoopGuard(mode = AgentExecutionMode.FLOW)

        // Normal write allowed in FLOW mode
        val flowWrite = guard.evaluateNextStep(LoopStepRequest("edit_file", "a.kt", isWriteOrMutation = true))
        assertTrue(flowWrite.allowed)
        assertFalse(flowWrite.requiresUserConfirmation)

        // Sensitive financial/security action ALWAYS requires confirmation even in FLOW mode
        val sensitive = guard.evaluateNextStep(LoopStepRequest("pay_order", "{}", isSensitiveSecurityOrFinancial = true))
        assertFalse(sensitive.allowed)
        assertTrue(sensitive.requiresUserConfirmation)

        // ASK mode requires approval before write tools
        guard.mode = AgentExecutionMode.ASK
        val askWrite = guard.evaluateNextStep(LoopStepRequest("edit_file", "b.kt", isWriteOrMutation = true))
        assertFalse(askWrite.allowed)
        assertTrue(askWrite.requiresUserConfirmation)
    }

    @Test fun posixWorkspaceHonorsLamsaIgnoreBuildsRepoMapAndRewinds() {
        val root = temp.newFolder("ws")
        File(root, ".lamsaignore").writeText("*.log\nsecrets/\n")
        File(root, "debug.log").writeText("ignore me")
        File(root, "secrets").apply { mkdirs() }.let { File(it, "key.txt").writeText("hidden") }
        val src = File(root, "App.kt").apply { writeText("class LamsaPocketOs {\n  fun boot() {}\n}\n") }

        val mgr = PosixWorkspaceManager(root)
        val tracked = mgr.listTrackedFiles().map { it.name }
        assertTrue(tracked.contains("App.kt"))
        assertFalse(tracked.contains("debug.log"))
        assertFalse(tracked.contains("key.txt"))

        val repoMap = mgr.buildRepoMap()
        assertEquals(1, repoMap.size)
        assertTrue(repoMap.first().symbols.contains("LamsaPocketOs"))
        assertTrue(repoMap.first().symbols.contains("boot"))

        // Shadow checkpoint & instant rewind
        assertTrue(mgr.createShadowCheckpoint("cp1") >= 1)
        src.writeText("BROKEN CODE")
        assertTrue(mgr.rewindToCheckpoint("cp1"))
        assertTrue(src.readText().contains("LamsaPocketOs"))
    }

    @Test fun safGitSyncComputesDeterministicDeltas() {
        val root = temp.newFolder("sync")
        val f1 = File(root, "a.kt").apply { writeText("v1") }
        val f2 = File(root, "b.kt").apply { writeText("v1") }
        val mgr = PosixWorkspaceManager(root)

        val before = SafGitSync.computeManifest(mgr, root)
        f1.writeText("v2")
        f2.delete()
        File(root, "c.kt").writeText("new")
        val after = SafGitSync.computeManifest(mgr, root)

        val delta = SafGitSync.diffManifests(before, after)
        assertEquals(listOf("c.kt"), delta.added)
        assertEquals(listOf("a.kt"), delta.modified)
        assertEquals(listOf("b.kt"), delta.deleted)
    }

    @Test fun mcpConfigLoaderParsesStandardServers() {
        val json = """
            {
              "mcpServers": {
                "github": { "url": "https://api.githubcopilot.com/mcp/" },
                "playwright": { "command": "npx", "args": ["-y", "@playwright/mcp@latest"] },
                "supabase": { "url": "https://mcp.supabase.com/sse" },
                "filesystem": { "command": "npx", "args": ["-y", "@modelcontextprotocol/server-filesystem", "/workspace"], "disabled": true }
              }
            }
        """.trimIndent()
        val servers = McpConfigLoader.parseMcpJson(json)
        assertEquals(4, servers.size)
        assertEquals("http", servers.first { it.name == "github" }.transport)
        assertEquals("sse", servers.first { it.name == "supabase" }.transport)
        assertEquals("stdio", servers.first { it.name == "playwright" }.transport)
        assertFalse(servers.first { it.name == "filesystem" }.enabled)
    }
}
