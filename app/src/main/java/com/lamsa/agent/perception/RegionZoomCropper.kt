package com.lamsa.agent.perception

import kotlin.math.roundToInt

data class CropRegion(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val zoomFactor: Float = 2.0f,
)

/**
 * Computes a 2x zoomed crop window around a target normalized coordinate (0..1000)
 * and maps refined coordinates inside the zoomed crop back to full-screen pixels.
 */
object RegionZoomCropper {
    fun computeCrop(
        centerNx: Int,
        centerNy: Int,
        screenWidth: Int,
        screenHeight: Int,
        zoomFactor: Float = 2.0f,
    ): CropRegion {
        val z = zoomFactor.coerceIn(1.5f, 4.0f)
        val cropW = (screenWidth / z).roundToInt().coerceIn(1, screenWidth)
        val cropH = (screenHeight / z).roundToInt().coerceIn(1, screenHeight)
        val (cx, cy) = PixelGridOverlay.normalizedToPixel(centerNx, centerNy, screenWidth, screenHeight)
        val left = (cx - cropW / 2).coerceIn(0, (screenWidth - cropW).coerceAtLeast(0))
        val top = (cy - cropH / 2).coerceIn(0, (screenHeight - cropH).coerceAtLeast(0))
        return CropRegion(left, top, cropW, cropH, z)
    }

    fun mapCropPointToFullScreen(crop: CropRegion, cropNx: Int, cropNy: Int): Pair<Int, Int> {
        val (localX, localY) = PixelGridOverlay.normalizedToPixel(cropNx, cropNy, crop.width, crop.height)
        return (crop.left + localX) to (crop.top + localY)
    }
}
