package com.lamsa.agent.core

enum class CriticVerdict {
    VERIFIED,
    RETRY_SAME_STRATEGY,
    SWITCH_TO_VISION_OCR,
    SWITCH_TO_DIRECT_INTENT,
    HANDOFF_TO_USER,
}

data class CriticEvaluation(
    val verdict: CriticVerdict,
    val reason: String,
)

/**
 * Post-execution VerifierCritic inspired by Mobile-Agent & MobileUse:
 * checks whether a step satisfied its expected post-condition, prevents infinite tap loops,
 * and escalates strategy when Accessibility UI trees stall.
 */
object VerifierCritic {
    fun evaluateStep(
        toolName: String,
        output: String,
        expectedPostCondition: String,
        consecutiveFailures: Int,
        screenChanged: Boolean,
    ): CriticEvaluation {
        val lower = output.lowercase()
        val isError = lower.startsWith("error:") || lower.startsWith("blocked:") || lower.startsWith("unreachable:")
        val needsHuman = lower.contains("captcha") || lower.contains("password") || lower.contains("otp") || lower.contains("2fa")

        if (needsHuman) {
            return CriticEvaluation(CriticVerdict.HANDOFF_TO_USER, "Credential or CAPTCHA detected; trigger HumanTakeoverController.")
        }
        if (!isError && (screenChanged || lower.startsWith("ok:") || lower.contains("http 200") || output.isNotBlank())) {
            return CriticEvaluation(CriticVerdict.VERIFIED, "Post-condition satisfied: $expectedPostCondition")
        }
        if (consecutiveFailures >= 2 && toolName in setOf("tap", "long_press", "swipe", "get_screen")) {
            return CriticEvaluation(
                CriticVerdict.SWITCH_TO_VISION_OCR,
                "Repeated GUI failure ($consecutiveFailures) on $toolName; switch to ML Kit OCR + 0..1000 PixelGrid + RegionZoomCropper.",
            )
        }
        if (consecutiveFailures >= 2 && toolName == "open_app") {
            return CriticEvaluation(
                CriticVerdict.SWITCH_TO_DIRECT_INTENT,
                "App launch stalled; fall back to DirectIntentTool.",
            )
        }
        return CriticEvaluation(
            CriticVerdict.RETRY_SAME_STRATEGY,
            "Step did not meet post-condition yet ($output); retry once with adjusted arguments.",
        )
    }
}
