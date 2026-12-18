package com.lamsa.agent.models

/**
 * Honest discovery states for live provider/model probing.
 * Never fabricates models or reports available when unreachable.
 */
enum class ProviderDiscoveryStatus(val wireName: String) {
    UNKNOWN("unknown"),
    AVAILABLE("available"),
    UNAVAILABLE("unavailable"),
}

data class ProviderDiscoveryResult(
    val providerId: String,
    val status: ProviderDiscoveryStatus,
    val models: List<String> = emptyList(),
    val checkedAtMs: Long = 0L,
    val detail: String = "",
)

/**
 * Automatic live provider/model discovery coordinator meant to run on app open
 * and periodic refresh cycles. Network fetching is injected so discovery behavior
 * and honest failure degradation remain fully testable on JVM.
 */
class LiveProviderDiscovery(
    private val presets: List<ModelProviderPreset> = ProviderCatalog.presets,
    private val refreshIntervalMs: Long = DEFAULT_REFRESH_INTERVAL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val cache = linkedMapOf<String, ProviderDiscoveryResult>()
    private var lastRefreshAtMs: Long = 0L

    fun snapshot(): Map<String, ProviderDiscoveryResult> =
        presets.associate { preset ->
            preset.id to (cache[preset.id] ?: ProviderDiscoveryResult(
                providerId = preset.id,
                status = ProviderDiscoveryStatus.UNKNOWN,
            ))
        }

    fun shouldRefresh(): Boolean =
        lastRefreshAtMs == 0L || (now() - lastRefreshAtMs) >= refreshIntervalMs

    fun refreshIfDue(
        fetcher: (ModelProviderPreset) -> Result<List<String>>,
    ): Map<String, ProviderDiscoveryResult> {
        if (!shouldRefresh()) return snapshot()
        return refreshNow(fetcher)
    }

    fun refreshNow(
        fetcher: (ModelProviderPreset) -> Result<List<String>>,
    ): Map<String, ProviderDiscoveryResult> {
        val checkedAt = now()
        for (preset in presets) {
            val outcome = runCatching { fetcher(preset) }.getOrElse { Result.failure(it) }
            val result = outcome.fold(
                onSuccess = { models ->
                    val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (clean.isEmpty()) {
                        ProviderDiscoveryResult(
                            providerId = preset.id,
                            status = ProviderDiscoveryStatus.UNAVAILABLE,
                            models = emptyList(),
                            checkedAtMs = checkedAt,
                            detail = "No models returned by provider.",
                        )
                    } else {
                        ProviderDiscoveryResult(
                            providerId = preset.id,
                            status = ProviderDiscoveryStatus.AVAILABLE,
                            models = clean,
                            checkedAtMs = checkedAt,
                        )
                    }
                },
                onFailure = { err ->
                    ProviderDiscoveryResult(
                        providerId = preset.id,
                        status = ProviderDiscoveryStatus.UNAVAILABLE,
                        models = emptyList(),
                        checkedAtMs = checkedAt,
                        detail = err.message?.take(160).orEmpty().ifBlank { "Provider unreachable." },
                    )
                },
            )
            cache[preset.id] = result
        }
        lastRefreshAtMs = checkedAt
        return snapshot()
    }

    companion object {
        const val DEFAULT_REFRESH_INTERVAL_MS = 15 * 60 * 1000L
    }
}
