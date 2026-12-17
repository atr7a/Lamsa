package com.lamsa.agent.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnRouterTest {
    @Test
    fun greetingsAndConversationalMessagesUseChatRoute() {
        assertEquals(TurnKind.CHAT, TurnRouter.route("سلام عليكم"))
        assertEquals(TurnKind.CHAT, TurnRouter.route("كيفك؟"))
        assertEquals(TurnKind.CHAT, TurnRouter.route("شكراً"))
    }

    @Test
    fun greetingsWithRequestsFilesAndAttachmentsUseWorkRoute() {
        assertEquals(TurnKind.WORK, TurnRouter.route("سلام، ابحث عن X"))
        assertEquals(TurnKind.WORK, TurnRouter.route("ملف build.gradle"))
        assertEquals(TurnKind.WORK, TurnRouter.route("سلام عليكم، أحتاج أن تشرح لي بالتفصيل كيف أبدأ مشروعاً جديداً من الصفر"))
        assertEquals(TurnKind.WORK, TurnRouter.route("سلام عليكم، هل يمكنك مراجعة هذا؟", hasAttachments = true))
        assertEquals(TurnKind.WORK, TurnRouter.route("/skills"))
    }
}

class RunGenerationTest {
    @Test
    fun lateEventsFromAnOlderRunAreRejected() {
        val generation = RunGeneration()
        val oldRun = generation.begin()
        generation.invalidate(oldRun)
        val activeRun = generation.begin()
        var chatState = "current reply"

        val applied = generation.dispatch(oldRun) { chatState = "late reply" }
        assertFalse(applied)
        assertTrue(generation.isCurrent(activeRun))
        assertEquals("current reply", chatState)
    }

    @Test
    fun lateThinkingFromAnOlderRunDoesNotChangeTheCurrentSession() {
        val coordinator = SovereignSessionCoordinator()
        val oldRun = 1L
        val activeRun = 2L
        coordinator.reserveRun(oldRun)
        coordinator.startRun(runId = oldRun)
        coordinator.reserveRun(activeRun)
        coordinator.startRun(runId = activeRun)

        coordinator.appendThinking("late", oldRun)

        assertEquals(activeRun, coordinator.state.value.runId)
        assertEquals("", coordinator.state.value.thinkingText)
    }
}
