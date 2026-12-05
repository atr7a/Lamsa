package com.lamsa.agent.core

/**
 * OpenCode-inspired Doom-Loop Detector.
 * Prevents the agent from burning quota repeating identical tool calls (e.g. calling `app_list` 3x)
 * and injects a structured strategic-pivot hint so the model changes strategy immediately.
 */
class DoomLoopDetector(private val maxConsecutiveRepeats: Int = 2) {
    private val history = ArrayDeque<String>()

    data class Verdict(
        val blocked: Boolean,
        val repeatCount: Int,
        val pivotHint: String? = null,
    )

    fun recordAndEvaluate(toolName: String, normalizedArgs: String): Verdict {
        val signature = "${toolName.trim().lowercase()}::${normalizedArgs.trim()}"
        history.addLast(signature)
        if (history.size > 12) history.removeFirst()

        var consecutive = 0
        for (item in history.reversed()) {
            if (item == signature) consecutive++ else break
        }
        if (consecutive > maxConsecutiveRepeats) {
            return Verdict(
                blocked = true,
                repeatCount = consecutive,
                pivotHint = "Doom-loop detected: '$toolName' was called $consecutive times with identical arguments. " +
                    "Switch to an alternative authorized tool or direct UI step instead of repeating the same call.",
            )
        }
        return Verdict(blocked = false, repeatCount = consecutive)
    }

    fun reset() = history.clear()
}
