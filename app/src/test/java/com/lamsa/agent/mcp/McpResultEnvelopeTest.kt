package com.lamsa.agent.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException

class McpResultEnvelopeTest {

    private fun fakeClock(vararg ticks: Long): () -> Long {
        var i = 0
        return { ticks[minOf(i++, ticks.lastIndex)] }
    }

    @Test fun successEnvelopeReportsStatusTextDurationAndAttempts() = runTest {
        val env = McpRetryPolicy.executeWithEnvelope(
            readOnly = true,
            nowMs = fakeClock(100L, 145L),
        ) {
            McpCallResult(text = "ok-payload", isError = false)
        }
        assertEquals(McpResultStatus.SUCCESS, env.status)
        assertEquals("success", env.status.wireName)
        assertTrue(env.isSuccess)
        assertFalse(env.isError)
        assertEquals("ok-payload", env.text)
        assertEquals(45L, env.durationMs)
        assertEquals(1, env.attempts)
    }

    @Test fun readOnlyCallRetriesOnceOnTransientNetworkFailureAndSucceeds() = runTest {
        var calls = 0
        val env = McpRetryPolicy.executeWithEnvelope(
            readOnly = true,
            nowMs = fakeClock(10L, 60L),
        ) {
            calls++
            if (calls == 1) throw IOException("connection reset")
            McpCallResult(text = "recovered", isError = false)
        }
        assertEquals(McpResultStatus.SUCCESS, env.status)
        assertEquals("recovered", env.text)
        assertEquals(2, calls)
        assertEquals(2, env.attempts)
        assertEquals(50L, env.durationMs)
    }

    @Test fun readOnlyCallStopsAfterSingleRetryOnRepeatedNetworkFailure() = runTest {
        var calls = 0
        val env = McpRetryPolicy.executeWithEnvelope(
            readOnly = true,
            nowMs = fakeClock(0L, 120L),
        ) {
            calls++
            throw IOException("still offline")
        }
        assertEquals(McpResultStatus.FAILED, env.status)
        assertEquals("failed", env.status.wireName)
        assertEquals(2, calls)
        assertEquals(2, env.attempts)
        assertEquals("still offline", env.errorMessage)
    }

    @Test fun mutatingCallDoesNotRetryOnNetworkFailure() = runTest {
        var calls = 0
        val env = McpRetryPolicy.executeWithEnvelope(
            readOnly = false,
            nowMs = fakeClock(20L, 50L),
        ) {
            calls++
            throw IOException("dropped after send")
        }
        assertEquals(McpResultStatus.FAILED, env.status)
        assertEquals(1, calls)
        assertEquals(1, env.attempts)
        assertEquals(30L, env.durationMs)
    }

    @Test fun timeoutPermissionDeniedAndCancelledMapToExplicitStatusesWithoutRetry() = runTest {
        var timeoutCalls = 0
        val timeout = McpRetryPolicy.executeWithEnvelope(readOnly = false) {
            timeoutCalls++
            throw InterruptedIOException("read timed out")
        }
        assertEquals(McpResultStatus.TIMEOUT, timeout.status)
        assertEquals("timeout", timeout.status.wireName)
        assertEquals(1, timeoutCalls)

        var authCalls = 0
        val denied = McpRetryPolicy.executeWithEnvelope(readOnly = true) {
            authCalls++
            throw McpException("Bearer secret_token_12345 denied", status = 403)
        }
        assertEquals(McpResultStatus.PERMISSION_DENIED, denied.status)
        assertEquals("permission_denied", denied.status.wireName)
        assertEquals(403, denied.httpStatus)
        assertEquals(1, authCalls)
        assertFalse(denied.errorMessage.orEmpty().contains("secret_token_12345"))

        var cancelCalls = 0
        val cancelled = McpRetryPolicy.executeWithEnvelope(readOnly = true) {
            cancelCalls++
            throw CancellationException("stopped by user")
        }
        assertEquals(McpResultStatus.CANCELLED, cancelled.status)
        assertEquals("cancelled", cancelled.status.wireName)
        assertEquals(1, cancelCalls)
    }

    @Test fun errorSanitizerRedactsTokensAndCredentials() {
        val raw = "Failed auth Bearer eyJhbGciOiJIUzI1NiJ9.abc?token=topsecret123 key=abc ghp_1234567890abcdef"
        val clean = McpErrorSanitizer.sanitize(raw)
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(clean.contains("topsecret123"))
        assertFalse(clean.contains("ghp_1234567890abcdef"))
        assertTrue(clean.contains("<redacted>"))
    }

    @Test fun canonicalConfigLoaderParsesHttpSseStdioAndDisabled() {
        val raw = """
            {
              "mcpServers": {
                "remote": { "url": "https://example.com/mcp" },
                "stream": { "url": "https://example.com/sse" },
                "local": { "command": "npx", "args": ["-y", "demo-mcp"], "env": { "MODE": "test" } },
                "off": { "command": "old-mcp", "disabled": true }
              }
            }
        """.trimIndent()
        val parsed = McpConfigLoader.parseMcpJson(raw)
        assertEquals(listOf("local", "off", "remote", "stream"), parsed.map { it.name })
        assertEquals("http", parsed.first { it.name == "remote" }.transport)
        assertEquals("sse", parsed.first { it.name == "stream" }.transport)
        assertTrue(parsed.first { it.name == "local" }.isLocalStdio)
        assertEquals(mapOf("MODE" to "test"), parsed.first { it.name == "local" }.env)
        assertFalse(parsed.first { it.name == "off" }.enabled)
    }
}
