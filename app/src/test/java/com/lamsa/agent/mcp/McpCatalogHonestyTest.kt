package com.lamsa.agent.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stage-5 honesty rules for the catalog: verified-only offering, legacy SSE refused, honest tags. */
class McpCatalogHonestyTest {

    private fun entry(
        transport: McpTransportKind = McpTransportKind.REMOTE_STREAMABLE_HTTP,
        verified: Boolean = false,
        url: String? = "https://example.com/mcp",
    ) = McpCatalogEntry(
        id = "t",
        name = "T",
        description = "d",
        endpointUrl = url,
        transport = transport,
        category = McpCatalogCategory.DOCS_RESEARCH,
        requiresAuth = false,
        autoEnabled = false,
        keywords = emptyList(),
        sampleTools = emptyList(),
        verifiedLive = verified,
    )

    @Test
    fun `legacy SSE transport is never connectable`() {
        assertFalse(entry(transport = McpTransportKind.REMOTE_HTTP_SSE).canConnectFromApp)
        assertTrue(entry(transport = McpTransportKind.REMOTE_STREAMABLE_HTTP).canConnectFromApp)
    }

    @Test
    fun `tested label is honest`() {
        assertEquals("مُختبر", entry(verified = true).testedLabel)
        assertEquals("غير مُختبر", entry(verified = false).testedLabel)
    }

    @Test
    fun `only verified connectable entries are offered to the model`() {
        val offered = MassiveMcpCatalog.offerableToModel()
        assertTrue(offered.all { it.verifiedLive && it.canConnectFromApp })
    }

    @Test
    fun `every catalog entry with an https endpoint is streamable http, not SSE`() {
        assertTrue(
            MassiveMcpCatalog.entries
                .filter { it.canConnectFromApp }
                .all { it.transport == McpTransportKind.REMOTE_STREAMABLE_HTTP },
        )
    }
}
