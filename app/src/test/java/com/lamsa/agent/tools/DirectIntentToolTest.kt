package com.lamsa.agent.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DirectIntentToolTest {
    @Test fun buildsSettingsDialSmsAndUrlIntents() {
        val wifi = DirectIntentTool.buildRequest("settings", "wifi")
        assertEquals("android.settings.WIFI_SETTINGS", wifi?.action)

        val dial = DirectIntentTool.buildRequest("dial", "+2135551234")
        assertEquals("tel:+2135551234", dial?.dataUri)

        val sms = DirectIntentTool.buildRequest("sms", "0555", "Hello")
        assertEquals("smsto:0555", sms?.dataUri)
        assertEquals("Hello", sms?.extras?.get("sms_body"))

        assertNotNull(DirectIntentTool.buildRequest("url", "https://lamsa.app"))
        assertNull(DirectIntentTool.buildRequest("url", "javascript:alert(1)"))
    }
}
