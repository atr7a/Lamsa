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

    @Test
    fun intentDoesNotDependOnMessageLength() {
        assertEquals(TurnIntent.CHAT, TurnRouter.classify("اشرح لي بالتفصيل كيف تعمل الذاكرة داخل التطبيق بدون أوامر"))
        assertEquals(TurnIntent.SEARCH, TurnRouter.classify("ابحث"))
        assertEquals(TurnIntent.SEARCH, TurnRouter.classify("ما هي أخبار آخر 30 يوماً عن Kotlin?"))
        assertEquals(TurnIntent.BUILD, TurnRouter.classify("أنشئ ملف portfolio.html"))
        assertEquals(TurnIntent.BUILD, TurnRouter.classify("portfolio.html"))
        assertEquals(TurnIntent.PHONE, TurnRouter.classify("افتح تطبيق الإعدادات"))
        assertEquals(TurnIntent.SEARCH, TurnRouter.classify("https://example.com/article"))
        assertEquals(TurnIntent.BUILD, TurnRouter.classify("نزّل https://example.com/file.mp4"))
        assertTrue(PlanCommands.isPlan("خطط أولًا ثم انتظر"))
        assertTrue(PlanCommands.isPlan("plan first, then wait"))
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
