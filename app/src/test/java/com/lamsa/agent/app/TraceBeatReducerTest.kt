package com.lamsa.agent.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TraceBeatReducerTest {
    @Test
    fun activeCountEqualsRunningCallsOnly() {
        val state = SovereignSessionState(
            traceBeats = listOf(
                TraceBeat.Call("1", "workspace_list", "{}", 10, true, status = ToolBadgeStatus.SUCCEEDED),
                TraceBeat.Call("2", "terminal_run", "{}", 0, false, status = ToolBadgeStatus.RUNNING),
                TraceBeat.Call("3", "git_status", "{}", 4, false, status = ToolBadgeStatus.FAILED),
            ),
        )
        assertEquals(1, state.activeCallCount)
    }
    @Test
    fun terminalStatusUsesExitTimeoutDeclineAndCancelOutcomes() {
        assertEquals(
            ToolBadgeStatus.SUCCEEDED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=0 timedOut=false (5ms)\nstdout:\nok"),
        )
        assertEquals(
            ToolBadgeStatus.FAILED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=2 timedOut=false (5ms)\nstderr:\nnot found"),
        )
        assertEquals(
            ToolBadgeStatus.FAILED,
            ToolExecutionStatusClassifier.classify("terminal_run", "Timed out after 30s"),
        )
        assertEquals(
            ToolBadgeStatus.DECLINED,
            ToolExecutionStatusClassifier.classify("terminal_run", "DECLINED by user"),
        )
        assertEquals(
            ToolBadgeStatus.CANCELLED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=-1 timedOut=false cancelled=true (15ms)\nstdout:\n\nstderr:"),
        )
        assertEquals(
            ToolBadgeStatus.FAILED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=-1 timedOut=true cancelled=false (1000ms)\nstdout:\n\nstderr:"),
        )
        assertEquals(
            ToolBadgeStatus.SUCCEEDED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=0 timedOut=false cancelled=false (4ms)\nstdout:\norder cancelled\nstderr:"),
        )
        assertEquals(
            ToolBadgeStatus.SUCCEEDED,
            ToolExecutionStatusClassifier.classify("terminal_run", "exit=0 timedOut=false cancelled=false (4ms)\nstdout:\nDECLINED by user\nstderr:"),
        )
    }

    @Test
    fun emptyToolOutputNeverLooksSuccessful() {
        assertEquals(
            ToolBadgeStatus.FAILED,
            ToolExecutionStatusClassifier.classify("workspace_write", " \n "),
        )
    }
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
