package com.lamsa.agent.context

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OpenMeteoWeatherProviderTest {
    @Test fun fetchesAndCachesWeatherFor30Minutes() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody("""{"current":{"temperature_2m":22.5,"wind_speed_10m":12.0,"weather_code":0}}"""),
        )
        server.start()
        try {
            var clock = 1_000_000L
            val provider = OpenMeteoWeatherProvider(baseUrl = server.url("/forecast").toString(), nowMs = { clock })
            val first = provider.currentWeather(35.30, -1.36)
            assertNotNull(first)
            assertEquals(22.5, first!!.temperatureC, 0.01)
            assertEquals("Clear sky", first.condition)
            assertEquals(1, server.requestCount)

            // 10 minutes later: served from 30-min cache, no new network request.
            clock += 10 * 60_000L
            val second = provider.currentWeather(35.30, -1.36)
            assertEquals(first, second)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test fun liveContextProviderRespectsSettingsToggles() {
        val snap = LiveContextSnapshot(
            zonedNow = ZonedDateTime.of(2026, 12, 5, 10, 30, 0, 0, ZoneId.of("UTC")),
            batteryPercent = 82,
            charging = false,
            wifiSsid = "HomeWiFi",
            wifiGatewayIp = "192.168.1.1",
            activePackage = "com.lamsa.mobile",
            weather = WeatherSnapshot(22.5, 12.0, 0, "Clear sky", 0L),
        )
        val block = LiveContextProvider.formatBlock(snap, LiveContextConfig(includeWifi = false, includeActiveApp = false))
        assertTrue(block.contains("<live_context>"))
        assertTrue(block.contains("battery: 82%"))
        assertTrue(block.contains("weather: 22.5C"))
        assertFalse(block.contains("HomeWiFi"))
        assertFalse(block.contains("com.lamsa.mobile"))
    }
}
