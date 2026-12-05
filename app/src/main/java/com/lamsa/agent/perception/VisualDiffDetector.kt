package com.lamsa.agent.perception

import kotlin.math.abs

/**
 * Fast frame-difference detector used by VerifierCritic to confirm whether a GUI/game action
 * visibly altered the screen.
 */
object VisualDiffDetector {
    fun changeRatio(before: ByteArray, after: ByteArray, sampleStride: Int = 16): Double {
        if (before.isEmpty() || after.isEmpty()) return if (before.contentEquals(after)) 0.0 else 1.0
        val len = minOf(before.size, after.size)
        val stride = sampleStride.coerceAtLeast(1)
        var total = 0
        var changed = 0
        var i = 0
        while (i < len) {
            total++
            if (abs(before[i].toInt() - after[i].toInt()) > 8) {
                changed++
            }
            i += stride
        }
        val sizeDiff = abs(before.size - after.size)
        if (sizeDiff > 0) {
            total += sizeDiff / stride + 1
            changed += sizeDiff / stride + 1
        }
        return if (total == 0) 0.0 else changed.toDouble() / total.toDouble()
    }

    fun hasMeaningfulChange(before: ByteArray, after: ByteArray, threshold: Double = 0.02): Boolean =
        changeRatio(before, after) >= threshold
}
