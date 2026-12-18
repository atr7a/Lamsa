package com.lamsa.agent.memory

/**
 * Review lifecycle for hybrid memory persistence:
 * non-sensitive facts may be auto-saved with a visible review/undo prompt,
 * while secrets are strictly blocked and never written to SQLite.
 */
enum class MemoryReviewStatus(val wireName: String) {
    PENDING_REVIEW("pending_review"),
    CONFIRMED("confirmed"),
    UNDONE("undone"),
}

enum class MemorySaveOutcome {
    SAVED_AUTO_REVIEWABLE,
    BLOCKED_SECRET,
    SKIPPED_EMPTY,
}

data class MemorySaveDecision(
    val outcome: MemorySaveOutcome,
    val reviewStatus: MemoryReviewStatus? = null,
    val autoSaved: Boolean = false,
    val reason: String = "",
    val canUndo: Boolean = false,
)

/**
 * Hybrid memory guard enforcing strict secret exclusion on top of [MemorySecrets]
 * plus additional token/key patterns, while permitting non-sensitive auto-saves
 * with explicit review/undo metadata.
 */
object HybridMemoryGuard {
    private val extraSecretPatterns = listOf(
        Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""ghp_[A-Za-z0-9]{16,}"""),
        Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
        Regex("""(?i)bearer\s+[A-Za-z0-9._\-]{16,}"""),
    )

    fun evaluateAutoSave(candidate: String): MemorySaveDecision {
        val clean = candidate.trim()
        if (clean.isEmpty()) {
            return MemorySaveDecision(
                outcome = MemorySaveOutcome.SKIPPED_EMPTY,
                reason = "Empty memory candidate skipped.",
            )
        }
        val secretRefusal = MemorySecrets.refusal(clean)
            ?: if (extraSecretPatterns.any { it.containsMatchIn(clean) }) {
                "Not remembered: it contains an API key or access token. Secrets are never stored in memory."
            } else {
                null
            }
        if (secretRefusal != null) {
            return MemorySaveDecision(
                outcome = MemorySaveOutcome.BLOCKED_SECRET,
                reason = secretRefusal,
            )
        }
        return MemorySaveDecision(
            outcome = MemorySaveOutcome.SAVED_AUTO_REVIEWABLE,
            reviewStatus = MemoryReviewStatus.PENDING_REVIEW,
            autoSaved = true,
            reason = "Saved automatically for quick review; tap undo to remove.",
            canUndo = true,
        )
    }
}
