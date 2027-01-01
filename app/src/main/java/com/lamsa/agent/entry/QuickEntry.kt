package com.lamsa.agent.entry

/**
 * Pure rules behind the fast entry points (text selection, the tile, and the accessibility button).
 * Nothing here touches Android, so the rules are unit-tested directly.
 */
object QuickEntry {
    /** The same limit [com.lamsa.agent.widget.WidgetLinks] enforces on prompts. */
    const val MAX_CHARS = 1_000

    /**
     * The prompt a selected text becomes: whitespace collapsed, trimmed, cut to [MAX_CHARS]; null when the
     * selection carries nothing usable. It only pre-fills the ask sheet — nothing is sent by itself.
     */
    fun entryPrompt(selected: String?): String? {
        val text = selected?.replace(Regex("\\s+"), " ")?.trim()
        return text?.takeIf { it.isNotEmpty() }?.take(MAX_CHARS)
    }
}
