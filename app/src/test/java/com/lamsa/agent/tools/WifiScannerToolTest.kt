package com.lamsa.agent.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class WifiScannerToolTest {
    @Test fun maps24GhzFrequenciesToChannels() {
        assertEquals(1, WifiScannerTool.frequencyTo24GhzChannel(2412))
        assertEquals(6, WifiScannerTool.frequencyTo24GhzChannel(2437))
        assertEquals(11, WifiScannerTool.frequencyTo24GhzChannel(2462))
        assertEquals(null, WifiScannerTool.frequencyTo24GhzChannel(5180))
    }

    @Test fun recommendsLeastCongested24GhzChannel() {
        val entries = listOf(
            WifiScanEntry("NetA", "00:11", 2412, -45),
            WifiScanEntry("NetB", "00:12", 2412, -50),
            WifiScanEntry("NetC", "00:13", 2437, -55),
        )
        val rec = WifiScannerTool.analyze24GhzChannels(entries)
        assertEquals(11, rec.recommendedChannel)
    }
}
