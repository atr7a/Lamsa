package com.lamsa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionDecisionRouterTest {
    private val tools = listOf(
        "clipboard_read", "clipboard_write", "clipboard_history",
        "list_dir", "search_files", "flashlight", "set_volume",
        "open_app", "open_uri", "get_screen", "tap",
    )

    @Test fun routesWifiSettingsToAndroidSettingsWithoutScanner() {
        val wifi = ExecutionDecisionRouter.route("افتح إعدادات Wi-Fi", tools)
        assertEquals(ExecutionPath.HYBRID_INTENT_PLUS_TAP, wifi.path)
        assertTrue("open_uri" in wifi.selectedTools)
        assertTrue(wifi.selectedTools.none { it in setOf("lan_http_request", "lan_ping", "wifi_scan_channels") })

        val routerRequest = ExecutionDecisionRouter.route("افحص إعدادات الراوتر 192.168.1.1", tools)
        assertTrue(routerRequest.selectedTools.none { it in setOf("lan_http_request", "lan_ping", "wifi_scan_channels") })
    }

    @Test fun routesHardwareControlsToDirectInternalAndAppsToHybridOrGui() {
        val torch = ExecutionDecisionRouter.route("شغل الكشاف", tools)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, torch.path)
        assertTrue("flashlight" in torch.selectedTools)

        val game = ExecutionDecisionRouter.route("Play the next puzzle level", tools)
        assertEquals(ExecutionPath.GUI_VISION, game.path)
        assertTrue("get_screen" in game.selectedTools)
    }
}
