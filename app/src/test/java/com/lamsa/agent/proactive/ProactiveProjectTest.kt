package com.lamsa.agent.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ProactiveProjectTest {
    @Test
    fun untouchedCheckpointOpensConversationWithoutStartingPrompt() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 1, 2, 12, 0, 0, 0, zone)
        val yesterday = now.minusDays(1).toInstant().toEpochMilli()
        val sources = NudgeSources(
            projects = listOf(
                ProjectReminder(
                    id = "project-1",
                    name = "Portfolio",
                    conversationId = 42L,
                    checkpointId = "checkpoint-1",
                    checkpointSummary = "portfolio.html",
                    updatedAt = yesterday,
                ),
            ),
        )
        val settings = NudgeSettings(
            enabled = setOf(NudgeKind.TODO),
            quietStart = LocalTime.MIDNIGHT,
            quietEnd = LocalTime.MIDNIGHT,
            maxPerDay = 3,
        )

        val nudges = ProactiveEngine.plan(now, sources, settings, emptyList())

        assertEquals(1, nudges.size)
        assertTrue(nudges.single().body.contains("Portfolio"))
        assertEquals(42L, nudges.single().actions.single().conversationId)
        assertEquals(3, NudgeSettings.DEFAULT_MAX_PER_DAY)
    }
}
