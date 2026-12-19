package com.lamsa.agent.mcp

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class McpRegistryRevocationTest {
    private fun server() = McpServer(
        id = "removed-server",
        name = "test",
        url = "https://example.com/mcp",
    )

    @Test
    fun forgetRevokesTheIdAndPreventsStaleRunsFromRecreatingAClient() {
        var created = 0
        val registry = McpRegistry(clientFor = { s ->
            created++
            McpClient(OkHttpClient(), s.url)
        })
        val original = kotlinx.coroutines.runBlocking { registry.client(server()) }

        assertSame(original, registry.forget("removed-server"))
        assertTrue(registry.isForgotten("removed-server"))

        try {
            kotlinx.coroutines.runBlocking { registry.client(server()) }
            throw AssertionError("a removed connector must not recreate its client")
        } catch (expected: McpException) {
            assertTrue(expected.message!!.contains("removed"))
        }
        assertEquals("only the original client may be created", 1, created)
    }

    @Test
    fun invalidateDropsCredentialsClientWithoutRevokingTheConnector() {
        var created = 0
        val registry = McpRegistry(clientFor = { s ->
            created++
            McpClient(OkHttpClient(), s.url)
        })
        val original = kotlinx.coroutines.runBlocking { registry.client(server()) }

        assertSame(original, registry.invalidate("removed-server"))
        assertTrue(!registry.isForgotten("removed-server"))

        val replacement = kotlinx.coroutines.runBlocking { registry.client(server()) }
        assertNotSame(original, replacement)
        assertEquals(2, created)
    }
}
