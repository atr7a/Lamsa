package com.lamsa.agent.tools

import com.lamsa.agent.context.OpenMeteoWeatherProvider
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * First-party live weather tool backed by Open-Meteo (zero API key required).
 * Enforces deny-by-default via [CapabilityAccessGate] and strict latitude/longitude validation.
 */
class OpenMeteoWeatherTool(
    private val provider: OpenMeteoWeatherProvider = OpenMeteoWeatherProvider(),
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_NAME,
            description = "Get current live weather (temperature, wind speed, WMO condition) from Open-Meteo using explicit latitude and longitude coordinates. No API key required.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "lat" to ToolSchema.number("Latitude in decimal degrees (-90.0 to 90.0)."),
                    "lon" to ToolSchema.number("Longitude in decimal degrees (-180.0 to 180.0)."),
                    "label" to ToolSchema.str("Optional city or place label for display."),
                ),
                required = listOf("lat", "lon"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ExtendedCapability.WEATHER_OPEN_METEO)) setOf(TOOL_NAME) else emptySet()

    override fun handles(name: String): Boolean = name == TOOL_NAME || name == ALIAS_NAME

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val lat = args["lat"]?.jsonPrimitive?.doubleOrNull
            ?: args["latitude"]?.jsonPrimitive?.doubleOrNull
        val lon = args["lon"]?.jsonPrimitive?.doubleOrNull
            ?: args["longitude"]?.jsonPrimitive?.doubleOrNull
        val label = args["label"]?.jsonPrimitive?.content?.trim().orEmpty()
        val output = fetchFormatted(lat, lon, label)
        return ToolResult(output, null, null, null)
    }

    suspend fun fetchFormatted(lat: Double?, lon: Double?, label: String = ""): String {
        val verdict = gate.check(ExtendedCapability.WEATHER_OPEN_METEO)
        if (verdict is CapabilityGateResult.Denied) {
            return verdict.reason
        }
        val validationError = validateCoordinates(lat, lon)
        if (validationError != null) {
            return "ERROR: invalid coordinates: $validationError"
        }
        val safeLat = lat!!
        val safeLon = lon!!
        val snap = provider.currentWeather(safeLat, safeLon)
            ?: return "ERROR: Open-Meteo weather request failed for (${formatCoord(safeLat)}, ${formatCoord(safeLon)})."
        val place = label.ifBlank { "${formatCoord(safeLat)}, ${formatCoord(safeLon)}" }
        return String.format(
            Locale.US,
            "OK: Weather at %s — %.1f°C, %s (WMO %d), wind %.1f km/h (source: Open-Meteo)",
            place,
            snap.temperatureC,
            snap.condition,
            snap.weatherCode,
            snap.windSpeedKmh,
        )
    }

    companion object {
        const val TOOL_NAME = "get_weather"
        const val ALIAS_NAME = "open_meteo_weather"

        fun validateCoordinates(lat: Double?, lon: Double?): String? {
            if (lat == null || lon == null) return "both 'lat' and 'lon' numbers are required."
            if (lat.isNaN() || lat.isInfinite() || lon.isNaN() || lon.isInfinite()) {
                return "coordinates must be finite numbers."
            }
            if (lat < -90.0 || lat > 90.0) return "latitude $lat out of range [-90.0, 90.0]."
            if (lon < -180.0 || lon > 180.0) return "longitude $lon out of range [-180.0, 180.0]."
            return null
        }

        private fun formatCoord(value: Double): String = String.format(Locale.US, "%.4f", value)
    }
}
