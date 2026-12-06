package com.lamsa.agent.perception

/**
 * Set-of-Mark Chessboard Grid + Auto-Zoom 2x coordinate engine.
 * Replaces blind (x, y) guessing in games and custom-rendered UIs:
 * - Divides any screen into labeled cells (`A1`..`H10`)
 * - Converts cell labels (`D6`) directly into exact pixel centers
 * - Computes a 2x zoomed crop window around any missed cell for instant second-try accuracy
 */
object SetOfMarkGridEngine {

    const val DEFAULT_COLS = 8 // A..H
    const val DEFAULT_ROWS = 10 // 1..10

    data class PixelPoint(val x: Int, val y: Int)

    data class ZoomCropWindow(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /**
     * Converts a Set-of-Mark cell label (e.g. "D6", "A1", "H10") to exact screen pixel center.
     */
    fun cellToPixelCenter(
        cellLabel: String,
        screenWidth: Int,
        screenHeight: Int,
        cols: Int = DEFAULT_COLS,
        rows: Int = DEFAULT_ROWS,
    ): PixelPoint? {
        val clean = cellLabel.trim().uppercase()
        if (clean.length < 2 || screenWidth <= 0 || screenHeight <= 0) return null
        val colChar = clean[0]
        val colIdx = colChar - 'A'
        val rowNum = clean.substring(1).toIntOrNull() ?: return null
        val rowIdx = rowNum - 1
        if (colIdx !in 0 until cols || rowIdx !in 0 until rows) return null

        val cellW = screenWidth.toFloat() / cols
        val cellH = screenHeight.toFloat() / rows
        val cx = ((colIdx + 0.5f) * cellW).toInt().coerceIn(0, screenWidth - 1)
        val cy = ((rowIdx + 0.5f) * cellH).toInt().coerceIn(0, screenHeight - 1)
        return PixelPoint(cx, cy)
    }

    /**
     * Computes a 2x Auto-Zoom crop window centered on [center] for millimeter-accurate retry
     * when a post-tap verification detects no screen change.
     */
    fun computeAutoZoomCrop(
        center: PixelPoint,
        screenWidth: Int,
        screenHeight: Int,
        zoomFactor: Float = 2.0f,
    ): ZoomCropWindow {
        val cropW = (screenWidth / zoomFactor).toInt().coerceAtLeast(1)
        val cropH = (screenHeight / zoomFactor).toInt().coerceAtLeast(1)
        val left = (center.x - cropW / 2).coerceIn(0, (screenWidth - cropW).coerceAtLeast(0))
        val top = (center.y - cropH / 2).coerceIn(0, (screenHeight - cropH).coerceAtLeast(0))
        return ZoomCropWindow(
            left = left,
            top = top,
            right = (left + cropW).coerceAtMost(screenWidth),
            bottom = (top + cropH).coerceAtMost(screenHeight),
        )
    }
}
