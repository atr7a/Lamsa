package com.lamsa.agent.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What a resolved model is used for; each purpose filters the catalog's supported methods. */
enum class BestModelPurpose(val method: String) {
    TEXT("generateContent"),
    LIVE_VOICE("bidiGenerateContent"),
}

/** One entry of the provider's `/v1beta/models` catalog. */
data class ModelCatalogEntry(val name: String, val supportedMethods: List<String>)

/** Parses the `models` list of a Generative Language catalog response. */
object BestModelCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(body: String): List<ModelCatalogEntry> {
        val root = try {
            json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            return emptyList()
        }
        val models = root["models"]?.jsonArray ?: return emptyList()
        return models.mapNotNull { element ->
            val obj = try {
                element.jsonObject
            } catch (e: Exception) {
                return@mapNotNull null
            }
            val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val methods = obj["supportedGenerationMethods"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?: emptyList()
            ModelCatalogEntry(name, methods)
        }
    }
}

/**
 * Picks the best model for a purpose from the account's own catalog, without any hard-coded model
 * name: the highest version number wins, then the category (flash over pro for everyday speed),
 * and preview/experimental/legacy/tts/image entries are only used when nothing else remains.
 */
object BestModelPicker {
    private val VERSION = Regex("""(\d+(?:[.-]\d+)*)""")
    private val EXCLUDED = listOf("preview", "exp", "legacy", "tts", "image", "embedding", "aqa", "learnlm")

    /** The model id without the `models/` prefix. */
    fun id(entry: ModelCatalogEntry): String = entry.name.removePrefix("models/")

    fun eligible(entries: List<ModelCatalogEntry>, purpose: BestModelPurpose): List<ModelCatalogEntry> =
        entries.filter { purpose.method in it.supportedMethods }

    fun pick(entries: List<ModelCatalogEntry>, purpose: BestModelPurpose): String? {
        var candidates = eligible(entries, purpose)
        if (candidates.isEmpty()) return null
        val preferred = candidates.filter { entry -> EXCLUDED.none { id(entry).contains(it, ignoreCase = true) } }
        if (preferred.isNotEmpty()) candidates = preferred
        return candidates
            .map { entry -> Triple(entry, versionOf(id(entry)), category(id(entry))) }
            .sortedWith(
                compareByDescending<Triple<ModelCatalogEntry, List<Int>, String>> { it.second.firstOrNull() ?: 0 }
                    .thenByDescending { it.second.drop(1).firstOrNull() ?: 0 }
                    .thenBy { if (it.third == "flash") 0 else 1 }
                    .thenBy { id(it.first) },
            )
            .first()
            .let { id(it.first) }
    }

    private fun versionOf(id: String): List<Int> =
        VERSION.find(id)?.value?.split('.', '-')?.mapNotNull { it.toIntOrNull() } ?: emptyList()

    private fun category(id: String): String = when {
        id.contains("pro", ignoreCase = true) -> "pro"
        id.contains("flash", ignoreCase = true) -> "flash"
        else -> id.lowercase()
    }
}

/**
 * Resolves the best model from the account's live catalog. [fetch] performs the HTTPS GET (with the
 * key attached by the caller); [nowMs] lets tests age the daily re-check. The outcome carries the
 * reason when nothing usable was found — failures are never silent.
 */
class BestModelResolver(
    private val fetch: suspend (String) -> String,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    data class Outcome(val model: String?, val reason: String?, val checkedAt: Long)

    companion object {
        const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }

    /**
     * A fresh resolution, or (within [DAY_MS]) the cached choice when [cached] holds one and the
     * fetch cannot be performed. A [manual] override always wins without any call.
     */
    suspend fun best(
        apiKey: String,
        purpose: BestModelPurpose,
        manual: String? = null,
        cached: Pair<String, Long>? = null,
    ): Outcome {
        if (!manual.isNullOrBlank()) return Outcome(manual, null, cached?.second ?: 0L)
        if (apiKey.isBlank()) return Outcome(null, "No API key", 0L)
        return try {
            val body = fetch(ENDPOINT)
            val entries = BestModelCatalog.parse(body)
            val picked = BestModelPicker.pick(entries, purpose)
            if (picked != null) {
                Outcome(picked, null, nowMs())
            } else {
                val fallback = cached?.takeIf { nowMs() - it.second < DAY_MS }
                fallback?.let { Outcome(it.first, null, it.second) }
                    ?: Outcome(null, "No model on this account supports ${purpose.method}", nowMs())
            }
        } catch (e: Exception) {
            cached?.takeIf { nowMs() - it.second < DAY_MS }?.let { return Outcome(it.first, null, it.second) }
            Outcome(null, e.message ?: e.javaClass.simpleName, nowMs())
        }
    }
}
