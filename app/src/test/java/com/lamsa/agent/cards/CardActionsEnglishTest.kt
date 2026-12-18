package com.lamsa.agent.cards

import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.memory.MemoryKind
import com.lamsa.agent.phone.ConfirmGate
import com.lamsa.agent.phone.ConfirmKind
import com.lamsa.agent.phone.RunTrigger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CardActionsEnglishTest {
    private var savedArabic = false

    @Before fun english() {
        savedArabic = Lang.arabic
        Lang.arabic = false
    }

    @After fun restore() {
        Lang.arabic = savedArabic
    }

    @Test fun promptsAreEnglish() {
        assertEquals("Save this event as is", CardActions.saveEvent().text)
        assertEquals("To-do", MemoryKind.TODO.label)
    }

    @Test fun englishButtonsStillConfirm() {
        val save = RunTrigger.CardButton(CardActions.saveEvent().text)
        assertNull(ConfirmGate.refusal(ConfirmKind.EVENT, save, tainted = false))
        val album = RunTrigger.CardButton("Make an album from photos 1, 3")
        assertNull(ConfirmGate.refusal(ConfirmKind.ALBUM, album, tainted = false))
    }
}
