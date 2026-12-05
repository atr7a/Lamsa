package com.lamsa.agent.context

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class LiveContextConfig(
    val includeTime: Boolean = true,
    val includeBattery: Boolean = true,
    val includeWifi: Boolean = true,
    val includeWeather: Boolean = true,
    val includeActiveApp: Boolean = true,
)

data class LiveContextSnapshot(
    val zonedNow: ZonedDateTime,
    val batteryPercent: Int? = null,
    val charging: Boolean? = null,
    val wifiSsid: String? = null,
    val wifiGatewayIp: String? = null,
    val activePackage: String? = null,
    val weather: WeatherSnapshot? = null,
)

/**
 * Formats user-approved live device and environment signals into a compact `<live_context>` block
 * injected into the agent prompt only for categories enabled in Settings.
 */
object LiveContextProvider {
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")

    fun formatBlock(snapshot: LiveContextSnapshot, config: LiveContextConfig = LiveContextConfig()): String {
        val lines = mutableListOf<String>()
        if (config.includeTime) {
            lines += "time: ${snapshot.zonedNow.format(formatter)}"
        }
        if (config.includeBattery && snapshot.batteryPercent != null) {
            val state = if (snapshot.charging == true) "charging" else "battery"
            lines += "battery: ${snapshot.batteryPercent}% ($state)"
        }
        if (config.includeWifi && !snapshot.wifiSsid.isNullOrBlank()) {
            val gw = snapshot.wifiGatewayIp?.let { ", gateway=$it" }.orEmpty()
            lines += "wifi: ${snapshot.wifiSsid}$gw"
        }
        if (config.includeWeather && snapshot.weather != null) {
            val w = snapshot.weather
            lines += "weather: ${w.temperatureC}C, ${w.condition}, wind ${w.windSpeedKmh} km/h"
        }
        if (config.includeActiveApp && !snapshot.activePackage.isNullOrBlank()) {
            lines += "active_app: ${snapshot.activePackage}"
        }
        if (lines.isEmpty()) return ""
        return buildString {
            appendLine("<live_context>")
            lines.forEach { appendLine(it) }
            append("</live_context>")
        }
    }
}
