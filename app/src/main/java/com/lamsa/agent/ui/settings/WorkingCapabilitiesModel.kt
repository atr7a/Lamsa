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
}
