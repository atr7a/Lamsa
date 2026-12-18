package com.lamsa.agent.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TraceBeatReducerTest {
    @Test
    fun duplicateCallIdUpdatesTheExistingBeat() {
        val running = TraceBeat.Call("call-1", "workspace_list", "{}", ms = 0, ok = false)
        val succeeded = running.copy(ms = 25, ok = true, status = ToolBadgeStatus.SUCCEEDED)

        val beats = TraceBeatReducer.upsertCall(
            TraceBeatReducer.upsertCall(emptyList(), running),
            succeeded,
        )

        assertEquals(listOf(succeeded), beats)
        assertEquals(ToolBadgeStatus.SUCCEEDED, (beats.single() as TraceBeat.Call).status)
    }

    @Test
    fun repeatedNormalizedNoteIsRejectedEvenAfterCall() {
        val note = TraceBeat.Note("تفحّص مساحة العمل.")
        val beats = listOf(note, TraceBeat.Call("call-1", "workspace_list", "{}", 25, true))

        assertEquals(beats, TraceBeatReducer.appendNoteDelta(beats, "  تفحّص   مساحة العمل! "))
    }

    @Test
    fun stoppingMarksTheActiveCallAsCancelledAndFinishesTheSession() {
        val coordinator = SovereignSessionCoordinator(clock = { 100L })
        coordinator.reserveRun(7L)
        coordinator.startRun(runId = 7L)
        coordinator.recordToolBadge(
            LiveToolBadgeEvent(
                id = "call-1",
                toolName = "workspace_write",
                source = "Lamsa",
                status = ToolBadgeStatus.RUNNING,
            ),
            runId = 7L,
        )

        coordinator.abortImmediately(7L)

        val call = coordinator.state.value.traceBeats.filterIsInstance<TraceBeat.Call>().single()
        assertEquals(ToolBadgeStatus.CANCELLED, call.status)
        assertEquals(false, coordinator.state.value.isActive)
        assertEquals(RunCompletionStatus.CANCELLED, coordinator.state.value.completionStatus)
        assertEquals(100L, coordinator.state.value.finishedAtMs)
    }
}
