package com.lamsa.agent.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun compareSemverHandlesPrefixesAndSegments() {
        assertTrue(UpdateChecker.compareSemver("v0.2.9", "0.2.8") > 0)
        assertTrue(UpdateChecker.compareSemver("v1.0.0", "0.9.9") > 0)
        assertTrue(UpdateChecker.compareSemver("0.3", "0.2.8") > 0)
        assertEquals(0, UpdateChecker.compareSemver("v0.2.8", "0.2.8"))
        assertEquals(0, UpdateChecker.compareSemver("v0.2.8-rc1", "0.2.8"))
        assertTrue(UpdateChecker.compareSemver("v0.2.7", "0.2.8") < 0)
    }

    @Test
    fun parseUpdateIfNewerReturnsInfoForNewerStableRelease() {
        val json = """
            {"tag_name":"v0.3.0","body":"Added auto-update checker","draft":false,"prerelease":false,"html_url":"https://github.com/atr7a/Lamsa/releases/tag/v0.3.0"}
        """.trimIndent()
        val info = UpdateChecker.parseUpdateIfNewer(json, "0.2.8")
        assertNotNull(info)
        assertEquals("v0.3.0", info?.tagName)
        assertEquals("Added auto-update checker", info?.releaseNotes)
        assertEquals(UpdateChecker.LATEST_APK_URL, info?.downloadUrl)
    }

    @Test
    fun parseUpdateIfNewerIgnoresOlderOrPrerelease() {
        val older = """{"tag_name":"v0.2.8","body":"Same","draft":false,"prerelease":false}"""
        val pre = """{"tag_name":"v0.9.0","body":"Beta","draft":false,"prerelease":true}"""
        assertNull(UpdateChecker.parseUpdateIfNewer(older, "0.2.8"))
        assertNull(UpdateChecker.parseUpdateIfNewer(pre, "0.2.8"))
        assertNull(UpdateChecker.parseUpdateIfNewer("not json", "0.2.8"))
    }
}
