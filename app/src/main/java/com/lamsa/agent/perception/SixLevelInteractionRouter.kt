package com.lamsa.agent.perception

/**
 * 6-Level Graduated Interaction Router for Lamsa 2.0:
 * 1. Direct Intent / AppFunction (zero UI tapping)
 * 2. Accessibility Node Bounds (exact center)
 * 3. On-Device OCR Text Bounds
 * 4. Set-of-Mark Chessboard Grid (`A1`..`H10`)
 * 5. Auto-Zoom 2x Retry Crop
 * 6. Human Takeover (`hand_to_user`) for CAPTCHA/login or repeated misses
 */
enum class InteractionLevel(val tier: Int) {
    DIRECT_INTENT(1),
    ACCESSIBILITY_BOUNDS(2),
    OCR_BOUNDS(3),
    SET_OF_MARK_GRID(4),
    AUTO_ZOOM_2X(5),
    HUMAN_TAKEOVER(6),
}

data class InteractionPlan(
    val level: InteractionLevel,
    val tapX: Int? = null,
    val tapY: Int? = null,
    val zoomCrop: SetOfMarkGridEngine.ZoomCropWindow? = null,
    val reason: String,
)

object SixLevelInteractionRouter {

    fun route(
        directIntentAvailable: Boolean = false,
        requiresHumanAuthOrCaptcha: Boolean = false,
        accessibilityNodes: List<VisionGroundingEngine.UiNodeBounds> = emptyList(),
        ocrNodes: List<VisionGroundingEngine.UiNodeBounds> = emptyList(),
        targetLabel: String = "",
        fallbackGridCell: String? = null,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400,
        previousTapMissed: Boolean = false,
    ): InteractionPlan {
        if (requiresHumanAuthOrCaptcha) {
            return InteractionPlan(
                level = InteractionLevel.HUMAN_TAKEOVER,
                reason = "Sensitive login/CAPTCHA detected; handing control to user.",
            )
        }
        if (directIntentAvailable) {
            return InteractionPlan(
                level = InteractionLevel.DIRECT_INTENT,
                reason = "Direct Android Intent / AppFunction available; bypassing UI taps.",
            )
        }
        if (targetLabel.isNotBlank()) {
            VisionGroundingEngine.resolveExactTarget(accessibilityNodes, targetLabel)?.let { hit ->
                return InteractionPlan(
                    level = InteractionLevel.ACCESSIBILITY_BOUNDS,
                    tapX = hit.tapX,
                    tapY = hit.tapY,
                    reason = "Matched Accessibility node '${hit.node.label}' (confidence=${hit.confidence}).",
                )
            }
            VisionGroundingEngine.resolveExactTarget(ocrNodes, targetLabel)?.let { hit ->
                return InteractionPlan(
                    level = InteractionLevel.OCR_BOUNDS,
                    tapX = hit.tapX,
                    tapY = hit.tapY,
                    reason = "Matched OCR block '${hit.node.label}' (confidence=${hit.confidence}).",
                )
            }
        }
        if (!fallbackGridCell.isNullOrBlank()) {
            SetOfMarkGridEngine.cellToPixelCenter(fallbackGridCell, screenWidth, screenHeight)?.let { pt ->
                if (previousTapMissed) {
                    val crop = SetOfMarkGridEngine.computeAutoZoomCrop(pt, screenWidth, screenHeight, zoomFactor = 2.0f)
                    return InteractionPlan(
                        level = InteractionLevel.AUTO_ZOOM_2X,
                        tapX = pt.x,
                        tapY = pt.y,
                        zoomCrop = crop,
                        reason = "Previous tap missed; escalating to Auto-Zoom 2x around $fallbackGridCell.",
                    )
                }
                return InteractionPlan(
                    level = InteractionLevel.SET_OF_MARK_GRID,
                    tapX = pt.x,
                    tapY = pt.y,
                    reason = "Resolved Set-of-Mark grid cell $fallbackGridCell -> (${pt.x},${pt.y}).",
                )
            }
        }
        return InteractionPlan(
            level = InteractionLevel.HUMAN_TAKEOVER,
            reason = "No reliable target resolved across Levels 1-5; requesting user assistance.",
        )
    }
}
