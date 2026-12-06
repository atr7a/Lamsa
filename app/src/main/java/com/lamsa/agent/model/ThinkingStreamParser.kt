package com.lamsa.agent.model

/**
 * Incremental output of [ThinkingStreamParser] for a single streamed chunk.
 */
data class ParsedStreamChunk(
    val thinkingDelta: String = "",
    val answerDelta: String = "",
)

/**
 * Stateful streaming parser that cleanly separates model chain-of-thought reasoning from the final answer.
 *
 * Handles:
 * 1. Explicit JSON reasoning fields (`reasoning_content`, `thinking`, `reasoning`) from DeepSeek, NVIDIA NIM,
 *    OpenRouter, Claude, and Ollama.
 * 2. Inline `<think>...</think>` and `<thinking>...</thinking>` tags inside `content`, even when tags are split
 *    across arbitrary SSE/NDJSON chunk boundaries (e.g. `"<th"` followed by `"ink>..."`).
 */
class ThinkingStreamParser {
    private var inThinkTag = false
    private var activeCloseTag: String? = null
    private val pending = StringBuilder()

    /** Feeds an explicit reasoning delta (e.g. `delta.reasoning_content` or `message.thinking`). */
    fun feedReasoning(reasoningText: String?): ParsedStreamChunk {
        if (reasoningText.isNullOrEmpty()) return ParsedStreamChunk()
        return ParsedStreamChunk(thinkingDelta = reasoningText)
    }

    /** Feeds a content delta that may contain inline `<think>...</think>` or `<thinking>...</thinking>` tags. */
    fun feedContent(contentText: String?): ParsedStreamChunk {
        if (contentText.isNullOrEmpty()) return ParsedStreamChunk()
        pending.append(contentText)
        val thinkOut = StringBuilder()
        val answerOut = StringBuilder()

        while (pending.isNotEmpty()) {
            val buf = pending.toString()
            if (!inThinkTag) {
                val match = findEarliestTag(buf, OPEN_TAGS)
                if (match != null) {
                    if (match.index > 0) answerOut.append(buf.substring(0, match.index))
                    pending.delete(0, match.index + match.tag.length)
                    inThinkTag = true
                    activeCloseTag = if (match.tag.equals("<thinking>", ignoreCase = true)) "</thinking>" else "</think>"
                    continue
                }
                val partialLen = longestPartialTagSuffix(buf, OPEN_TAGS)
                val emitLen = buf.length - partialLen
                if (emitLen > 0) {
                    answerOut.append(buf.substring(0, emitLen))
                    pending.delete(0, emitLen)
                }
                break
            } else {
                val closeTag = activeCloseTag ?: "</think>"
                val closeTags = listOf(closeTag)
                val match = findEarliestTag(buf, closeTags)
                if (match != null) {
                    if (match.index > 0) thinkOut.append(buf.substring(0, match.index))
                    pending.delete(0, match.index + match.tag.length)
                    inThinkTag = false
                    activeCloseTag = null
                    continue
                }
                val partialLen = longestPartialTagSuffix(buf, closeTags)
                val emitLen = buf.length - partialLen
                if (emitLen > 0) {
                    thinkOut.append(buf.substring(0, emitLen))
                    pending.delete(0, emitLen)
                }
                break
            }
        }
        return ParsedStreamChunk(
            thinkingDelta = thinkOut.toString(),
            answerDelta = answerOut.toString(),
        )
    }

    /** Flushes any buffered trailing characters at end-of-stream so nothing is ever lost. */
    fun flush(): ParsedStreamChunk {
        if (pending.isEmpty()) return ParsedStreamChunk()
        val leftover = pending.toString()
        pending.clear()
        return if (inThinkTag) {
            ParsedStreamChunk(thinkingDelta = leftover)
        } else {
            ParsedStreamChunk(answerDelta = leftover)
        }
    }

    fun reset() {
        inThinkTag = false
        activeCloseTag = null
        pending.clear()
    }

    private data class TagMatch(val index: Int, val tag: String)

    private fun findEarliestTag(text: String, tags: List<String>): TagMatch? {
        var best: TagMatch? = null
        for (tag in tags) {
            val idx = text.indexOf(tag, ignoreCase = true)
            if (idx >= 0 && (best == null || idx < best.index)) {
                best = TagMatch(idx, tag)
            }
        }
        return best
    }

    private fun longestPartialTagSuffix(text: String, tags: List<String>): Int {
        var maxPartial = 0
        for (tag in tags) {
            val maxCheck = minOf(text.length, tag.length - 1)
            for (len in maxCheck downTo 1) {
                if (text.regionMatches(text.length - len, tag, 0, len, ignoreCase = true)) {
                    if (len > maxPartial) maxPartial = len
                    break
                }
            }
        }
        return maxPartial
    }

    companion object {
        private val OPEN_TAGS = listOf("<thinking>", "<think>")
    }
}
