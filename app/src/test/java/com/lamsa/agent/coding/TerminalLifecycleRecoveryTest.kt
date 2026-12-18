package com.lamsa.agent.coding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TerminalLifecycleRecoveryTest {

    @Test
    fun `interrupted running sessions transition to stopped without auto replay`() {
        val root = Files.createTempDirectory("lamsa_t5_recovery_").toFile()
        try {
            var clock = 1000L
            val store = RuntimeStateStore.forRuntime(root) { clock }
            val opened = store.openSession(
                tool = "python3",
                logPath = "/tmp/terminal_project_abc.log",
                scope = TerminalSessionScope.PROJECT,
                initialCommand = "python3 train.py",
            )
            clock = 5000L

            assertTrue(store.unrecoveredSessions().any { it.id == opened.id })

            val stopped = store.markInterruptedAsStopped()
            assertEquals(1, stopped.size)
            assertEquals(opened.id, stopped.first().id)
            assertEquals(TerminalLifecycleStatus.STOPPED, stopped.first().status)
            assertEquals(RuntimeSessionRecord.STOPPED_RECOVERY_LABEL, stopped.first().recoveryLabel)
            assertTrue(stopped.first().needsRecovery)
            assertEquals(5000L, stopped.first().endedAt)
            // Calling again is idempotent and does not re-emit already stopped sessions.
            assertTrue(store.markInterruptedAsStopped().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `legacy runtime_sessions json without new fields loads safely`() {
        val root = Files.createTempDirectory("lamsa_t5_legacy_").toFile()
        try {
            val store = RuntimeStateStore.forRuntime(root)
            store.sessionsFile.writeText(
                """[{"id":"rs-old","tool":"sh","startedAt":100,"logPath":"/tmp/old.log"}]""",
                Charsets.UTF_8,
            )
            val sessions = store.sessions()
            assertEquals(1, sessions.size)
            assertEquals(TerminalSessionScope.USER, sessions.first().scope)
            assertEquals(TerminalLifecycleStatus.RUNNING, sessions.first().status)
            assertTrue(sessions.first().needsRecovery)
            assertEquals(RuntimeSessionRecord.STOPPED_RECOVERY_LABEL, sessions.first().recoveryLabel)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `session scopes isolate history and log filenames while honoring honest non-PTY flag`() {
        val workDir = Files.createTempDirectory("lamsa_t5_work_").toFile()
        val logDir = Files.createTempDirectory("lamsa_t5_logs_").toFile()
        val storeRoot = Files.createTempDirectory("lamsa_t5_store_").toFile()
        try {
            val store = RuntimeStateStore.forRuntime(storeRoot)
            val userSession = LiveTerminalSession(scope = TerminalSessionScope.USER, stateStore = store, logDir = logDir)
            val agentSession = LiveTerminalSession(scope = TerminalSessionScope.AGENT, stateStore = store, logDir = logDir)

            assertFalse(userSession.isFullPty)
            assertFalse(agentSession.isFullPty)

            val userState = userSession.runCommand(workDir, listOf("echo", "user-ok"))
            val agentState = agentSession.runCommand(workDir, listOf("echo", "agent-ok"))

            assertEquals(TerminalRunStatus.DONE, userState.status)
            assertEquals(TerminalRunStatus.DONE, agentState.status)
            assertNotEquals(userState.logPath, agentState.logPath)
            assertTrue(userState.logPath.contains("terminal_user_"))
            assertTrue(agentState.logPath.contains("terminal_agent_"))
            assertEquals(listOf("echo user-ok"), userState.commandHistory)
            assertEquals(listOf("echo agent-ok"), agentState.commandHistory)
        } finally {
            workDir.deleteRecursively()
            logDir.deleteRecursively()
            storeRoot.deleteRecursively()
        }
    }

    @Test
    fun `stripSensitiveEnv removes tokens keys and secrets`() {
        val env = mutableMapOf(
            "PATH" to "/usr/bin",
            "OPENAI_API_KEY" to "sk-secret",
            "GITHUB_TOKEN" to "ghp_secret",
            "DB_PASSWORD" to "pw",
            "HOME" to "/tmp/home",
        )
        LiveTerminalSession.stripSensitiveEnv(env)
        assertTrue(env.containsKey("PATH"))
        assertTrue(env.containsKey("HOME"))
        assertFalse(env.containsKey("OPENAI_API_KEY"))
        assertFalse(env.containsKey("GITHUB_TOKEN"))
        assertFalse(env.containsKey("DB_PASSWORD"))
    }
}
