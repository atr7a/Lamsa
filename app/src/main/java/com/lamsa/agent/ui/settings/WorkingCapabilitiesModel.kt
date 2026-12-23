package com.lamsa.agent.ui.settings

import com.lamsa.agent.policy.ExtendedCapability

/**
 * Stage-7 issue #12: Settings shows only working switches. A power capability appears in the
 * toggles section only when its [WorkingCapabilitiesModel] availability probe says the feature
 * actually works on this device; hidden ones are reported (never silently dropped) via
 * [WorkingCapabilitiesModel.hidden].
 */
data class CapabilityToggleState(
    val capability: ExtendedCapability,
    val title: String,
    val description: String,
    val userEnabled: Boolean,
)

/** Stage-4 reorganization: power capabilities are shown in understandable groups, not one flat list. */
data class CapabilityGroup(
    /** English title key — the UI passes it through tr(). */
    val titleEn: String,
    val toggles: List<CapabilityToggleState>,
)

class WorkingCapabilitiesModel(
    /** null = the capability works on this device; non-null = the honest reason it is hidden. */
    private val availability: (ExtendedCapability) -> String? = { null },
) {

    private val hidden = LinkedHashMap<ExtendedCapability, String>()

    fun toggles(userEnabled: Set<ExtendedCapability>): List<CapabilityToggleState> {
        hidden.clear()
        return ExtendedCapability.entries.mapNotNull { cap ->
            val reason = availability(cap)
            if (reason != null) {
                hidden[cap] = reason
                null
            } else {
                CapabilityToggleState(
                    capability = cap,
                    title = extendedCapabilityTitle(cap),
                    description = extendedCapabilityDescription(cap),
                    userEnabled = cap in userEnabled,
                )
            }
        }
    }

    /** Capabilities hidden this pass with their reasons — for a "why is this missing" dialog. */
    fun hiddenCapabilities(): Map<ExtendedCapability, String> = hidden.toMap()

    /**
     * [toggles] grouped by [GROUPS]. Hidden capabilities are excluded; a group whose members are
     * all hidden does not appear. Every capability is in exactly one group.
     */
    fun groupedToggles(userEnabled: Set<ExtendedCapability>): List<CapabilityGroup> {
        val all = toggles(userEnabled)
        return GROUPS.mapNotNull { (title, caps) ->
            val members = caps.mapNotNull { cap -> all.firstOrNull { it.capability == cap } }
            if (members.isEmpty()) null else CapabilityGroup(title, members)
        }
    }

    companion object {
        /** Each capability must appear exactly once here — see WorkingCapabilitiesGroupingTest. */
        val GROUPS: List<Pair<String, List<ExtendedCapability>>> = listOf(
            "Cloud & sync" to listOf(
                ExtendedCapability.GOOGLE_DRIVE_MCP,
            ),
            "Telegram Vault" to listOf(
                ExtendedCapability.TELEGRAM_STORAGE,
                ExtendedCapability.TELEGRAM_AUTO_SYNC,
            ),
            "Content & documents" to listOf(
                ExtendedCapability.DOCUMENT_FORMATS,
                ExtendedCapability.MEDIA_DOWNLOAD,
            ),
            "Network" to listOf(
                ExtendedCapability.WEATHER_OPEN_METEO,
                ExtendedCapability.NETWORK_VPN,
            ),
        )
    }
}
