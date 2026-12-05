package com.lamsa.agent.perception

/**
 * AppAgent-style Vision & Accessibility Grounding Engine.
 * Eliminates blind/random (x, y) model guesses by resolving exact UI node bounds
 * (from AccessibilityNodeInfo or ML Kit OCR blocks), computing exact geometric centers,
 * and verifying post-tap UI state transitions.
 */
object VisionGroundingEngine {

    data class UiNodeBounds(
        val id: String,
        val label: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val clickable: Boolean = true,
        val source: String = "accessibility",
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val centerX: Int get() = left + width / 2
        val centerY: Int get() = top + height / 2
        val isValid: Boolean get() = width > 0 && height > 0
    }

    data class GroundedTapTarget(
        val node: UiNodeBounds,
        val tapX: Int,
        val tapY: Int,
        val confidence: Float,
    )

    data class TapVerificationResult(
        val changed: Boolean,
        val addedLabels: List<String>,
        val removedLabels: List<String>,
        val summary: String,
    )

    /**
     * Resolves the exact center of the best matching UI node for [targetQuery].
     * Never invents arbitrary coordinates if no matching node bounds exist.
     */
    fun resolveExactTarget(
        nodes: List<UiNodeBounds>,
        targetQuery: String,
    ): GroundedTapTarget? {
        val needle = targetQuery.trim().lowercase()
        if (needle.isEmpty()) return null

        val scored = nodes
            .filter { it.isValid }
            .mapNotNull { node ->
                val text = node.label.trim().lowercase()
                val idLower = node.id.trim().lowercase()
                val score = when {
                    text == needle || idLower == needle -> 1.0f
                    text.startsWith(needle) -> 0.90f
                    text.contains(needle) || idLower.contains(needle) -> 0.80f
                    needle.split(Regex("\\s+")).all { tok -> tok.isNotBlank() && text.contains(tok) } -> 0.72f
                    else -> 0f
                }
                if (score <= 0f) null
                else {
                    val clickableBoost = if (node.clickable) 0.05f else 0f
                    GroundedTapTarget(
                        node = node,
                        tapX = node.centerX,
                        tapY = node.centerY,
                        confidence = (score + clickableBoost).coerceAtMost(1.0f),
                    )
                }
            }
            .sortedByDescending { it.confidence }

        return scored.firstOrNull()
    }

    /**
     * Post-tap Verify step: compares UI node labels before and after the tap to confirm
     * whether the screen actually transitioned.
     */
    fun verifyTapEffect(
        beforeNodes: List<UiNodeBounds>,
        afterNodes: List<UiNodeBounds>,
    ): TapVerificationResult {
        val beforeSet = beforeNodes.map { "${it.label}@${it.left},${it.top}" }.toSet()
        val afterSet = afterNodes.map { "${it.label}@${it.left},${it.top}" }.toSet()
        val added = (afterSet - beforeSet).map { it.substringBefore("@") }.filter { it.isNotBlank() }.distinct()
        val removed = (beforeSet - afterSet).map { it.substringBefore("@") }.filter { it.isNotBlank() }.distinct()
        val changed = beforeSet != afterSet
        val summary = if (changed) {
            "Verified UI change: +${added.size} added, -${removed.size} removed elements."
        } else {
            "No UI change detected after tap; target may need scrolling or an alternate clickable node."
        }
        return TapVerificationResult(changed, added, removed, summary)
    }

    /** Formats interactive UI/game buttons with exact bounds & tap centers for `analyze_game`. */
    fun formatInteractiveElementsReport(nodes: List<UiNodeBounds>, maxItems: Int = 25): String {
        val valid = nodes.filter { it.isValid }.take(maxItems)
        if (valid.isEmpty()) return "No interactive UI bounds captured yet."
        return valid.mapIndexed { idx, n ->
            "${idx + 1}. [${n.label.ifBlank { n.id }}] bounds=(${n.left},${n.top},${n.right},${n.bottom}) -> tap=(${n.centerX},${n.centerY}) clickable=${n.clickable} (${n.source})"
        }.joinToString("\n")
    }
}
