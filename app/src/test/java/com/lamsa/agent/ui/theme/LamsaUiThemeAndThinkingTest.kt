package com.lamsa.agent.ui.theme

import com.lamsa.agent.ui.chat.ThinkingStateController
import com.lamsa.agent.ui.skills.LamsaSkillCategory
import com.lamsa.agent.ui.skills.LamsaSkillsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LamsaUiThemeAndThinkingTest {
    @Test fun thinkingControllerStreamsAndTogglesCleanly() {
        val ctrl = ThinkingStateController()
        assertTrue(ctrl.state.value.thinkingEnabled)
        ctrl.startThinking()
        assertTrue(ctrl.state.value.isStreamingThoughts)
        ctrl.appendThought("Routing to DirectIntentTool", 250L)
        ctrl.appendThought("Skipping Settings UI taps", 400L)
        ctrl.finishThinking(420L)

        assertFalse(ctrl.state.value.isStreamingThoughts)
        assertEquals(2, ctrl.state.value.thoughtLines.size)
        assertEquals(420L, ctrl.state.value.elapsedMs)

        ctrl.toggleExpanded()
        assertFalse(ctrl.state.value.expanded)
        ctrl.toggleThinkingEnabled()
        assertFalse(ctrl.state.value.thinkingEnabled)
    }

    @Test fun skillsCatalogCoversAllEightNativeCapabilities() {
        assertEquals(8, LamsaSkillsCatalog.all.size)
        assertTrue(LamsaSkillsCatalog.filter(LamsaSkillCategory.SYSTEM).isNotEmpty())
        assertTrue(LamsaSkillsCatalog.filter(LamsaSkillCategory.CODING).isNotEmpty())
    }
}
