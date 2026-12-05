package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAndContextToolTest {
    private val fakeCtx = object : ToolContext {
        override val screen = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?) = ToolResult(head, null, null, null)
    }

    @Test fun readsDeviceStatusAndControlsBrightness() = runTest {
        var brightness = 50
        val bridge = object : DeviceControlBridge {
            override fun snapshot() = DeviceContextSnapshot(88, true, 12000, 64000, brightness, false, listOf("com.lamsa.mobile" to 42L))
            override fun setBrightness(percent: Int): Result<String> { brightness = percent; return Result.success("Brightness $percent%") }
            override fun setDnd(enabled: Boolean) = Result.success("DND $enabled")
            override fun setFlashlight(on: Boolean) = Result.success("Flashlight $on")
            override fun setVolume(stream: String, percent: Int) = Result.success("$stream $percent%")
        }
        val tool = DeviceAndContextTool(bridge)
        val set = tool.run("device_context_control", buildJsonObject {
            put("action", "brightness")
            put("percent", 80)
        }, fakeCtx)
        assertTrue(set.output.contains("80%"))

        val status = tool.run("device_context_control", buildJsonObject { put("action", "status") }, fakeCtx)
        assertTrue(status.output.contains("Battery: 88%"))
        assertTrue(status.output.contains("Brightness: 80%"))
    }
}
