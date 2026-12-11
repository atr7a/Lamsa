package com.lamsa.agent.ui.settings

import com.lamsa.agent.policy.ExtendedCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage-4 reorganization: power capabilities must appear in understandable groups,
 * each capability exactly once, and hidden capabilities must never leak into a group.
 */
class WorkingCapabilitiesGroupingTest {

    @Test
    fun `group definition covers every capability exactly once`() {
        val all = WorkingCapabilitiesModel.GROUPS.flatMap { it.second }
        assertEquals(ExtendedCapability.entries.size, all.size)
        assertEquals(ExtendedCapability.entries.toSet(), all.toSet())
    }

    @Test
    fun `grouped toggles keep every capability exactly once`() {
        val groups = WorkingCapabilitiesModel().groupedToggles(emptySet())
        val seen = groups.flatMap { it.toggles }.map { it.capability }
        assertEquals(ExtendedCapability.entries.size, seen.size)
        assertEquals(ExtendedCapability.entries.toSet(), seen.toSet())
    }

    @Test
    fun `cloud and sync group holds drive and auto sync`() {
        val groups = WorkingCapabilitiesModel().groupedToggles(emptySet())
        val cloud = groups.first { it.titleEn == "Cloud & sync" }
        assertEquals(
            setOf(ExtendedCapability.GOOGLE_DRIVE_MCP, ExtendedCapability.AUTO_SYNC),
            cloud.toggles.map { it.capability }.toSet(),
        )
    }

    @Test
    fun `content and documents group holds documents and media download`() {
        val groups = WorkingCapabilitiesModel().groupedToggles(emptySet())
        val content = groups.first { it.titleEn == "Content & documents" }
        assertEquals(
            setOf(ExtendedCapability.DOCUMENT_FORMATS, ExtendedCapability.MEDIA_DOWNLOAD),
            content.toggles.map { it.capability }.toSet(),
        )
    }

    @Test
    fun `network group holds weather and dns vpn`() {
        val groups = WorkingCapabilitiesModel().groupedToggles(emptySet())
        val network = groups.first { it.titleEn == "Network" }
        assertEquals(
            setOf(ExtendedCapability.WEATHER_OPEN_METEO, ExtendedCapability.NETWORK_VPN),
            network.toggles.map { it.capability }.toSet(),
        )
    }

    @Test
    fun `hidden capability is excluded from groups but reported`() {
        val model = WorkingCapabilitiesModel(availability = { cap ->
            if (cap == ExtendedCapability.GOOGLE_DRIVE_MCP) "Needs Google Play services" else null
        })
        val groups = model.groupedToggles(emptySet())
        val seen = groups.flatMap { it.toggles }.map { it.capability }
        assertTrue(ExtendedCapability.GOOGLE_DRIVE_MCP !in seen)
        assertEquals(
            setOf(ExtendedCapability.entries.toSet() - ExtendedCapability.GOOGLE_DRIVE_MCP),
            setOf(seen.toSet()),
        )
        assertEquals("Needs Google Play services", model.hiddenCapabilities()[ExtendedCapability.GOOGLE_DRIVE_MCP])
    }

    @Test
    fun `a group whose members are all hidden does not appear`() {
        val caps = listOf(ExtendedCapability.WEATHER_OPEN_METEO, ExtendedCapability.NETWORK_VPN)
        val model = WorkingCapabilitiesModel(availability = { cap -> if (cap in caps) "hidden" else null })
        val groups = model.groupedToggles(emptySet())
        assertTrue(groups.none { it.titleEn == "Network" })
    }

    @Test
    fun `user enabled flag flows through grouping`() {
        val model = WorkingCapabilitiesModel()
        val groups = model.groupedToggles(setOf(ExtendedCapability.AUTO_SYNC))
        val cloud = groups.first { it.titleEn == "Cloud & sync" }
        val autoSync = cloud.toggles.first { it.capability == ExtendedCapability.AUTO_SYNC }
        val drive = cloud.toggles.first { it.capability == ExtendedCapability.GOOGLE_DRIVE_MCP }
        assertTrue(autoSync.userEnabled)
        assertTrue(!drive.userEnabled)
    }
}
