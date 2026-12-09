package com.lamsa.agent.ui.settings

import com.lamsa.agent.policy.ExtendedCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkingCapabilitiesModelTest {

    @Test
    fun `unavailable capabilities are hidden with a reason, working ones shown`() {
        val model = WorkingCapabilitiesModel { cap ->
            if (cap == ExtendedCapability.GOOGLE_DRIVE_MCP) "no Google Play services" else null
        }
        val toggles = model.toggles(userEnabled = setOf(ExtendedCapability.NETWORK_VPN))

        assertTrue(toggles.none { it.capability == ExtendedCapability.GOOGLE_DRIVE_MCP })
        assertTrue(toggles.any { it.capability == ExtendedCapability.NETWORK_VPN && it.userEnabled })
        assertTrue(toggles.any { it.capability == ExtendedCapability.WEATHER_OPEN_METEO && !it.userEnabled })

        val hidden = model.hiddenCapabilities()
        assertEquals("no Google Play services", hidden[ExtendedCapability.GOOGLE_DRIVE_MCP])
    }

    @Test
    fun `every extended capability has a title and description`() {
        val model = WorkingCapabilitiesModel()
        val toggles = model.toggles(emptySet())
        assertEquals(ExtendedCapability.entries.size, toggles.size)
        assertTrue(toggles.all { it.title.isNotBlank() && it.description.isNotBlank() })
    }
}
