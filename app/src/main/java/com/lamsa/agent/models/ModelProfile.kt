package com.lamsa.agent.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * WP-6: one saved per-model preset ("per-model saved profile"). A profile belongs to one
 * provider+model pair ([id], see [ModelProfiles.id]) and keeps its own inference parameters, so
 * switching models never loses keys or custom parameters.
 *
 * - [label]: an optional display name ("My DeepSeek R1").
 * - [baseUrl]: the provider base URL (required when the provider is OpenAI-compatible).
 * - [temperature] / [effort] / [maxTokens]: the request overrides; null = use the global setting.
 * - [systemPrompt]: appended to the system instructions; empty = none.
 *
 * The API key is never inside this object's stored form: it lives in its own encrypted slot
 * (see [ModelProfiles.secretSlot]) and is only handed to the request path.
 */
@Serializable
data class ModelProfile(
    val id: String,
    val label: String = "",
    val baseUrl: String = "",
    val temperature: Float? = null,
    val effort: String? = null,
    val maxTokens: Int? = null,
    val systemPrompt: String = "",
)

/** Serialization, list editing and identity rules for [ModelProfile] storage. */
object ModelProfiles {
    private val json = Json { ignoreUnknownKeys = true }
    private val LIST = ListSerializer(ModelProfile.serializer())

    /** Tolerant read: corrupt or legacy JSON yields an empty list, never a crash. */
    fun parse(raw: String?): List<ModelProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString(LIST, raw)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun serialize(profiles: List<ModelProfile>): String = json.encodeToString(LIST, profiles)

    /** Replaces the profile with the same id (or appends), sorted by id so the stored form is stable. */
    fun upsert(list: List<ModelProfile>, profile: ModelProfile): List<ModelProfile> =
        (list.filter { it.id != profile.id } + profile).sortedBy { it.id }

    fun remove(list: List<ModelProfile>, id: String): List<ModelProfile> = list.filter { it.id != id }

    /**
     * The profile id for one provider+model: `<provider>|<model>` where provider is the compatible
     * base URL (each endpoint is its own provider) or the auth mode's name.
     */
    fun id(mode: String, baseUrl: String, model: String): String {
        val provider = if (mode.equals("COMPATIBLE", ignoreCase = true) && baseUrl.isNotBlank()) {
            baseUrl.trim().trimEnd('/')
        } else {
            mode.trim().uppercase()
        }
        return "$provider|${model.trim()}"
    }

    /** The encrypted storage slot of [id]'s API key (separate from the profile JSON, never exported with it). */
    fun secretSlot(id: String): String? {
        val slug = id.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return if (slug.isBlank()) null else "model_profile_key_$slug"
    }

    /** The profile matching [mode]/[baseUrl]/[model], or null. */
    fun find(list: List<ModelProfile>, mode: String, baseUrl: String, model: String): ModelProfile? {
        val id = id(mode, baseUrl, model)
        return list.firstOrNull { it.id == id }
    }
}
