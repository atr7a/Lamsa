package com.lamsa.agent.core

/**
 * OpenCode-inspired Doom-Loop Detector.
 * Prevents the agent from burning quota repeating identical tool calls (e.g. calling `app_list` 3x)
 * OR repeating identical assistant progress messages in a loop, injecting a structured pivot hint.
 */
class DoomLoopDetector(private val maxConsecutiveRepeats: Int = 2) {
    private val history = ArrayDeque<String>()
    private val textHistory = ArrayDeque<String>()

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
                    "Switch to an alternative authorized tool or finish honestly with what you already verified.",
            )
        }
        val recent = history.takeLast(4)
        val alternatingReads = recent.size == 4 && recent[0] == recent[2] && recent[1] == recent[3] &&
            recent[0] != recent[1] && recent.count { isReadSignature(it) } >= 3
        if (alternatingReads) {
            return Verdict(
                blocked = true,
                repeatCount = consecutive,
                pivotHint = "Doom-loop detected: alternating folder/file reads without progress. " +
                    "Stop repeating the same reads and finish honestly with the verified results or ask for a new target.",
            )
        }
        return Verdict(blocked = false, repeatCount = consecutive)
    }

    private fun isReadSignature(signature: String): Boolean {
        val tool = signature.substringBefore("::").lowercase()
        return tool.contains("read") || tool.contains("list") || tool.contains("search") ||
            tool.contains("file_info") || tool.contains("get_") || tool.contains("grep") ||
            tool.contains("glob") || tool.contains("browse") || tool.contains("fetch")
    }

    fun recordAssistantText(text: String): Verdict {
        val normalized = text.trim().lowercase().replace(Regex("\\s+"), " ").take(160)
        if (normalized.length < 16) return Verdict(blocked = false, repeatCount = 1)
        textHistory.addLast(normalized)
        if (textHistory.size > 8) textHistory.removeFirst()

        var consecutive = 0
        for (item in textHistory.reversed()) {
            if (item == normalized) consecutive++ else break
        }
        if (consecutive > maxConsecutiveRepeats) {
            return Verdict(
                blocked = true,
                repeatCount = consecutive,
                pivotHint = "Repetition loop detected: you repeated the exact same statement $consecutive times without progress. " +
                    "Do NOT repeat yourself. Either call a different tool with corrected parameters or call finish now with the verified results.",
            )
        }
        return Verdict(blocked = false, repeatCount = consecutive)
    }

    fun reset() {
        history.clear()
        textHistory.clear()
    }
}
