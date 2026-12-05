package com.lamsa.agent.context

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val temperatureC: Double,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val condition: String,
    val fetchedAtMs: Long,
)

/**
 * Free, zero-API-key live weather provider backed by Open-Meteo with a 30-minute in-memory cache.
 */
class OpenMeteoWeatherProvider(
    private val client: OkHttpClient = OkHttpClient(),
    private val baseUrl: String = "https://api.open-meteo.com/v1/forecast",
    private val cacheTtlMs: Long = 30L * 60L * 1000L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class CacheKey(val latBucket: Int, val lngBucket: Int)
    private var cachedKey: CacheKey? = null
    private var cachedSnapshot: WeatherSnapshot? = null

    suspend fun currentWeather(latitude: Double, longitude: Double): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val key = CacheKey((latitude * 100).roundToInt(), (longitude * 100).roundToInt())
        val now = nowMs()
        val hit = cachedSnapshot
        if (cachedKey == key && hit != null && (now - hit.fetchedAtMs) < cacheTtlMs) {
            return@withContext hit
        }
        val url = String.format(
            Locale.US,
            "%s?latitude=%.4f&longitude=%.4f&current=temperature_2m,wind_speed_10m,weather_code&timezone=auto",
            baseUrl,
            latitude,
            longitude,
        )
        runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                parseOpenMeteoJson(body, now)?.also {
                    cachedKey = key
                    cachedSnapshot = it
                }
            }
        }.getOrNull()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parseOpenMeteoJson(raw: String, fetchedAtMs: Long): WeatherSnapshot? {
            val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
            val current = root["current"]?.jsonObject ?: return null
            val temp = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: return null
            val wind = current["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            val code = current["weather_code"]?.jsonPrimitive?.intOrNull ?: 0
            return WeatherSnapshot(
                temperatureC = temp,
                windSpeedKmh = wind,
                weatherCode = code,
                condition = describeWmoCode(code),
                fetchedAtMs = fetchedAtMs,
            )
        }

        fun describeWmoCode(code: Int): String = when (code) {
            0 -> "Clear sky"
            1, 2, 3 -> "Partly cloudy"
            45, 48 -> "Fog"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67 -> "Rain"
            71, 73, 75, 77 -> "Snow"
            80, 81, 82 -> "Rain showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Code $code"
        }
    }
}
