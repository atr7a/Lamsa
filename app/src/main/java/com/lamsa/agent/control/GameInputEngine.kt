package com.lamsa.agent.control

data class TouchWaypoint(val x: Int, val y: Int, val delayMs: Long)

/**
 * High-frequency tap, continuous swipe, and multi-touch gesture planner for games and Canvas UIs.
 */
object GameInputEngine {
    fun buildBurstTaps(x: Int, y: Int, count: Int, intervalMs: Long = 60L): List<TouchWaypoint> {
        val safeCount = count.coerceIn(1, 30)
        val safeInterval = intervalMs.coerceIn(20L, 1000L)
        return (0 until safeCount).map { idx -> TouchWaypoint(x, y, idx * safeInterval) }
    }

    fun buildSmoothSwipe(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long = 240L,
        steps: Int = 8,
    ): List<TouchWaypoint> {
        val n = steps.coerceIn(2, 40)
        val dt = durationMs.coerceIn(40L, 3000L) / n
        return (0..n).map { i ->
            val t = i.toDouble() / n.toDouble()
            val x = (startX + (endX - startX) * t).toInt()
            val y = (startY + (endY - startY) * t).toInt()
            TouchWaypoint(x, y, i * dt)
        }
    }
}
