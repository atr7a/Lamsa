package com.phoneuse.agent.policy

import org.junit.Assert.assertEquals
import org.junit.Test

class UntrustedDataEnvelopeTest {
    @Test fun wrapsOnlyTrailingScreenTreeAndPreservesToolHeader() {
        val screen = "app: example\n[1] Sign in"
        val output = "# Screen\n$screen"
        assertEquals(
            "# Screen\n<untrusted_screen_data>\n$screen\n</untrusted_screen_data>",
            UntrustedDataEnvelope.wrapScreenOutput(output, screen),
        )
    }

    @Test fun leavesNonScreenResultsUntouched() {
        assertEquals("Saved successfully", UntrustedDataEnvelope.wrapScreenOutput("Saved successfully", "[1]"))
        assertEquals("plain", UntrustedDataEnvelope.wrapScreenOutput("plain", null))
    }
}
