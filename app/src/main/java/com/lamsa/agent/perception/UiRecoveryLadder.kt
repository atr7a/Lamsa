package com.lamsa.agent.perception

/**
 * Stage-3 UI ladder (spec §4): the ordered strategies a tap may fall back through, and the
 * `Observe→Identify→Rank→Select→Act→Wait→Verify→Recover` cycle with at most two attempts per strategy.
 *
 * Pure JVM: the device layer supplies what each level can do right now as a [LadderCapabilities]
 * snapshot; the ladder only decides the order and tracks attempts, so it is fully unit-testable.
 * L7 (virtual display) never runs unless its capability probe really succeeded.
 */
object UiRecoveryLadder {

    /** The strategy levels, in strict fallback order. */
    enum class Level(val id: String) {
        L1_INTENT("intent"),
        L2_ACCESSIBILITY("accessibility"),
        L3_IME("ime"),
        L4_VISION("vision"),
        L5_SHIZUKU("shizuku"),
        L6_WEBVIEW("webview_dom"),
        L7_VIRTUAL_DISPLAY("virtual_display"),
    }

    /** What the device layer reports as usable right now. */
    data class LadderCapabilities(
        val accessibilityConnected: Boolean,
        val imeShown: Boolean,
        val visionUsable: Boolean,
        val shizukuBound: Boolean,
        val webviewAvailable: Boolean,
        /** True only when the virtual-display capability probe actually passed on this device. */
        val virtualDisplayProbed: Boolean = false,
    )

    data class Attempt(val level: Level, val attemptNumber: Int)

    /** One planned step of the cycle. */
    data class Plan(val attempts: List<Attempt>, val recoverAfter: Level?)

    private val MAX_ATTEMPTS_PER_LEVEL = 2

    /**
     * The fallback order for one action on the current screen: every level the capabilities
     * allow, L1 first. L7 appears only when its probe passed; a missing Accessibility drops
     * L2 entirely (the vision level then takes over with screenshot grounding).
     */
    fun order(caps: LadderCapabilities): List<Level> = buildList {
        add(Level.L1_INTENT)
        if (caps.accessibilityConnected) add(Level.L2_ACCESSIBILITY)
        if (caps.imeShown) add(Level.L3_IME)
        if (caps.visionUsable) add(Level.L4_VISION)
        if (caps.shizukuBound) add(Level.L5_SHIZUKU)
        if (caps.webviewAvailable) add(Level.L6_WEBVIEW)
        if (caps.virtualDisplayProbed) add(Level.L7_VIRTUAL_DISPLAY)
    }

    /**
     * Plans the full recovery plan for one action: two attempts per allowed level, in order,
     * and the level to fall back *from* once everything failed (the ladder never exceeds two
     * attempts on the same strategy — a third identical attempt is a doom loop).
     */
    fun plan(caps: LadderCapabilities): Plan {
        val attempts = order(caps).flatMap { level ->
            (1..MAX_ATTEMPTS_PER_LEVEL).map { Attempt(level, it) }
        }
        return Plan(attempts, recoverAfter = attempts.lastOrNull()?.level)
    }

    /** The next attempt after [last] failed, or null when the ladder is exhausted. */
    fun nextAfter(last: Attempt?, caps: LadderCapabilities): Attempt? {
        val all = plan(caps).attempts
        if (last == null) return all.firstOrNull()
        val idx = all.indexOfFirst { it.level == last.level && it.attemptNumber == last.attemptNumber }
        if (idx < 0) return all.firstOrNull()
        return all.getOrNull(idx + 1)
    }

    /** The cycle's recovery verdict after every allowed attempt failed. */
    fun exhaustedMessage(action: String): String =
        "Recovery ladder exhausted for '$action': Intent, " +
            "Accessibility, IME, vision, Shizuku and WebView strategies all failed. " +
            "Report honestly what was verified instead of retrying."
}
