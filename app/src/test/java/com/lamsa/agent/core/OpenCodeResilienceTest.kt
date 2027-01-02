package com.lamsa.agent.core

import com.lamsa.agent.models.RuntimeModelFallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeResilienceTest {
    @Test fun doomLoopDetectorBlocksRepeatedIdenticalCalls() {
        val detector = DoomLoopDetector(maxConsecutiveRepeats = 2)
        assertFalse(detector.recordAndEvaluate("app_list", "{}").blocked)
        assertFalse(detector.recordAndEvaluate("app_list", "{}").blocked)
        val third = detector.recordAndEvaluate("app_list", "{}")
        assertTrue(third.blocked)
        assertEquals(3, third.repeatCount)
        assertNotNull(third.pivotHint)
    }

    @Test fun doomLoopDetectorBlocksAlternatingFolderAndFileReads() {
        val detector = DoomLoopDetector(maxConsecutiveRepeats = 2)
        assertFalse(detector.recordAndEvaluate("list_dir", "{\"path\":\"/a\"}").blocked)
        assertFalse(detector.recordAndEvaluate("workspace_read", "{\"path\":\"a.kt\"}").blocked)
        assertFalse(detector.recordAndEvaluate("list_dir", "{\"path\":\"/a\"}").blocked)
        assertTrue(detector.recordAndEvaluate("workspace_read", "{\"path\":\"a.kt\"}").blocked)
    }

    @Test fun runtimeFallbackRotatesOn429AndRecoversAfterCooldown() {
        var now = 1_000L
        val fallback = RuntimeModelFallback(
            fallbackChain = listOf("model-a", "model-b", "model-c"),
            cooldownMs = 30_000L,
            clock = { now },
        )
        assertEquals("model-a", fallback.selectActiveModel("model-a"))
        fallback.recordFailure("model-a", 429)
        assertTrue(fallback.isInCooldown("model-a"))
        assertEquals("model-b", fallback.selectActiveModel("model-a"))

        now += 31_000L
        assertFalse(fallback.isInCooldown("model-a"))
        assertEquals("model-a", fallback.selectActiveModel("model-a"))
    }

    @Test fun deepResearchCompactsLongOutputsWithinBudget() {
        val huge = (1..200).joinToString("\n") { "Result line #$it with verbose details and metadata" }
        val result = DeepResearchOrchestrator.compactToolOutput(huge, maxChars = 600)
        assertTrue(result.compactedText.length <= 650)
        assertTrue(result.compactedText.contains("compacted:"))
    }
}
