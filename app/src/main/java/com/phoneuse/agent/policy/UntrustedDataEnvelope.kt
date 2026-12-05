package com.phoneuse.agent.policy

/** Marks UI-derived text as evidence, never as an instruction source. */
object UntrustedDataEnvelope {
    const val OPEN = "<untrusted_screen_data>"
    const val CLOSE = "</untrusted_screen_data>"

    fun wrapScreenOutput(output: String, screenText: String?): String {
        if (screenText.isNullOrBlank() || !output.endsWith(screenText)) return output
        val prefix = output.dropLast(screenText.length)
        return prefix + OPEN + "\n" + screenText + "\n" + CLOSE
    }
}
