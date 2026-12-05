package com.lamsa.agent.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionNoteTest {
    private val hangul = Regex("[\u1100-\u11ff\u3130-\u318f\uac00-\ud7af]")

    @Test fun englishNamesTheEnglishButtonAndHasNoHangul() {
        val text = PermissionNote.text("Permission needed")
        assertTrue(text, text.contains("[Allow permission]"))
        assertFalse(text, hangul.containsMatchIn(text))
        assertFalse(text, text.contains("—"))
    }
}
