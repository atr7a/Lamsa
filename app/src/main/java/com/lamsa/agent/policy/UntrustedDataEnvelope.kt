package com.lamsa.agent.policy

/** Marks UI-derived text as evidence, never as an instruction source. */
object UntrustedDataEnvelope {
    const val OPEN = "<untrusted_screen_data>"
    const val CLOSE = "</untrusted_screen_data>"

    fun wrapScreenOutput(output: String, screenText: String?): String {
        if (screenText.isNullOrBlank() || !output.endsWith(screenText)) return output
        val prefix = output.dropLast(screenText.length)
        val escapedScreen = screenText
            .replace(OPEN, "&lt;untrusted_screen_data&gt;")
            .replace(CLOSE, "&lt;/untrusted_screen_data&gt;")
        return prefix + OPEN + "\n" + escapedScreen + "\n" + CLOSE
    }

    /** Removes only protocol delimiters from assistant output; the enclosed user-facing text is preserved. */
    fun sanitizeAssistantOutput(text: String): String {
        var result = text.replace(OPEN, "").replace(CLOSE, "")
        val suffixStart = text.lastIndexOf('<')
        if (suffixStart >= 0) {
            val suffix = text.substring(suffixStart)
            val isPartialDelimiter = suffix.length in 3 until OPEN.length &&
                (OPEN.startsWith(suffix) || CLOSE.startsWith(suffix))
            if (isPartialDelimiter && result.endsWith(suffix)) result = result.dropLast(suffix.length)
        }
        return result
    }
}
