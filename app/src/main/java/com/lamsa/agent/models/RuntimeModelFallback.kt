package com.lamsa.agent.models

/**
 * OpenCode-style automatic runtime model fallback chain with cooldown & auto-recovery.
 * When a model returns HTTP 429 (rate limited) or transient 5xx, transparently rotates to the
 * next available backup model without dropping conversation or tool history.
 */
class RuntimeModelFallback(
    private val fallbackChain: List<String> = DEFAULT_FREE_VISION_CHAIN,
    private val cooldownMs: Long = 60_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val cooldownUntil = mutableMapOf<String, Long>()

    fun recordFailure(modelId: String, httpCode: Int) {
        if (httpCode == 429 || httpCode in 500..599) {
            cooldownUntil[modelId] = clock() + cooldownMs
        }
    }

    fun selectActiveModel(preferredModel: String): String {
        val now = clock()
        val candidates = buildList {
            if (preferredModel.isNotBlank()) add(preferredModel)
            fallbackChain.forEach { if (it !in this) add(it) }
        }
        return candidates.firstOrNull { id ->
            val until = cooldownUntil[id] ?: 0L
            now >= until
        } ?: candidates.first()
    }

    fun isInCooldown(modelId: String): Boolean {
        val until = cooldownUntil[modelId] ?: return false
        return clock() < until
    }

    companion object {
        val DEFAULT_FREE_VISION_CHAIN = listOf(
            "nvidia/nemotron-3.5-super-vl:free",
            "google/gemma-4-31b-it:free",
            "google/gemma-4-26b-a4b-it:free",
            "particle-ai/particle-1:free",
        )
    }
}
