package com.lamsa.agent.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The offline fail-fast (WP-2) decision logic: local endpoints never block; cloud ones need a validated network. */
class ModelBackendOfflineTest {

    @Test
    fun localAndLanEndpointsNeedNoInternet() {
        assertTrue(isLocalModelEndpoint("http://127.0.0.1:8080/v1"))
        assertTrue(isLocalModelEndpoint("http://localhost:1234"))
        assertTrue(isLocalModelEndpoint("http://10.0.0.5:8000/v1"))
        assertTrue(isLocalModelEndpoint("http://192.168.1.20:1234/v1"))
        assertTrue(isLocalModelEndpoint("http://172.16.3.9:8080"))
    }

    @Test
    fun cloudEndpointsNeedInternet() {
        assertFalse(isLocalModelEndpoint("https://api.openai.com/v1"))
        assertFalse(isLocalModelEndpoint("https://openrouter.ai/api/v1"))
        assertFalse(isLocalModelEndpoint("https://api.anthropic.com"))
        assertFalse(isLocalModelEndpoint("not a url"))
    }

    @Test
    fun offlineBlocksOnlyCloudRuns() {
        assertTrue(runBlockedOffline(requiresInternet = true, networkValidated = false))
        assertFalse(runBlockedOffline(requiresInternet = true, networkValidated = true))
        assertFalse(runBlockedOffline(requiresInternet = false, networkValidated = false))
    }
}
