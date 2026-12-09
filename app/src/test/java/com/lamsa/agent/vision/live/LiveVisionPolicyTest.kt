package com.lamsa.agent.vision.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveVisionPolicyTest {

    @Test
    fun `large frame scales down to the max dimension keeping aspect ratio`() {
        assertEquals(768 to 576, LiveVisionPolicy.scaled(4000, 3000))
        assertEquals(768 to 512, LiveVisionPolicy.scaled(3000, 2000))
    }

    @Test
    fun `frame already within limit is untouched`() {
        assertEquals(768 to 500, LiveVisionPolicy.scaled(768, 500))
        assertEquals(100 to 50, LiveVisionPolicy.scaled(100, 50))
    }

    @Test
    fun `degenerate dimensions are never upscaled or crashed`() {
        assertEquals(0 to 0, LiveVisionPolicy.scaled(0, 0))
    }

    @Test
    fun `custom limit is honored`() {
        assertEquals(320 to 240, LiveVisionPolicy.scaled(3200, 2400, maxDim = 320))
    }

    @Test
    fun `interval is fast while a consumer listens and slow while idle`() {
        assertEquals(LiveVisionPolicy.ACTIVE_INTERVAL_MS, LiveVisionPolicy.intervalMs(true))
        assertEquals(LiveVisionPolicy.IDLE_INTERVAL_MS, LiveVisionPolicy.intervalMs(false))
        assertEquals(1000L, LiveVisionPolicy.intervalMs(true))
        assertEquals(4000L, LiveVisionPolicy.intervalMs(false))
    }
}
