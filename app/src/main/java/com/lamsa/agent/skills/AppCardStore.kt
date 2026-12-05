package com.lamsa.agent.skills

import java.util.concurrent.ConcurrentHashMap

data class AppCard(
    val packageName: String,
    val appName: String,
    val preferredEntryIntent: String? = null,
    val knownShortcuts: Map<String, String> = emptyMap(),
    val notes: String = "",
)

/**
 * Stores learned app navigation cards (AppAgent / DroidRun / AutoDroid) so Lamsa reuses
 * proven shortcuts instead of exploring apps from scratch.
 */
class AppCardStore {
    private val cards = ConcurrentHashMap<String, AppCard>()

    fun put(card: AppCard) {
        cards[card.packageName] = card
    }

    fun get(packageName: String): AppCard? = cards[packageName]

    fun all(): List<AppCard> = cards.values.sortedBy { it.appName }
}

data class SkillMatch(
    val skillId: String,
    val score: Int,
)

/**
 * Lightweight local SkillRouter (mobileClaw-inspired) matching user intents to installed Lamsa skills.
 */
object SkillRouter {
    private val builtInSkills: Map<String, Set<String>> = mapOf(
        "lan_router_admin" to setOf("router", "192.168", "wifi", "channel", "راوتر", "واي فاي", "مودم"),
        "file_workbench" to setOf("zip", "unzip", "extract", "regex", "duplicate", "ملف", "ضغط", "مكرر"),
        "notification_triage" to setOf("notification", "otp", "reply", "إشعار", "اشعار", "رمز"),
        "routine_profiles" to setOf("routine", "sleep", "focus", "gaming", "روتين", "نوم", "تركيز", "ألعاب"),
        "visual_game_control" to setOf("game", "screen", "ocr", "shizuku", "لعبة", "شاشة", "ترجم"),
    )

    fun match(userRequest: String): SkillMatch? {
        val q = userRequest.lowercase()
        return builtInSkills
            .map { (id, keys) -> SkillMatch(id, keys.count { q.contains(it) }) }
            .filter { it.score > 0 }
            .maxByOrNull { it.score }
    }
}
