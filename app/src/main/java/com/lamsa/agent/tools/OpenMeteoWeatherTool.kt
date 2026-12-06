package com.lamsa.agent.tools

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Deny-by-default capability gate for Lamsa tools.
 * Every capability key must be explicitly granted before the tool can execute.
 */
class CapabilityAccessGate(
    initialGrants: Set<String> = emptySet(),
) {
    private val granted = initialGrants.toMutableSet()

    fun grant(capabilityKey: String) {
        granted.add(capabilityKey)
    }

    fun revoke(capabilityKey: String) {
        granted.remove(capabilityKey)
    }

    fun isGranted(capabilityKey: String): Boolean = capabilityKey in granted

    fun grantedKeys(): Set<String> = granted.toSet()
}

data class WeatherSnapshot(
    val latitude: Double,
    val longitude: Double,
    val temperatureC: Double,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val relativeHumidityPct: Int?,
    val timezone: String,
)

sealed interface WeatherToolResult {
    data class Success(val snapshot: WeatherSnapshot, val summary: String) : WeatherToolResult
    data class Denied(val capabilityKey: String, val reason: String) : WeatherToolResult
    data class Error(val message: String) : WeatherToolResult
}

/**
 * Real Open-Meteo weather tool (zero API key required).
 * Enforces explicit deny-by-default capability grant (`weather_open_meteo`) and strict
 * latitude/longitude validation before issuing any network request.
 */
class OpenMeteoWeatherTool(
    private val gate: CapabilityAccessGate,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://api.open-meteo.com/v1/forecast",
) {
    fun fetchCurrentWeather(latitude: Double, longitude: Double): WeatherToolResult {
        if (!gate.isGranted(CAPABILITY_KEY)) {
            return WeatherToolResult.Denied(
                capabilityKey = CAPABILITY_KEY,
                reason = "Capability '$CAPABILITY_KEY' is disabled (deny-by-default). Enable Weather in Settings.",
            )
        }
        if (latitude.isNaN() || longitude.isNaN() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
            return WeatherToolResult.Error(
                "Invalid coordinates: lat=$latitude, lon=$longitude. Expected lat in [-90, 90], lon in [-180, 180].",
            )
        }

        val url = "$baseUrl?latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"
        val request = Request.Builder().url(url).get().build()

        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return WeatherToolResult.Error("Open-Meteo HTTP ${response.code}: ${body.take(200)}")
                }
                parseResponse(latitude, longitude, body)
            }
        } catch (e: Exception) {
            WeatherToolResult.Error("Open-Meteo network error: ${e.message ?: "unknown"}")
        }
    }

    internal fun parseResponse(lat: Double, lon: Double, jsonText: String): WeatherToolResult {
        return try {
            val root = JSONObject(jsonText)
            val current = root.optJSONObject("current")
                ?: return WeatherToolResult.Error("Missing 'current' block in Open-Meteo response")
            val temp = current.getDouble("temperature_2m")
            val wind = current.optDouble("wind_speed_10m", 0.0)
            val code = current.optInt("weather_code", -1)
            val humidity = if (current.has("relative_humidity_2m")) {
                current.optInt("relative_humidity_2m")
            } else {
                null
            }
            val tz = root.optString("timezone", "UTC")
            val snapshot = WeatherSnapshot(
                latitude = lat,
                longitude = lon,
                temperatureC = temp,
                windSpeedKmh = wind,
                weatherCode = code,
                relativeHumidityPct = humidity,
                timezone = tz,
            )
            val summary = buildString {
                append("Temp: ${temp}°C, Wind: ${wind} km/h")
                if (humidity != null) append(", Humidity: ${humidity}%")
                append(" ($tz)")
            }
            WeatherToolResult.Success(snapshot, summary)
        } catch (e: Exception) {
            WeatherToolResult.Error("Failed to parse Open-Meteo response: ${e.message}")
        }
    }

    companion object {
        const val CAPABILITY_KEY = "weather_open_meteo"
    }
}
