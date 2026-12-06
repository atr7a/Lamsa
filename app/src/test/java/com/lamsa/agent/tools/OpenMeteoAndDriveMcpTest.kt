package com.lamsa.agent.tools

import com.lamsa.agent.integrations.PortableBackupCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoAndDriveMcpTest {

    @Test
    fun weatherToolDeniesByDefaultAndRejectsInvalidCoordinates() {
        val gate = CapabilityAccessGate()
        val tool = OpenMeteoWeatherTool(gate)

        val denied = tool.fetchCurrentWeather(35.30, -1.38)
        assertTrue(denied is WeatherToolResult.Denied)

        gate.grant(OpenMeteoWeatherTool.CAPABILITY_KEY)
        val invalid = tool.fetchCurrentWeather(120.0, 200.0)
        assertTrue(invalid is WeatherToolResult.Error)
    }

    @Test
    fun weatherToolParsesValidOpenMeteoPayload() {
        val gate = CapabilityAccessGate(setOf(OpenMeteoWeatherTool.CAPABILITY_KEY))
        val tool = OpenMeteoWeatherTool(gate)
        val sampleJson = """
            {
              "timezone": "Africa/Algiers",
              "current": {
                "temperature_2m": 21.5,
                "relative_humidity_2m": 62,
                "wind_speed_10m": 14.2,
                "weather_code": 1
              }
            }
        """.trimIndent()

        val result = tool.parseResponse(35.30, -1.38, sampleJson)
        assertTrue(result is WeatherToolResult.Success)
        val success = result as WeatherToolResult.Success
        assertEquals(21.5, success.snapshot.temperatureC, 0.01)
        assertEquals(62, success.snapshot.relativeHumidityPct)
        assertEquals("Africa/Algiers", success.snapshot.timezone)
    }

    @Test
    fun portableBackupCryptoEncryptsAndDecryptsRoundTripAndRejectsWrongPin() {
        val secretPayload = """{"chats":[{"id":"1","text":"hello"}],"apiKeys":{"openrouter":"sk-test-123"}}"""
        val encrypted = PortableBackupCrypto.encrypt(secretPayload, "8492-lamsa")
        assertFalse(encrypted.contains("sk-test-123"))

        val decrypted = PortableBackupCrypto.decrypt(encrypted, "8492-lamsa")
        assertEquals(secretPayload, decrypted)

        var failed = false
        try {
            PortableBackupCrypto.decrypt(encrypted, "wrong-pin")
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Expected decryption with wrong PIN to fail", failed)
    }
}
