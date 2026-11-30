package com.phoneuse.coding

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SandboxPolicyTest {
    @get:Rule val tmp = TemporaryFolder()
    private val terminal = SandboxTerminal()

    @Test fun anythingBeyondOnePlainReadCommandAsks() {
        val dir = tmp.newFolder("p")
        listOf(
            "ls\nrm victim", "echo hi & rm victim", "ls; rm victim", "cat < victim", "echo \$(rm victim)",
            "find . -delete", "python3 x.py", "./gradlew build", "cat /etc/hosts", "cat ../secret",
            "grep -f/etc/hosts x", "git -C . push", "git checkout .", "git diff --output=x", "git branch -D main",
        ).forEach { assertTrue(it, terminal.evaluateCommand(it, dir) !is SandboxTerminal.PolicyCheck.Allowed) }
        listOf("ls -la", "pwd", "git status --short", "git log --oneline -n 5", "cat src/Main.kt")
            .forEach { assertTrue(it, terminal.evaluateCommand(it, dir) is SandboxTerminal.PolicyCheck.Allowed) }
    }

    @Test fun largeOutputDoesNotStallTheCommand() {
        val dir = tmp.newFolder("big")
        java.io.File(dir, "big.txt").writeText("x".repeat(500_000))
        val result = terminal.execute(dir, "cat big.txt", timeoutSeconds = 10)
        assertTrue(!result.timedOut && result.exitCode == 0 && "truncated" in result.output)
    }

    @Test fun commitMessageCannotRunCommands() {
        val dir = tmp.newFolder("g")
        val git = GitEngine(terminal, com.phoneuse.security.NetworkAllowlist())
        git.initRepo(dir)
        java.io.File(dir, "a.txt").writeText("a")
        git.commit(dir, "msg \$(touch pwned) `touch pwned2` it's")
        assertTrue(!java.io.File(dir, "pwned").exists() && !java.io.File(dir, "pwned2").exists())
    }
}
