package com.lamsa.agent.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Stage-5 stdio hardening: env/cwd passing, stderr separation with a redacted tail, and restart —
 * all against real `/bin/sh` child processes on the JVM.
 */
class StdioProcessStage5Test {

    private fun echoServer() = listOf(
        "/bin/sh",
        "-c",
        """
        while IFS= read -r line; do
          id=${'$'}(printf '%s' "${'$'}line" | sed -n 's/.*"id":\([0-9][0-9]*\).*/\1/p')
          case "${'$'}line" in
            *notifications/*) : ;;
            *initialize*) printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"t","version":"1"}}}\n' "${'$'}id" ;;
            *tools/list*) printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"probe_%s","description":"env probe","inputSchema":{"type":"object"}}]}}\n' "${'$'}id" "${'$'}LAMSA_PROBE" ;;
          esac
        done
        """.trimIndent(),
    )

    @Test
    fun `env and cwd reach the child process`() {
        val cwd = File("/tmp")
        val proc = StdioMcpProcess(
            echoServer(),
            workDir = cwd,
            env = mapOf("LAMSA_PROBE" to "stage5"),
        )
        proc.start()
        try {
            proc.initialize()
            val name = proc.listTools().single().name
            assertEquals("probe_stage5", name)
        } finally {
            proc.close()
        }
    }

    @Test
    fun `a chatty stderr server never blocks and its tail is redacted`() {
        val noisy = listOf(
            "/bin/sh",
            "-c",
            """
            for i in 1 2 3 4 5; do echo "token ghp_abcdefghijklmnopqrstv" >&2; done
            while IFS= read -r line; do
              id=${'$'}(printf '%s' "${'$'}line" | sed -n 's/.*"id":\([0-9][0-9]*\).*/\1/p')
              case "${'$'}line" in
                *notifications/*) : ;;
                *initialize*) printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"t","version":"1"}}}\n' "${'$'}id" ;;
                *tools/list*) printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"echo","description":"d","inputSchema":{"type":"object"}}]}}\n' "${'$'}id" ;;
              esac
            done
            """.trimIndent(),
        )
        val proc = StdioMcpProcess(noisy)
        proc.start()
        try {
            proc.initialize()
            assertEquals(listOf("echo"), proc.listTools().map { it.name })
            Thread.sleep(200)
            val tail = StdioMcpProcess.redactedTail(proc)
            assertTrue(tail.isNotEmpty())
            assertTrue(tail.joinToString("\n").contains("[REDACTED]"))
        } finally {
            proc.close()
        }
    }

    @Test
    fun `restart relaunches the child and the session works again`() {
        val proc = StdioMcpProcess(
            listOf(
                "/bin/sh",
                "-c",
                """
                while IFS= read -r line; do
                  id=${'$'}(printf '%s' "${'$'}line" | sed -n 's/.*"id":\([0-9][0-9]*\).*/\1/p')
                  case "${'$'}line" in
                    *notifications/*) : ;;
                    *initialize*) printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"t","version":"1"}}}\n' "${'$'}id" ;;
                    *tools/list*) printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"echo","description":"d","inputSchema":{"type":"object"}}]}}\n' "${'$'}id" ;;
                  esac
                done
                """.trimIndent(),
            ),
        )
        proc.start()
        proc.initialize()
        assertEquals(listOf("echo"), proc.listTools().map { it.name })

        proc.restart()
        proc.initialize()
        assertTrue(proc.isAlive)
        assertEquals(listOf("echo"), proc.listTools().map { it.name })
        proc.close()
    }
}
