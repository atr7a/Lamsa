package com.lamsa.agent.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TraceBeatReducerTest {
    @Test
    fun duplicateCallIdUpdatesTheExistingBeat() {
        val running = TraceBeat.Call("call-1", "workspace_list", "{}", ms = 0, ok = false)
        val succeeded = running.copy(ms = 25, ok = true)

        val beats = TraceBeatReducer.upsertCall(
            TraceBeatReducer.upsertCall(emptyList(), running),
            succeeded,
        )

        assertEquals(listOf(succeeded), beats)
    }

    @Test
    fun repeatedNormalizedNoteIsRejectedEvenAfterCall() {
        val note = TraceBeat.Note("تفحّص مساحة العمل.")
        val beats = listOf(note, TraceBeat.Call("call-1", "workspace_list", "{}", 25, true))

        assertEquals(beats, TraceBeatReducer.appendNoteDelta(beats, "  تفحّص   مساحة العمل! "))
    }
}
