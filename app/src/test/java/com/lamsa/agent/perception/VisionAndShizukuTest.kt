package com.lamsa.agent.perception

import com.lamsa.agent.control.GameInputEngine
import com.lamsa.agent.control.HybridDeviceController
import com.lamsa.agent.control.ShizukuBackend
import com.lamsa.agent.control.ShizukuCommandExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionAndShizukuTest {
    @Test fun pixelGridAndRegionZoomMapAccurately() {
        val (px, py) = PixelGridOverlay.normalizedToPixel(500, 250, 1080, 2400)
        assertEquals(540, px)
        assertEquals(600, py)
        assertEquals("F3", PixelGridOverlay.gridCellLabel(500, 250))

        val crop = RegionZoomCropper.computeCrop(500, 500, 1000, 2000, zoomFactor = 2.0f)
        assertEquals(500, crop.width)
        assertEquals(1000, crop.height)
        val (fx, fy) = RegionZoomCropper.mapCropPointToFullScreen(crop, 500, 500)
        assertEquals(500, fx)
        assertEquals(1000, fy)
    }

    @Test fun visualDiffAndGameInputWork() {
        val a = ByteArray(100) { 10 }
        val b = ByteArray(100) { 10 }
        val c = ByteArray(100) { 90 }
        assertFalse(VisualDiffDetector.hasMeaningfulChange(a, b))
        assertTrue(VisualDiffDetector.hasMeaningfulChange(a, c))

        val burst = GameInputEngine.buildBurstTaps(100, 200, 4, 50L)
        assertEquals(4, burst.size)
        val swipe = GameInputEngine.buildSmoothSwipe(0, 0, 100, 200, 200L, 4)
        assertEquals(5, swipe.size)
        assertEquals(100, swipe.last().x)
    }

    @Test fun shizukuRequestsPermissionOnlyForAnAllowedExplicitCommand() {
        var requested = false
        val exec = object : ShizukuCommandExecutor {
            override fun isAvailable() = false
            override fun unavailableReason() = "permission missing"
            override fun requestPermissionIfNeeded(): Boolean { requested = true; return true }
            override fun exec(command: String) = Result.success("shizuku:$command")
        }
        val backend = ShizukuBackend(exec, enabledProvider = { true })
        val result = backend.runAllowedCommand("input tap 10 20")
        assertTrue(requested)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("permission request sent"))
    }

    @Test fun shizukuDoesNotRequestPermissionForBlockedCommand() {
        var requested = false
        val exec = object : ShizukuCommandExecutor {
            override fun isAvailable() = false
            override fun requestPermissionIfNeeded(): Boolean { requested = true; return true }
            override fun exec(command: String) = Result.success("shizuku:$command")
        }
        val result = ShizukuBackend(exec, enabledProvider = { true }).runAllowedCommand("rm -rf /")
        assertFalse(requested)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("allowlist"))
    }

    @Test fun shizukuAllowlistBlocksShellInjectionAndFallsBackToAccessibility() {
        assertTrue(ShizukuBackend.isAllowedCommand("input tap 540 1200"))
        assertFalse(ShizukuBackend.isAllowedCommand("input tap 1 2; rm -rf /"))
        assertFalse(ShizukuBackend.isAllowedCommand("rm -rf /sdcard"))

        val exec = object : ShizukuCommandExecutor {
            override fun isAvailable() = false
            override fun exec(command: String) = Result.success("shizuku:$command")
        }
        val backend = ShizukuBackend(exec, enabledProvider = { true })
        val hybrid = HybridDeviceController(backend) { x, y -> Result.success("a11y:$x,$y") }
        assertEquals("a11y:100,200", hybrid.tap(100, 200).getOrThrow())
    }
}
