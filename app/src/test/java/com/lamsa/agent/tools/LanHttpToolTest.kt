package com.lamsa.agent.tools

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanHttpToolTest {
    @Test fun privateLanHostValidationAllowsLocalAndBlocksPublic() {
        assertTrue(LanHttpTool.isPrivateLanHost("192.168.1.1"))
        assertTrue(LanHttpTool.isPrivateLanHost("192.168.0.102"))
        assertTrue(LanHttpTool.isPrivateLanHost("10.0.0.42"))
        assertTrue(LanHttpTool.isPrivateLanHost("10.0.0.1"))
        assertTrue(LanHttpTool.isPrivateLanHost("127.0.0.1"))
        assertTrue(LanHttpTool.isPrivateLanHost("localhost"))
        assertFalse(LanHttpTool.isPrivateLanHost("8.8.8.8"))
    }

    @Test fun parsesHtmlTablesAndFormFieldsFromRouterPage() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .setBody(
                    """
                    <html><head><title>Router Status</title></head><body>
                    <table><tr><th>Device</th><th>IP</th></tr><tr><td>Phone</td><td>192.168.1.25</td></tr></table>
                    <form><input name="ssid" value="HomeWiFi"/><input name="channel" value="6"/></form>
                    </body></html>
                    """.trimIndent(),
                ),
        )
        server.start()
        try {
            val tool = LanHttpTool()
            val out = tool.execute(server.url("/status.html").toString())
            assertTrue(out, out.contains("HTTP 200"))
            assertTrue(out, out.contains("Router Status"))
            assertTrue(out, out.contains("192.168.1.25"))
            assertTrue(out, out.contains("ssid"))
            assertTrue(out, out.contains("channel"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun followsPrivateRedirectAndReportsFinalUrl() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/final"))
        server.enqueue(MockResponse().addHeader("Content-Type", "text/plain").setBody("router-ok"))
        server.start()
        try {
            val out = LanHttpTool().execute(server.url("/start").toString())
            assertTrue(out, out.contains("HTTP 200"))
            assertTrue(out, out.contains("router-ok"))
            assertTrue(out, out.contains("/final"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun blocksRedirectFromPrivateLanToPublicHost() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "http://8.8.8.8/private-data"))
        server.start()
        try {
            val out = LanHttpTool().execute(server.url("/start").toString())
            assertTrue(out, out.contains("BLOCKED: LAN redirect target"))
        } finally {
            server.shutdown()
        }
    }

    @Test fun blocksRequestWhenDisabledInSettings() = runTest {
        val tool = LanHttpTool(enabledProvider = { false })
        val res = tool.run("lan_http_request", kotlinx.serialization.json.buildJsonObject {}, object : com.lamsa.agent.core.ToolContext {
            override val screen = null
            override suspend fun settled(head: String, afterTool: String?, launched: String?) = com.lamsa.agent.core.ToolResult(head, null, null, null)
        })
        assertTrue(res.output.startsWith("BLOCKED:"))
    }
}
