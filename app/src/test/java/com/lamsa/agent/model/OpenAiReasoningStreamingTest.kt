package com.lamsa.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenAiReasoningStreamingTest {

    @Test
    fun `extractReasoningDelta parses reasoning summary and text deltas`() {
        val summaryDelta = """{"type":"response.reasoning_summary_text.delta","delta":"Checking repository files..."}"""
        assertEquals(
            "Checking repository files...",
            OpenAiResponsesClient.extractReasoningDelta("response.reasoning_summary_text.delta", summaryDelta),
        )

        val reasoningDelta = """{"type":"response.reasoning_text.delta","delta":"Plan step 1"}"""
        assertEquals(
            "Plan step 1",
            OpenAiResponsesClient.extractReasoningDelta("response.reasoning_text.delta", reasoningDelta),
        )

        val objectDelta = """{"type":"response.reasoning.delta","delta":{"text":"Nested delta"}}"""
        assertEquals(
            "Nested delta",
            OpenAiResponsesClient.extractReasoningDelta("response.reasoning.delta", objectDelta),
        )

        val outputDelta = """{"type":"response.output_text.delta","delta":"Hello"}"""
        assertNull(OpenAiResponsesClient.extractReasoningDelta("response.output_text.delta", outputDelta))
    }
}
