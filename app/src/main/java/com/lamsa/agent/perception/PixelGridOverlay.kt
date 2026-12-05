package com.lamsa.agent.perception

import kotlin.math.roundToInt

/**
 * UI-TARS-style 0..1000 normalized coordinate system and 10x10 visual grid mapper.
 */
object PixelGridOverlay {
    const val SCALE = 1000

    fun normalizedToPixel(nx: Int, ny: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        val clampedX = nx.coerceIn(0, SCALE)
        val clampedY = ny.coerceIn(0, SCALE)
        val px = ((clampedX / SCALE.toDouble()) * screenWidth).roundToInt().coerceIn(0, (screenWidth - 1).coerceAtLeast(0))
        val py = ((clampedY / SCALE.toDouble()) * screenHeight).roundToInt().coerceIn(0, (screenHeight - 1).coerceAtLeast(0))
        return px to py
    }

    fun pixelToNormalized(px: Int, py: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        if (screenWidth <= 0 || screenHeight <= 0) return 0 to 0
        val nx = ((px.toDouble() / screenWidth) * SCALE).roundToInt().coerceIn(0, SCALE)
        val ny = ((py.toDouble() / screenHeight) * SCALE).roundToInt().coerceIn(0, SCALE)
        return nx to ny
    }

    fun gridCellLabel(nx: Int, ny: Int): String {
        val col = (nx.coerceIn(0, 999) / 100)
        val row = (ny.coerceIn(0, 999) / 100) + 1
        val colChar = ('A'.code + col).toChar()
        return "$colChar$row"
    }
}
