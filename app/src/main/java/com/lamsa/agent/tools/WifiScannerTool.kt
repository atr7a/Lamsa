package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject

data class WifiConnectionSnapshot(
    val ssid: String,
    val gatewayIp: String?,
    val rssiDbm: Int,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int,
)

data class WifiScanEntry(
    val ssid: String,
    val bssid: String,
    val frequencyMhz: Int,
    val levelDbm: Int,
)

interface WifiScannerSource {
    fun currentConnection(): WifiConnectionSnapshot?
    fun scanResults(): List<WifiScanEntry>
    fun diagnosticStatus(): String? = null
}

data class ChannelRecommendation(
    val recommendedChannel: Int,
    val channelLoads: Map<Int, Int>,
)

/**
 * First-party Wi-Fi status and 2.4 GHz channel congestion analyzer (channels 1, 6, 11).
 */
class WifiScannerTool(
    private val source: WifiScannerSource?,
    private val enabledProvider: () -> Boolean = { true },
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "wifi_scan_channels",
            description = "Inspect current Wi-Fi SSID, Gateway IP, signal strength (dBm), and analyze surrounding 2.4 GHz Wi-Fi channels (1, 6, 11) to recommend the least congested channel.",
            parameters = schema(),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: Wi-Fi Scanner capability is disabled in Lamsa Settings.", null, null, null)
        }
        val src = source ?: return ToolResult("ERROR: Wi-Fi scanner source unavailable.", null, null, null)
        val current = src.currentConnection()
        val entries = src.scanResults()
        val rec = analyze24GhzChannels(entries)
        val out = buildString {
            if (current != null) {
                appendLine("Connected SSID: ${current.ssid}")
                appendLine("Gateway IP: ${current.gatewayIp ?: "unknown"}")
                appendLine("Signal: ${current.rssiDbm} dBm (${signalQuality(current.rssiDbm)})")
                appendLine("Link speed: ${current.linkSpeedMbps} Mbps @ ${current.frequencyMhz} MHz")
            } else {
                appendLine("Connected SSID: none")
            }
            appendLine("Nearby networks scanned: ${entries.size}")
            appendLine("2.4 GHz channel congestion (1/6/11): ${rec.channelLoads}")
            append("Recommended 2.4 GHz channel: ${rec.recommendedChannel}")
        }
        return ToolResult(out, null, null, null)
    }

    companion object {
        fun frequencyTo24GhzChannel(freqMhz: Int): Int? = when {
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz == 2484 -> 14
            else -> null
        }

        fun signalQuality(rssiDbm: Int): String = when {
            rssiDbm >= -55 -> "Excellent"
            rssiDbm >= -67 -> "Good"
            rssiDbm >= -75 -> "Fair"
            else -> "Weak"
        }

        /**
         * Scores interference on non-overlapping 2.4 GHz channels (1, 6, 11) weighted by signal strength
         * and overlapping adjacent channel distance.
         */
        fun analyze24GhzChannels(entries: List<WifiScanEntry>): ChannelRecommendation {
            val candidates = listOf(1, 6, 11)
            val loads = candidates.associateWith { 0 }.toMutableMap()
            for (entry in entries) {
                val ch = frequencyTo24GhzChannel(entry.frequencyMhz) ?: continue
                val strengthWeight = (entry.levelDbm + 100).coerceIn(5, 70)
                for (target in candidates) {
                    val distance = kotlin.math.abs(ch - target)
                    if (distance <= 3) {
                        val overlapFactor = 4 - distance
                        loads[target] = (loads[target] ?: 0) + (strengthWeight * overlapFactor)
                    }
                }
            }
            val best = candidates.minByOrNull { loads[it] ?: 0 } ?: 1
            return ChannelRecommendation(recommendedChannel = best, channelLoads = loads)
        }
    }
}
