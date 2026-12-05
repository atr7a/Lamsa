package com.lamsa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionDecisionRouterTest {
    private val tools = listOf(
        "lan_http_request", "lan_ping", "wifi_scan_channels",
        "clipboard_read", "clipboard_write", "clipboard_history",
        "list_dir", "search_files", "flashlight", "set_volume",
        "open_app", "open_uri", "get_screen", "tap",
    )

    @Test fun routesRouterAndWifiTasksToDirectInternalTools() {
        val router = ExecutionDecisionRouter.route("افحص إعدادات الراوتر 192.168.1.1", tools)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, router.path)
        assertTrue("lan_http_request" in router.selectedTools)

        val wifi = ExecutionDecisionRouter.route("Find the best Wi-Fi channel", tools)
        assertEquals(ExecutionPath.DIRECT_INTERNAL, wifi.path)
        assertTrue("wifi_scan_channels" in wifi.selectedTools)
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
