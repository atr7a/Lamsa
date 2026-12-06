package com.lamsa.agent.control

import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ToolCapability

enum class InteractionLevel(val level: Int, val label: String) {
    DIRECT_INTENT_OR_APP_FUNCTION(1, "Direct Intent / AppFunctions / Deep Link"),
    ACCESSIBILITY_NODE_ACTION(2, "AccessibilityNodeInfo + ACTION_CLICK (ancestor climb & stale-node drop)"),
    GESTURE_DISPATCH(3, "GestureDescription on visible bounds"),
    HYBRID_VISION_SOM_OCR(4, "Hybrid Vision (Set-of-Mark 0..1000 + AutoZoom 2x + ML Kit OCR + Visual Diff)"),
    SHIZUKU_SHELL(5, "Shizuku Power Shell (input / am / pm)"),
    WEB_AUTOMATION_BRIDGE(6, "Web Automation (WebView JS Bridge / Playwright MCP)"),
}

data class NormalizedBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val screenWidth: Int,
    val screenHeight: Int,
) {
    /** Set-of-Mark normalized 0..1000 center X coordinate. */
    val somCenterX: Int
        get() = if (screenWidth <= 0) 0 else (((left + right) / 2.0 / screenWidth) * 1000.0).toInt().coerceIn(0, 1000)

    /** Set-of-Mark normalized 0..1000 center Y coordinate. */
    val somCenterY: Int
        get() = if (screenHeight <= 0) 0 else (((top + bottom) / 2.0 / screenHeight) * 1000.0).toInt().coerceIn(0, 1000)

    /** Converts a 0..1000 Set-of-Mark coordinate back to pixel space. */
    fun fromSomPoint(somX: Int, somY: Int): Pair<Int, Int> {
        val px = ((somX.coerceIn(0, 1000) / 1000.0) * screenWidth).toInt()
        val py = ((somY.coerceIn(0, 1000) / 1000.0) * screenHeight).toInt()
        return px to py
    }

    /** AutoZoom 2x crop box centered on the target bounds for high-precision grounding. */
    fun autoZoom2xRegion(): IntArray {
        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        val halfW = (screenWidth / 4).coerceAtLeast(1)
        val halfH = (screenHeight / 4).coerceAtLeast(1)
        val l = (cx - halfW).coerceIn(0, (screenWidth - 1).coerceAtLeast(0))
        val t = (cy - halfH).coerceIn(0, (screenHeight - 1).coerceAtLeast(0))
        val r = (cx + halfW).coerceIn(l + 1, screenWidth.coerceAtLeast(l + 1))
        val b = (cy + halfH).coerceIn(t + 1, screenHeight.coerceAtLeast(t + 1))
        return intArrayOf(l, t, r, b)
    }
}

data class InteractionNodeCandidate(
    val nodeId: String,
    val label: String,
    val clickable: Boolean,
    val clickableAncestorId: String? = null,
    val bounds: NormalizedBounds,
    val capturedScreenHash: Int,
)

data class InteractionRequest(
    val goal: String,
    val targetLabel: String? = null,
    val deepLinkOrIntentUri: String? = null,
    val webUrlOrJs: String? = null,
    val nodeCandidate: InteractionNodeCandidate? = null,
    val expectedScreenHash: Int? = null,
    val allowShizuku: Boolean = true,
)

data class LevelAttemptOutcome(
    val level: InteractionLevel,
    val succeeded: Boolean,
    val detail: String,
    val verifiedStateChanged: Boolean = false,
)

data class SixLevelRouteResult(
    val ok: Boolean,
    val winningLevel: InteractionLevel?,
    val verifiedAfterAction: Boolean,
    val attempts: List<LevelAttemptOutcome>,
    val summary: String,
)

/**
 * 6-Level Smart Interaction & Device Control Router with post-action verification:
 *
 * 1. Direct Intents / AppFunctions / Deep Links (fastest, most reliable)
 * 2. AccessibilityNodeInfo + ACTION_CLICK (climbs to clickable ancestor; drops stale nodes if screen hash changed)
 * 3. GestureDescription (`dispatchGesture`) on visible bounds
 * 4. Hybrid Vision (Set-of-Mark 0..1000 + AutoZoom 2x + ML Kit OCR + Visual Diff)
 * 5. Shizuku (`input`, `am`, `pm`, advanced file ops — strictly gated by `ToolCapability.SHIZUKU_POWER`)
 * 6. Web Automation (WebView JS bridge / Playwright MCP)
 */
class SixLevelInteractionRouter(
    private val gateProvider: () -> CapabilityAccessGate = { CapabilityAccessGate.DENY_ALL },
    private val currentScreenHashProvider: suspend () -> Int = { 0 },
    private val level1DirectIntent: (suspend (InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val level2AccessibilityClick: (suspend (targetNodeId: String, request: InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val level3GestureTap: (suspend (x: Int, y: Int, request: InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val level4HybridVision: (suspend (somX: Int, somY: Int, zoomBox: IntArray?, request: InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val level5Shizuku: (suspend (InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val level6WebAutomation: (suspend (InteractionRequest) -> Pair<Boolean, String>)? = null,
    private val postActionVerifier: (suspend (beforeHash: Int, afterHash: Int, level: InteractionLevel) -> Boolean)? = null,
) {
    suspend fun execute(request: InteractionRequest): SixLevelRouteResult {
        val attempts = ArrayList<LevelAttemptOutcome>()
        val beforeHash = currentScreenHashProvider()

        suspend fun verify(level: InteractionLevel): Boolean {
            val afterHash = currentScreenHashProvider()
            val custom = postActionVerifier
            return custom?.invoke(beforeHash, afterHash, level) ?: (afterHash != beforeHash)
        }

        // Level 1: Direct Intents / AppFunctions / Deep Links
        val l1 = level1DirectIntent
        if (!request.deepLinkOrIntentUri.isNullOrBlank() && l1 != null) {
            val (ok, detail) = runCatching { l1.invoke(request) }
                .getOrElse { false to "Level 1 error: ${it.message}" }
            val verified = if (ok) verify(InteractionLevel.DIRECT_INTENT_OR_APP_FUNCTION) else false
            attempts += LevelAttemptOutcome(InteractionLevel.DIRECT_INTENT_OR_APP_FUNCTION, ok, detail, verified)
            if (ok) {
                return finish(InteractionLevel.DIRECT_INTENT_OR_APP_FUNCTION, verified, attempts, detail)
            }
        }

        // Level 2: AccessibilityNodeInfo + ACTION_CLICK (with clickable-ancestor climb & stale-node drop)
        val candidate = request.nodeCandidate
        val l2 = level2AccessibilityClick
        if (candidate != null && l2 != null) {
            val liveHash = currentScreenHashProvider()
            val expected = request.expectedScreenHash ?: candidate.capturedScreenHash
            if (expected != 0 && liveHash != 0 && liveHash != expected) {
                attempts += LevelAttemptOutcome(
                    level = InteractionLevel.ACCESSIBILITY_NODE_ACTION,
                    succeeded = false,
                    detail = "Dropped stale AccessibilityNodeInfo '${candidate.nodeId}' (screen hash changed $expected -> $liveHash).",
                )
            } else {
                val targetId = if (candidate.clickable) {
                    candidate.nodeId
                } else {
                    candidate.clickableAncestorId
                }
                if (targetId != null) {
                    val (ok, detail) = runCatching { l2.invoke(targetId, request) }
                        .getOrElse { false to "Level 2 error: ${it.message}" }
                    val verified = if (ok) verify(InteractionLevel.ACCESSIBILITY_NODE_ACTION) else false
                    attempts += LevelAttemptOutcome(InteractionLevel.ACCESSIBILITY_NODE_ACTION, ok, detail, verified)
                    if (ok) {
                        return finish(InteractionLevel.ACCESSIBILITY_NODE_ACTION, verified, attempts, detail)
                    }
                } else {
                    attempts += LevelAttemptOutcome(
                        level = InteractionLevel.ACCESSIBILITY_NODE_ACTION,
                        succeeded = false,
                        detail = "Node '${candidate.nodeId}' and ancestors are not clickable; escalating to GestureDescription.",
                    )
                }
            }
        }

        // Level 3: GestureDescription on visible bounds
        val l3 = level3GestureTap
        if (candidate != null && l3 != null) {
            val b = candidate.bounds
            val cx = (b.left + b.right) / 2
            val cy = (b.top + b.bottom) / 2
            val (ok, detail) = runCatching { l3.invoke(cx, cy, request) }
                .getOrElse { false to "Level 3 error: ${it.message}" }
            val verified = if (ok) verify(InteractionLevel.GESTURE_DISPATCH) else false
            attempts += LevelAttemptOutcome(InteractionLevel.GESTURE_DISPATCH, ok, detail, verified)
            if (ok) {
                return finish(InteractionLevel.GESTURE_DISPATCH, verified, attempts, detail)
            }
        }

        // Level 4: Hybrid Vision (Set-of-Mark 0..1000 + AutoZoom 2x + ML Kit OCR + Visual Diff)
        val l4 = level4HybridVision
        if (l4 != null) {
            val b = candidate?.bounds
            val somX = b?.somCenterX ?: 500
            val somY = b?.somCenterY ?: 500
            val zoomBox = b?.autoZoom2xRegion()
            val (ok, detail) = runCatching { l4.invoke(somX, somY, zoomBox, request) }
                .getOrElse { false to "Level 4 error: ${it.message}" }
            val verified = if (ok) verify(InteractionLevel.HYBRID_VISION_SOM_OCR) else false
            attempts += LevelAttemptOutcome(InteractionLevel.HYBRID_VISION_SOM_OCR, ok, detail, verified)
            if (ok) {
                return finish(InteractionLevel.HYBRID_VISION_SOM_OCR, verified, attempts, detail)
            }
        }

        // Level 5: Shizuku (strictly gated by SHIZUKU_POWER capability)
        val l5 = level5Shizuku
        if (request.allowShizuku && l5 != null) {
            if (!gateProvider().isEnabled(ToolCapability.SHIZUKU_POWER)) {
                attempts += LevelAttemptOutcome(
                    level = InteractionLevel.SHIZUKU_SHELL,
                    succeeded = false,
                    detail = gateProvider().denialMessage(ToolCapability.SHIZUKU_POWER),
                )
            } else {
                val (ok, detail) = runCatching { l5.invoke(request) }
                    .getOrElse { false to "Level 5 error: ${it.message}" }
                val verified = if (ok) verify(InteractionLevel.SHIZUKU_SHELL) else false
                attempts += LevelAttemptOutcome(InteractionLevel.SHIZUKU_SHELL, ok, detail, verified)
                if (ok) {
                    return finish(InteractionLevel.SHIZUKU_SHELL, verified, attempts, detail)
                }
            }
        }

        // Level 6: Web Automation (WebView JS bridge / Playwright MCP)
        val l6 = level6WebAutomation
        if (!request.webUrlOrJs.isNullOrBlank() && l6 != null) {
            val (ok, detail) = runCatching { l6.invoke(request) }
                .getOrElse { false to "Level 6 error: ${it.message}" }
            val verified = if (ok) verify(InteractionLevel.WEB_AUTOMATION_BRIDGE) else false
            attempts += LevelAttemptOutcome(InteractionLevel.WEB_AUTOMATION_BRIDGE, ok, detail, verified)
            if (ok) {
                return finish(InteractionLevel.WEB_AUTOMATION_BRIDGE, verified, attempts, detail)
            }
        }

        return SixLevelRouteResult(
            ok = false,
            winningLevel = null,
            verifiedAfterAction = false,
            attempts = attempts,
            summary = "All attempted interaction levels failed (${attempts.size} attempt(s)): " +
                attempts.joinToString(" | ") { "L${it.level.level}: ${it.detail}" },
        )
    }

    private fun finish(
        level: InteractionLevel,
        verified: Boolean,
        attempts: List<LevelAttemptOutcome>,
        detail: String,
    ): SixLevelRouteResult = SixLevelRouteResult(
        ok = true,
        winningLevel = level,
        verifiedAfterAction = verified,
        attempts = attempts,
        summary = "Succeeded at Level ${level.level} (${level.label}) [verified=$verified]: $detail",
    )
}
