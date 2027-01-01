package com.lamsa.agent.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lamsa.agent.core.AnswerLength
import com.lamsa.agent.core.Personalization
import com.lamsa.agent.policy.AutonomyLevel
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.security.KeystoreSecretBox
import com.lamsa.agent.security.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

private val Context.dataStore by preferencesDataStore(name = "settings")

/** The model provider; [COMPATIBLE] is any OpenAI-compatible server at a base URL (see [CompatibleEndpoints]). */
enum class AuthMode { CHATGPT, API_KEY, CLAUDE, GROK, GEMINI, COMPATIBLE }

enum class ReasoningEffort {
    LOW, MEDIUM, HIGH, MAX;

    /** The value sent to providers; clients step "xhigh" down to "high" where a model does not take it. */
    val wire: String get() = if (this == MAX) "xhigh" else name.lowercase()
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }


enum class AssistAction { SUGGEST, TYPE }


enum class ControlSpeed(val waitScale: Double) { FAST(0.7), NORMAL(1.0), SLOW(1.4) }


enum class FontSize(val scale: Float) { DEFAULT(1f), LARGE(1.15f), LARGEST(1.3f) }


enum class UnfoldedLayout { SIDE_BY_SIDE, CHAT_ONLY }


enum class ScreenContent { ALL, TEXT_ONLY }


enum class VoiceLanguage(val tag: String?) { ENGLISH("en-US"), ARABIC("ar-DZ"), SYSTEM(null) }

/**
 * While inside it, Lamsa's own notifications arrive silently.
 */
data class QuietHours(val on: Boolean = true, val startMin: Int = 23 * 60, val endMin: Int = 7 * 60) {
    fun contains(minuteOfDay: Int): Boolean = when {
        !on || startMin == endMin -> false
        startMin < endMin -> minuteOfDay in startMin until endMin
        else -> minuteOfDay >= startMin || minuteOfDay < endMin
    }
}

val MODEL_PRESETS = listOf("gpt-6.1-terra", "gpt-6.1-sol", "gpt-6-astra", "gpt-6-luna", "gpt-5.6-terra")

class SettingsStore internal constructor(
    private val store: DataStore<Preferences>,
    private val secrets: SecretBox,
) {
    constructor(context: Context, secrets: SecretBox = KeystoreSecretBox()) : this(context.applicationContext.dataStore, secrets)

    val authMode: Flow<AuthMode> = store.data.map { prefs ->
        prefs[AUTH_MODE]?.let { s -> AuthMode.entries.firstOrNull { it.name == s } } ?: AuthMode.CHATGPT
    }

    val apiKey: Flow<String> = store.data
        .onStart { migratePlaintextApiKey() }
        .map { prefs -> prefs[secretKey(KEY_API)]?.let { openSecret(it) } ?: "" }

    /** The chosen model of the chosen provider (each provider keeps its own, see [ModelProviders]). */
    val model: Flow<String> = store.data.map { ModelProviders.chosenModel(it, modeOf(it)) }
    /** Fast mode (priority tier); on until the user turns it off. */
    val fastMode: Flow<Boolean> = store.data.map { it[FAST_MODE] ?: DEFAULT_FAST_MODE }
    val reasoningEffort: Flow<ReasoningEffort> = store.data.map { prefs ->
        prefs[REASONING]?.let { s -> ReasoningEffort.entries.firstOrNull { it.name == s } } ?: ReasoningEffort.MAX
    }

    /** The model-hosted web search tool; on by default. */
    val webSearch: Flow<Boolean> = store.data.map { it[WEB_SEARCH] ?: true }

    /** Developer toggle: show full raw tool stdout inside expanded trace steps only; off by default. */
    val showRawToolOutput: Flow<Boolean> = store.data.map { it[SHOW_RAW_TOOL_OUTPUT] ?: false }

    /** Board Usage: routines run on [ROUTINE_LIGHT_MODEL] instead of the chosen model; off by default. */
    val routineLightModel: Flow<Boolean> = store.data.map { it[ROUTINE_LIGHT] ?: false }

    /**
     * to [HELPER_MODEL] while it keeps every decision; on by default.
     */
    val helperModel: Flow<Boolean> = store.data.map { it[HELPER] ?: true }

    /** The model a routine run should use. */
    val routineModel: Flow<String> = store.data.map { prefs ->
        ModelProviders.routineModel(prefs, modeOf(prefs), light = prefs[ROUTINE_LIGHT] == true)
    }

    /** The API key of [mode] (Claude, Grok, Gemini or OpenAI); empty when none is saved. */
    fun providerKey(mode: AuthMode): Flow<String> {
        val name = ModelProviders.secretName(mode) ?: return flowOf("")
        return if (name == KEY_API) apiKey else store.data.map { prefs -> prefs[secretKey(name)]?.let { secrets.open(it) } ?: "" }
    }

    /** [AuthMode.COMPATIBLE]'s server, a base URL ending with a slash; empty until one is saved. */
    val compatibleBaseUrl: Flow<String> = store.data.map { it[COMPATIBLE_BASE_URL] ?: "" }

    /** Every compatible endpoint the user has saved, in most-recently-used order. */
    val compatibleProviders: Flow<List<String>> = store.data.map { prefs ->
        prefs[COMPATIBLE_PROVIDERS].orEmpty().split("\\n").map(String::trim).filter(String::isNotBlank).distinct()
    }

    /**
     * Reads the independently stored API key for a specific OpenAI-compatible provider URL
     * (e.g. OpenRouter, Groq, DeepSeek, NVIDIA NIM) so switching presets never leaks one provider's key into another.
     */
    suspend fun compatibleKeyForUrl(baseUrl: String): String {
        val slot = compatibleKeySlot(baseUrl) ?: return ""
        val prefs = store.data.first()
        val scoped = prefs[secretKey(slot)]?.let { openSecret(it) }
        if (!scoped.isNullOrEmpty()) return scoped
        val currentUrl = prefs[COMPATIBLE_BASE_URL].orEmpty()
        if (currentUrl.isNotBlank() && compatibleKeySlot(currentUrl) == slot) {
            return providerKey(AuthMode.COMPATIBLE).first()
        }
        return ""
    }

    /**
     * Stores [key] independently under [baseUrl]'s provider slot and activates it if [baseUrl] is active.
     */
    suspend fun setCompatibleKeyForUrl(baseUrl: String, key: String) {
        val trimmed = key.trim()
        val slot = compatibleKeySlot(baseUrl)
        if (slot != null) {
            writeSecret(slot, trimmed.ifEmpty { null })
        }
        setProviderKey(AuthMode.COMPATIBLE, trimmed)
    }

    /**
     * Saves [baseUrl] (already [CompatibleEndpoints.parse]d). Another server has other model ids, so the model
     * picked for the old one and the one its list offered are dropped, and the active compatible key switches
     * to the new provider's independent slot.
     */
    suspend fun setCompatibleBaseUrl(baseUrl: String) {
        val prefs = store.data.first()
        val oldUrl = prefs[COMPATIBLE_BASE_URL].orEmpty()
        if (oldUrl == baseUrl) {
            store.edit { p ->
                val providers = (p[COMPATIBLE_PROVIDERS].orEmpty().split("\\n") + baseUrl)
                    .map(String::trim).filter(String::isNotBlank).distinct()
                p[COMPATIBLE_PROVIDERS] = providers.joinToString("\\n")
            }
            return
        }
        val oldSlot = compatibleKeySlot(oldUrl)
        val activeName = ModelProviders.secretName(AuthMode.COMPATIBLE)
        if (oldSlot != null && activeName != null) {
            val activeSealed = prefs[secretKey(activeName)]
            if (activeSealed != null && prefs[secretKey(oldSlot)] == null) {
                store.edit { it[secretKey(oldSlot)] = activeSealed }
            }
        }
        val nextKey = compatibleKeyForUrl(baseUrl)
        val modelKey = ModelProviders.modelPref(AuthMode.COMPATIBLE)
        val oldModel = prefs[modelKey].orEmpty()
        val oldModelKey = compatibleModelPref(oldUrl)
        val nextModelKey = compatibleModelPref(baseUrl)
        val nextModel = nextModelKey?.let { prefs[it] }.orEmpty()
        store.edit { p ->
            p[COMPATIBLE_BASE_URL] = baseUrl
            val providers = (p[COMPATIBLE_PROVIDERS].orEmpty().split("\\n") + baseUrl)
                .map(String::trim).filter(String::isNotBlank).distinct()
            p[COMPATIBLE_PROVIDERS] = providers.joinToString("\\n")
            if (oldModel.isNotBlank() && oldModelKey != null) p[oldModelKey] = oldModel
            if (nextModel.isNotBlank()) p[modelKey] = nextModel else p.remove(modelKey)
            p.remove(ModelProviders.autoPref(AuthMode.COMPATIBLE))
            p.remove(ModelProviders.autoLightPref(AuthMode.COMPATIBLE))
        }
        setProviderKey(AuthMode.COMPATIBLE, nextKey)
    }

    suspend fun setProviderKey(mode: AuthMode, v: String) {
        val name = ModelProviders.secretName(mode) ?: return
        if (name == KEY_API) setApiKey(v) else writeSecret(name, v.trim().ifEmpty { null })
    }


    val memoryEnabled: Flow<Boolean> = store.data.map { it[MEMORY_ON] ?: true }


    val autoRemember: Flow<Boolean> = store.data.map { it[AUTO_REMEMBER] ?: true }


    val personalization: Flow<Personalization> = store.data.map { prefs ->
        Personalization(
            callName = prefs[CALL_NAME] ?: "",
            polite = prefs[POLITE] ?: true,
            length = prefs[ANSWER_LENGTH]?.let { s -> AnswerLength.entries.firstOrNull { it.name == s } } ?: AnswerLength.NORMAL,
            about = prefs[ABOUT_ME] ?: "",
        )
    }

    val themeMode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME]?.let { s -> ThemeMode.entries.firstOrNull { it.name == s } } ?: ThemeMode.SYSTEM
    }


    val retentionDays: Flow<Int> = store.data.map { prefs -> prefs[RETENTION]?.takeIf { it in RETENTION_OPTIONS } ?: 0 }

    /**
     * default. MONEY, SECURITY and DELETE always ask, and send_sms always asks, whatever this says.
     */
    val confirmSend: Flow<Boolean> = store.data.map { it[CONFIRM_SEND] ?: true }

    /**
     * keyword checks (see agent/RiskJudge.kt); read at run start; on by default. Off = keywords only.
     */
    val riskJudge: Flow<Boolean> = store.data.map { it[RISK_JUDGE] ?: true }


    val understandNotifications: Flow<Boolean> = store.data.map { it[UNDERSTAND_NOTIFICATIONS] ?: true }

    val assistAction: Flow<AssistAction> = store.data.map { prefs -> enumOf(prefs[ASSIST_ACTION], AssistAction.SUGGEST) }
    val controlSpeed: Flow<ControlSpeed> = store.data.map { prefs -> enumOf(prefs[CONTROL_SPEED], ControlSpeed.NORMAL) }


    val summaryMinute: Flow<Int> = store.data.map { prefs -> prefs[SUMMARY_MINUTE]?.takeIf { it in -1 until DAY_MINUTES } ?: DEFAULT_SUMMARY_MINUTE }

    val quietHours: Flow<QuietHours> = store.data.map { prefs ->
        QuietHours(
            on = prefs[QUIET_ON] ?: true,
            startMin = prefs[QUIET_START]?.takeIf { it in 0 until DAY_MINUTES } ?: QuietHours().startMin,
            endMin = prefs[QUIET_END]?.takeIf { it in 0 until DAY_MINUTES } ?: QuietHours().endMin,
        )
    }

    val fontSize: Flow<FontSize> = store.data.map { prefs -> enumOf(prefs[FONT_SIZE], FontSize.DEFAULT) }
    val unfoldedLayout: Flow<UnfoldedLayout> = store.data.map { prefs -> enumOf(prefs[UNFOLDED], UnfoldedLayout.SIDE_BY_SIDE) }
    val voiceLanguage: Flow<VoiceLanguage> = store.data.map { prefs -> enumOf(prefs[VOICE_LANG], DEFAULT_VOICE_LANGUAGE) }


    val readAloud: Flow<Boolean> = store.data.map { it[READ_ALOUD] ?: false }
    val screenContent: Flow<ScreenContent> = store.data.map { prefs -> enumOf(prefs[SCREEN_CONTENT], ScreenContent.ALL) }

    /** User-selected autonomy is advisory; Guardian confirmations and Android permissions still apply. */
    val userAutonomyLevel: Flow<AutonomyLevel> =
        store.data.map { prefs -> enumOf(prefs[AUTONOMY_LEVEL], AutonomyLevel.GUIDED) }

    /** Only explicitly enabled capabilities appear in this set; all ten default to off. */
    val enabledToolCapabilities: Flow<Set<ToolCapability>> = store.data.map { prefs ->
        ToolCapability.entries.filterTo(linkedSetOf()) { prefs[toolEnabledKey(it)] == true }
    }

    fun toolEnabled(capability: ToolCapability): Flow<Boolean> =
        store.data.map { prefs -> prefs[toolEnabledKey(capability)] ?: false }

    /**
     * One user-controlled master switch for the ordinary assistant toolset.
     * Shizuku, account-backed cloud connectors, and automatic backup remain separate:
     * they require privileged-service or account/backup setup and must not be silently granted.
     */
    val assistantToolsEnabled: Flow<Boolean> = store.data.map { prefs ->
        AUTONOMY_AUTO_CORE_TOOLS.all { prefs[toolEnabledKey(it)] == true } &&
            AUTONOMY_AUTO_EXTENDED_TOOLS.all { prefs[extendedEnabledKey(it)] == true }
    }

    suspend fun setAssistantToolsEnabled(enabled: Boolean) {
        store.edit { prefs ->
            AUTONOMY_AUTO_CORE_TOOLS.forEach { prefs[toolEnabledKey(it)] = enabled }
            AUTONOMY_AUTO_EXTENDED_TOOLS.forEach { prefs[extendedEnabledKey(it)] = enabled }
        }
    }

    suspend fun setUserAutonomyLevel(level: AutonomyLevel) {
        store.edit { prefs ->
            prefs[AUTONOMY_LEVEL] = level.name
            if (level == AutonomyLevel.AUTONOMOUS || level == AutonomyLevel.FULL_POWER_USER) {
                for (cap in AUTONOMY_AUTO_CORE_TOOLS) {
                    prefs[toolEnabledKey(cap)] = true
                }
                for (ext in AUTONOMY_AUTO_EXTENDED_TOOLS) {
                    prefs[extendedEnabledKey(ext)] = true
                }
            }
        }
    }

    suspend fun setToolEnabled(capability: ToolCapability, enabled: Boolean) {
        store.edit { it[toolEnabledKey(capability)] = enabled }
    }

    /** Extended sovereign capabilities (weather, media download, Drive MCP, documents, auto-sync); all deny-by-default. */
    val enabledExtendedCapabilities: Flow<Set<ExtendedCapability>> = store.data.map { prefs ->
        ExtendedCapability.entries.filterTo(linkedSetOf()) { prefs[extendedEnabledKey(it)] == true }
    }

    fun extendedCapabilityEnabled(capability: ExtendedCapability): Flow<Boolean> =
        store.data.map { prefs -> prefs[extendedEnabledKey(capability)] ?: false }

    suspend fun setExtendedCapabilityEnabled(capability: ExtendedCapability, enabled: Boolean) {
        store.edit { it[extendedEnabledKey(capability)] = enabled }
    }

    /** Builds a snapshot [CapabilityAccessGate] directly from current DataStore preferences. */
    suspend fun capabilityGateSnapshot(): CapabilityAccessGate {
        val prefs = store.data.first()
        val core = ToolCapability.entries.filterTo(linkedSetOf()) { prefs[toolEnabledKey(it)] == true }
        val ext = ExtendedCapability.entries.filterTo(linkedSetOf()) { prefs[extendedEnabledKey(it)] == true }
        return CapabilityAccessGate.fromSets(core, ext)
    }

    /** Ollama / LAN context window (`num_ctx`, default 8192). */
    val ollamaNumCtx: Flow<Int> = store.data.map { (it[OLLAMA_NUM_CTX] ?: 8192).coerceIn(1024, 131_072) }

    suspend fun setOllamaNumCtx(numCtx: Int) {
        store.edit { it[OLLAMA_NUM_CTX] = numCtx.coerceIn(1024, 131_072) }
    }

    /** Ollama `keep_alive` duration (e.g. "10m", "30m", "-1"). */
    val ollamaKeepAlive: Flow<String> = store.data.map { it[OLLAMA_KEEP_ALIVE]?.ifBlank { "10m" } ?: "10m" }

    suspend fun setOllamaKeepAlive(keepAlive: String) {
        store.edit { it[OLLAMA_KEEP_ALIVE] = keepAlive.trim().ifBlank { "10m" } }
    }

    /** Inference temperature (0.0..2.0, default 0.2). */
    val inferenceTemperature: Flow<Float> = store.data.map { (it[INFERENCE_TEMPERATURE] ?: 0.2f).coerceIn(0.0f, 2.0f) }

    suspend fun setInferenceTemperature(value: Float) {
        store.edit { it[INFERENCE_TEMPERATURE] = value.coerceIn(0.0f, 2.0f) }
    }

    /** Zero means the active provider's default; 4096 was the old artificial default and counts as unset. */
    val inferenceMaxTokens: Flow<Int> = store.data.map { prefs ->
        (prefs[INFERENCE_MAX_TOKENS]?.takeUnless { it == 4096 } ?: DEFAULT_MAX_TOKENS).let { value ->
            if (value in 1..255) 256 else value
        }
    }

    suspend fun setInferenceMaxTokens(value: Int) {
        store.edit { it[INFERENCE_MAX_TOKENS] = if (value in 1..255) 256 else value.coerceAtLeast(0) }
    }

    // ---- WP-6: per-provider and per-model saved profiles ---------------------------------------

    /** Every saved model profile (no secrets in here; keys live in their own encrypted slots). */
    val modelProfiles: Flow<List<com.lamsa.agent.models.ModelProfile>> = store.data.map {
        com.lamsa.agent.models.ModelProfiles.parse(it[MODEL_PROFILES])
    }

    /** Adds or replaces [profile] and stores its [apiKey] in a separate encrypted slot (null keeps the old). */
    suspend fun saveModelProfile(profile: com.lamsa.agent.models.ModelProfile, apiKey: String?) {
        store.edit { p ->
            p[MODEL_PROFILES] = com.lamsa.agent.models.ModelProfiles.upsert(
                com.lamsa.agent.models.ModelProfiles.parse(p[MODEL_PROFILES]),
                profile,
            ).let { com.lamsa.agent.models.ModelProfiles.serialize(it) }
        }
        val slot = com.lamsa.agent.models.ModelProfiles.secretSlot(profile.id)
        if (slot != null && apiKey != null) writeSecret(slot, apiKey.trim().ifEmpty { null })
    }

    suspend fun deleteModelProfile(id: String) {
        store.edit { p ->
            p[MODEL_PROFILES] = com.lamsa.agent.models.ModelProfiles.serialize(
                com.lamsa.agent.models.ModelProfiles.remove(com.lamsa.agent.models.ModelProfiles.parse(p[MODEL_PROFILES]), id),
            )
        }
        com.lamsa.agent.models.ModelProfiles.secretSlot(id)?.let { writeSecret(it, null) }
    }

    /** The API key saved with the profile [id]; empty when none was stored. */
    suspend fun modelProfileKey(id: String): String {
        val slot = com.lamsa.agent.models.ModelProfiles.secretSlot(id) ?: return ""
        val prefs = store.data.first()
        return prefs[secretKey(slot)]?.let { openSecret(it) } ?: ""
    }

    /** The saved profile of the active provider+model, or null when none was saved for it. */
    suspend fun activeModelProfile(): com.lamsa.agent.models.ModelProfile? {
        val prefs = store.data.first()
        val mode = modeOf(prefs)
        val model = ModelProviders.chosenModel(prefs, mode)
        val base = prefs[COMPATIBLE_BASE_URL].orEmpty()
        return com.lamsa.agent.models.ModelProfiles.find(
            com.lamsa.agent.models.ModelProfiles.parse(prefs[MODEL_PROFILES]),
            mode.name,
            base,
            model,
        )
    }

    /** Auto-sync target: "NONE", "GOOGLE_DRIVE", or "GITHUB_GIST". */
    val autoSyncTarget: Flow<String> = store.data.map { it[AUTO_SYNC_TARGET] ?: "NONE" }

    /** Telegram direct-account storage configuration. API hash, DB key and recovery passphrase are encrypted separately. */
    val telegramApiId: Flow<Int> = store.data.map { it[TELEGRAM_API_ID] ?: 0 }
    val telegramStorageChatId: Flow<Long> = store.data.map { it[TELEGRAM_STORAGE_CHAT_ID] ?: 0L }
    val telegramAutoSyncEnabled: Flow<Boolean> = store.data.map { it[TELEGRAM_AUTO_SYNC] ?: false }
    val telegramSyncWifiOnly: Flow<Boolean> = store.data.map { it[TELEGRAM_WIFI_ONLY] ?: false }
    val telegramFileEncryptionEnabled: Flow<Boolean> = store.data.map { it[TELEGRAM_FILE_ENCRYPTION] ?: true }
    val telegramSyncPeriodHours: Flow<Int> = store.data.map { (it[TELEGRAM_SYNC_PERIOD] ?: 24).coerceIn(1, 168) }
    val telegramLastSyncAtMs: Flow<Long> = store.data.map { it[TELEGRAM_LAST_SYNC_AT] ?: 0L }
    val telegramLastSyncStatus: Flow<String> = store.data.map { it[TELEGRAM_LAST_SYNC_STATUS] ?: "Never synced" }

    suspend fun setTelegramApiId(value: Int) {
        store.edit { if (value > 0) it[TELEGRAM_API_ID] = value else it.remove(TELEGRAM_API_ID) }
    }
    suspend fun setTelegramStorageChatId(value: Long) {
        store.edit { if (value > 0L) it[TELEGRAM_STORAGE_CHAT_ID] = value else it.remove(TELEGRAM_STORAGE_CHAT_ID) }
    }
    suspend fun setTelegramAutoSyncEnabled(value: Boolean) {
        store.edit { it[TELEGRAM_AUTO_SYNC] = value }
    }
    suspend fun setTelegramSyncWifiOnly(value: Boolean) {
        store.edit { it[TELEGRAM_WIFI_ONLY] = value }
    }
    suspend fun setTelegramFileEncryptionEnabled(value: Boolean) {
        store.edit { it[TELEGRAM_FILE_ENCRYPTION] = value }
    }
    suspend fun setTelegramSyncPeriodHours(value: Int) {
        store.edit { it[TELEGRAM_SYNC_PERIOD] = value.coerceIn(1, 168) }
    }
    suspend fun setTelegramLastSyncAtMs(value: Long) {
        store.edit { it[TELEGRAM_LAST_SYNC_AT] = value.coerceAtLeast(0L) }
    }
    suspend fun setTelegramLastSyncStatus(value: String) {
        store.edit { it[TELEGRAM_LAST_SYNC_STATUS] = value.take(400) }
    }
    suspend fun telegramApiHash(): String? = readSecret(KEY_TELEGRAM_API_HASH)
    suspend fun telegramDatabaseKey(): String? = readSecret(KEY_TELEGRAM_DATABASE_KEY)
    suspend fun telegramVaultPassphrase(): String? = readSecret(KEY_TELEGRAM_VAULT_PASSPHRASE)
    suspend fun setTelegramApiHash(value: String?) = writeSecret(KEY_TELEGRAM_API_HASH, value?.trim()?.takeIf { it.isNotEmpty() })
    suspend fun setTelegramDatabaseKey(value: String?) = writeSecret(KEY_TELEGRAM_DATABASE_KEY, value?.trim()?.takeIf { it.isNotEmpty() })
    suspend fun setTelegramVaultPassphrase(value: String?) = writeSecret(KEY_TELEGRAM_VAULT_PASSPHRASE, value?.takeIf { it.isNotBlank() })

    suspend fun setAutoSyncTarget(target: String) {
        store.edit { it[AUTO_SYNC_TARGET] = target }
    }

    /** Last recorded yt-dlp binary/extractor update tag. */
    val ytDlpVersion: Flow<String> = store.data.map { it[YT_DLP_VERSION] ?: "http-direct" }

    suspend fun setYtDlpVersion(version: String) {
        store.edit { it[YT_DLP_VERSION] = version }
    }

    val notificationsAsked: Flow<Boolean> = store.data.map { it[NOTIF_ASKED] ?: false }

    suspend fun markNotificationsAsked() {
        store.edit { it[NOTIF_ASKED] = true }
    }

    /** True the first time only: the one-time "You're using your ChatGPT plan" confirmation is due. */
    suspend fun claimPlanWelcome(): Boolean {
        var first = false
        store.edit {
            first = it[PLAN_WELCOME] != true
            it[PLAN_WELCOME] = true
        }
        return first
    }

    /** When automatic requests on the ChatGPT plan may go again, in epoch ms; 0 when they aren't paused. See [PlanPause]. */
    val planPausedUntil: Flow<Long> = store.data.map { it[PLAN_PAUSED_UNTIL] ?: 0L }

    suspend fun setPlanPausedUntil(v: Long) {
        store.edit { it[PLAN_PAUSED_UNTIL] = v }
    }

    suspend fun readSecret(key: String): String? {
        if (key == KEY_API) migratePlaintextApiKey()
        val sealed = store.data.first()[secretKey(key)] ?: return null
        return openSecret(sealed)
    }

    /**
     * The stored value can't be read now, and neither can one sealed this moment: the Keystore is in trouble for now and
     * the value isn't lost, so it shouldn't be replaced. An old value alone unreadable is gone for good (a key reset).
     */
    suspend fun secretInTrouble(key: String): Boolean {
        val sealed = store.data.first()[secretKey(key)] ?: return false
        if (openSecret(sealed) != null) return false
        return runCatching { openSecret(sealSecret("probe")) }.getOrNull() == null
    }

    /** null deletes the stored value. */
    suspend fun writeSecret(key: String, value: String?) {
        if (value == null) {
            store.edit { it.remove(secretKey(key)) }
        } else {
            val sealed = sealSecret(value)
            store.edit { it[secretKey(key)] = sealed }
        }
    }

    /**
     * Portable user preferences only. Secrets, account sessions, local paths, access grants,
     * confirmation policy and auto-sync switches stay device-local and are never copied from a backup.
     * Each value carries its primitive type so dynamic model-selection keys can be restored safely.
     */
    suspend fun exportPortableSettings(): Map<String, String> {
        val prefs = store.data.first()
        return prefs.asMap().mapNotNull { (key, value) ->
            if (!isPortableSetting(key.name)) return@mapNotNull null
            val encoded = when (value) {
                is String -> "s:$value"
                is Boolean -> "b:$value"
                is Int -> "i:$value"
                is Long -> "l:$value"
                is Float -> "f:$value"
                else -> null
            } ?: return@mapNotNull null
            key.name to encoded
        }.toMap()
    }

    /**
     * Applies only the strict portable allow-list. Unknown types/keys are ignored; security gates,
     * API keys, device paths, Telegram identity/channel settings and background-sync grants remain local.
     */
    suspend fun restorePortableSettings(snapshot: Map<String, String>): Int {
        var restored = 0
        store.edit { prefs ->
            snapshot.forEach { (name, encoded) ->
                if (!isPortableSetting(name) || encoded.length < 2 || encoded[1] != ':') return@forEach
                val raw = encoded.substring(2)
                val applied = runCatching {
                    when (encoded[0]) {
                        's' -> { prefs[stringPreferencesKey(name)] = raw; true }
                        'b' -> raw.toBooleanStrictOrNull()?.let { prefs[booleanPreferencesKey(name)] = it; true } ?: false
                        'i' -> raw.toIntOrNull()?.let { prefs[intPreferencesKey(name)] = it; true } ?: false
                        'l' -> raw.toLongOrNull()?.let { prefs[longPreferencesKey(name)] = it; true } ?: false
                        'f' -> raw.toFloatOrNull()?.takeIf { it.isFinite() }?.let { prefs[floatPreferencesKey(name)] = it; true } ?: false
                        else -> false
                    }
                }.getOrDefault(false)
                if (applied) restored++
            }
        }
        return restored
    }

    private fun isPortableSetting(name: String): Boolean {
        if (name.startsWith("secret_") || name.startsWith("tool_") || name.startsWith("ext_")) return false
        if (name.startsWith("telegram_") || name.startsWith("plan_") || name.startsWith("auto_sync")) return false
        if (name.startsWith("api_key") || name.startsWith("compat_key_")) return false
        if (name in PORTABLE_EXCLUDED_SETTINGS) return false
        return name in PORTABLE_INCLUDED_SETTINGS ||
            name.startsWith("compatible_model_") ||
            name.startsWith("auto_model_") ||
            name.startsWith("auto_light_model_")
    }


    /**
     * Deletes the stored values of sign-ins the app no longer has, so no unused credentials stay on the device. They
     * are removed without being opened: a value this install can't decrypt goes too, and nothing can reach a log.
     */
    suspend fun dropRetiredSecrets() {
        if (RETIRED_SECRETS.none { it in store.data.first() }) return
        store.edit { prefs -> RETIRED_SECRETS.forEach { prefs.remove(it) } }
    }

    /** Deletes the stored values of settings the app no longer has. */
    suspend fun dropRetiredPrefs() {
        if (RETIRED_PREFS.none { it in store.data.first() }) return
        store.edit { prefs -> RETIRED_PREFS.forEach { prefs.remove(it) } }
    }

    suspend fun setAuthMode(v: AuthMode) {
        store.edit { it[AUTH_MODE] = v.name }
    }

    suspend fun setApiKey(v: String) {
        val key = v.trim()
        writeSecret(KEY_API, key.ifEmpty { null })
        store.edit { it.remove(LEGACY_API_KEY) }
    }

    /** Keeps [v] as the chosen model, also when it is today's newest; empty = back to [setModelAuto]. */
    suspend fun setModel(v: String) {
        store.edit { prefs ->
            val mode = modeOf(prefs)
            val key = ModelProviders.modelPref(mode)
            val id = v.trim()
            if (id.isEmpty()) prefs.remove(key) else prefs[key] = id
            if (mode == AuthMode.COMPATIBLE) {
                compatibleModelPref(prefs[COMPATIBLE_BASE_URL].orEmpty())?.let { providerKey ->
                    if (id.isEmpty()) prefs.remove(providerKey) else prefs[providerKey] = id
                }
            }
        }
    }


    suspend fun setModelAuto() {
        store.edit { prefs ->
            val mode = modeOf(prefs)
            prefs.remove(ModelProviders.modelPref(mode))
            if (mode == AuthMode.COMPATIBLE) {
                compatibleModelPref(prefs[COMPATIBLE_BASE_URL].orEmpty())?.let(prefs::remove)
            }
        }
    }

    /** True while no model is chosen and the newest is followed. */
    val modelAuto: Flow<Boolean> = store.data.map { it[ModelProviders.modelPref(modeOf(it))].isNullOrBlank() }

    /** Keeps the newest default and light model of [mode] that its own model list [listed] holds. */
    suspend fun rememberListedModels(mode: AuthMode, listed: List<String>) {
        if (listed.isEmpty()) return
        val (default, light) = ModelProviders.upgrades(mode, listed)
        store.edit { prefs ->
            if (default != null) prefs[ModelProviders.autoPref(mode)] = default else prefs.remove(ModelProviders.autoPref(mode))
            if (light != null) prefs[ModelProviders.autoLightPref(mode)] = light else prefs.remove(ModelProviders.autoLightPref(mode))
        }
    }

    /** The quick model of the chosen provider, following its newest; null = it has none. */
    val lightModel: Flow<String?> = store.data.map { ModelProviders.lightModel(it, modeOf(it)) }

    private fun modeOf(prefs: Preferences): AuthMode =
        prefs[AUTH_MODE]?.let { s -> AuthMode.entries.firstOrNull { it.name == s } } ?: AuthMode.CHATGPT

    suspend fun setFastMode(v: Boolean) {
        store.edit { it[FAST_MODE] = v }
    }

    suspend fun setReasoningEffort(v: ReasoningEffort) {
        store.edit { it[REASONING] = v.name }
    }

    suspend fun setWebSearch(v: Boolean) {
        store.edit { it[WEB_SEARCH] = v }
    }

    suspend fun setShowRawToolOutput(v: Boolean) {
        store.edit { it[SHOW_RAW_TOOL_OUTPUT] = v }
    }

    suspend fun setRoutineLightModel(v: Boolean) {
        store.edit { it[ROUTINE_LIGHT] = v }
    }

    suspend fun setHelperModel(v: Boolean) {
        store.edit { it[HELPER] = v }
    }

    /** Whether the one-time notice about notification analysis was shown. */
    val understandNoticeShown: Flow<Boolean> = store.data.map { it[UNDERSTAND_NOTICE] ?: false }

    suspend fun markUnderstandNoticeShown() {
        store.edit { it[UNDERSTAND_NOTICE] = true }
    }

    suspend fun setUnderstandNotifications(v: Boolean) {
        store.edit { it[UNDERSTAND_NOTIFICATIONS] = v }
    }

    suspend fun setRiskJudge(v: Boolean) {
        store.edit { it[RISK_JUDGE] = v }
    }

    suspend fun setMemoryEnabled(v: Boolean) {
        store.edit { it[MEMORY_ON] = v }
    }

    suspend fun setAutoRemember(v: Boolean) {
        store.edit { it[AUTO_REMEMBER] = v }
    }

    suspend fun setPersonalization(v: Personalization) {
        store.edit {
            it[CALL_NAME] = v.callName.trim().take(30)
            it[POLITE] = v.polite
            it[ANSWER_LENGTH] = v.length.name
            it[ABOUT_ME] = v.about.trim().take(Personalization.ABOUT_MAX)
        }
    }

    /**
     * Stage 5: the active project workspace id (null = no workspace). While set, the agent's memory
     * prompt and recall see global memories plus this workspace's project memories, its standing
     * instructions are added to the run's instructions, and remember writes project-scoped memories.
     */
    val activeWorkspaceId: Flow<String?> = store.data.map { prefs -> prefs[ACTIVE_WORKSPACE]?.takeIf { it.isNotBlank() } }

    suspend fun setActiveWorkspaceId(v: String?) {
        store.edit { if (v.isNullOrBlank()) it.remove(ACTIVE_WORKSPACE) else it[ACTIVE_WORKSPACE] = v }
    }

    suspend fun setThemeMode(v: ThemeMode) {
        store.edit { it[THEME] = v.name }
    }

    suspend fun setRetentionDays(v: Int) {
        require(v in RETENTION_OPTIONS)
        store.edit { it[RETENTION] = v }
    }

    suspend fun setConfirmSend(v: Boolean) {
        store.edit { it[CONFIRM_SEND] = v }
    }

    suspend fun setAssistAction(v: AssistAction) {
        store.edit { it[ASSIST_ACTION] = v.name }
    }

    suspend fun setControlSpeed(v: ControlSpeed) {
        store.edit { it[CONTROL_SPEED] = v.name }
    }

    suspend fun setSummaryMinute(v: Int) {
        store.edit { it[SUMMARY_MINUTE] = v.coerceIn(-1, DAY_MINUTES - 1) }
    }

    suspend fun setQuietHours(v: QuietHours) {
        store.edit {
            it[QUIET_ON] = v.on
            it[QUIET_START] = v.startMin.coerceIn(0, DAY_MINUTES - 1)
            it[QUIET_END] = v.endMin.coerceIn(0, DAY_MINUTES - 1)
        }
    }

    suspend fun setFontSize(v: FontSize) {
        store.edit { it[FONT_SIZE] = v.name }
    }

    suspend fun setUnfoldedLayout(v: UnfoldedLayout) {
        store.edit { it[UNFOLDED] = v.name }
    }

    suspend fun setVoiceLanguage(v: VoiceLanguage) {
        store.edit { it[VOICE_LANG] = v.name }
    }

    suspend fun setReadAloud(v: Boolean) {
        store.edit { it[READ_ALOUD] = v }
    }

    suspend fun setScreenContent(v: ScreenContent) {
        store.edit { it[SCREEN_CONTENT] = v.name }
    }

    // Keystore AES-GCM is a Binder call (keystore2 / StrongBox): never on the caller's thread, which may be Main.
    private suspend fun openSecret(sealed: String): String? = withContext(Dispatchers.IO) { secrets.open(sealed) }

    private suspend fun sealSecret(plain: String): String = withContext(Dispatchers.IO) { secrets.seal(plain) }

    /** Older versions stored the key in plaintext; move it into encrypted storage and drop the plaintext. */
    private suspend fun migratePlaintextApiKey() {
        val legacy = store.data.first()[LEGACY_API_KEY] ?: return
        val sealed = if (legacy.isBlank()) null else sealSecret(legacy)
        store.edit { prefs ->
            if (sealed != null && prefs[secretKey(KEY_API)] == null) prefs[secretKey(KEY_API)] = sealed
            prefs.remove(LEGACY_API_KEY)
        }
    }

    companion object {
        const val DEFAULT_MODEL = "gpt-6.1-terra"
        const val DEFAULT_FAST_MODE = true
        /** Dictation follows the device language until the user picks one. */
        val DEFAULT_VOICE_LANGUAGE: VoiceLanguage = VoiceLanguage.ENGLISH

        const val ROUTINE_LIGHT_MODEL = "gpt-6-luna"
        /** The fast helper's model: quick, with a large quota. */
        const val HELPER_MODEL = ROUTINE_LIGHT_MODEL
        const val KEY_API = "api_key"
        /** Sign in with ChatGPT plan usage: the sign-in, each account's registration and this install's host id. */
        const val KEY_PLAN_TOKENS = "chatgpt_plan_tokens"
        const val KEY_PLAN_REGISTRATIONS = "chatgpt_plan_registrations"
        /** The one client id per install of earlier builds; becomes a registration when next read. */
        const val KEY_PLAN_CLIENT = "chatgpt_plan_client"
        const val KEY_PLAN_HOST = "chatgpt_plan_host"
        const val KEY_TELEGRAM_API_HASH = "telegram_api_hash"
        const val KEY_TELEGRAM_DATABASE_KEY = "telegram_tdlib_database_key"
        const val KEY_TELEGRAM_VAULT_PASSPHRASE = "telegram_vault_passphrase"

        private val AUTONOMY_AUTO_CORE_TOOLS = listOf(
            ToolCapability.FILE_WORKBENCH,
            ToolCapability.NOTIFICATION_BRAIN,
            ToolCapability.CLIPBOARD_MEMORY,
            ToolCapability.DIRECT_INTENT,
            ToolCapability.DEVICE_CONTEXT,
            ToolCapability.ROUTINE_ENGINE,
        )

        private val AUTONOMY_AUTO_EXTENDED_TOOLS = listOf(
            ExtendedCapability.WEATHER_OPEN_METEO,
            ExtendedCapability.MEDIA_DOWNLOAD,
            ExtendedCapability.DOCUMENT_FORMATS,
        )

        fun compatibleKeySlot(baseUrl: String): String? {
            val trimmed = baseUrl.trim().lowercase()
            if (trimmed.isBlank()) return null
            val host = runCatching { java.net.URI(trimmed).host }.getOrNull()?.lowercase()
                ?: trimmed.substringAfter("://").substringBefore('/').substringBefore(':')
            val slug = host.replace(Regex("[^a-z0-9]+"), "_").trim('_')
            return if (slug.isBlank()) null else "compat_key_$slug"
        }

        private val LEGACY_API_KEY = stringPreferencesKey("api_key")
        /** The older ChatGPT sign-in's tokens; see [dropRetiredSecrets]. */
        private val RETIRED_SECRETS = listOf(stringPreferencesKey("secret_chatgpt_tokens"))
        /** The usage limit's alert and fast-mode cut switches; see [dropRetiredPrefs]. */
        private val RETIRED_PREFS = listOf(booleanPreferencesKey("usage_alert_80"), booleanPreferencesKey("usage_auto_fast_off"))
        private val NOTIF_ASKED = booleanPreferencesKey("notifications_asked")
        private val PLAN_WELCOME = booleanPreferencesKey("plan_welcome_shown")
        private val PLAN_PAUSED_UNTIL = longPreferencesKey("plan_paused_until")
        private val AUTH_MODE = stringPreferencesKey("auth_mode")
        private val COMPATIBLE_BASE_URL = stringPreferencesKey("compatible_base_url")
        private val COMPATIBLE_PROVIDERS = stringPreferencesKey("compatible_providers")

        private fun compatibleModelPref(baseUrl: String): Preferences.Key<String>? {
            if (baseUrl.isBlank()) return null
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(baseUrl.trim().lowercase().toByteArray())
                .take(12).joinToString("") { "%02x".format(it) }
            return stringPreferencesKey("compatible_model_$digest")
        }
        private val FAST_MODE = booleanPreferencesKey("fast_mode")
        private val REASONING = stringPreferencesKey("reasoning_effort")
        private val THEME = stringPreferencesKey("theme_mode")
        private val WEB_SEARCH = booleanPreferencesKey("web_search")
        private val SHOW_RAW_TOOL_OUTPUT = booleanPreferencesKey("show_raw_tool_output")
        private val ROUTINE_LIGHT = booleanPreferencesKey("routine_light_model")
        private val HELPER = booleanPreferencesKey("helper_model")
        private val MEMORY_ON = booleanPreferencesKey("memory_enabled")
        private val AUTO_REMEMBER = booleanPreferencesKey("auto_remember")
        private val CALL_NAME = stringPreferencesKey("call_name")
        private val POLITE = booleanPreferencesKey("polite")
        private val ANSWER_LENGTH = stringPreferencesKey("answer_length")
        private val ABOUT_ME = stringPreferencesKey("about_me")
        private val ACTIVE_WORKSPACE = stringPreferencesKey("active_workspace")


        val RETENTION_OPTIONS = listOf(30, 90, 365, 0)
        // 20:00, an hour before the DELIVERY nudge's 21:00 spending total, so the two never arrive together.
        const val DEFAULT_SUMMARY_MINUTE = 20 * 60
        const val DAY_MINUTES = 24 * 60

        private val RETENTION = intPreferencesKey("retention_days")
        private val CONFIRM_SEND = booleanPreferencesKey("confirm_send")
        private val RISK_JUDGE = booleanPreferencesKey("risk_judge")
        private val UNDERSTAND_NOTIFICATIONS = booleanPreferencesKey("understand_notifications")
        private val UNDERSTAND_NOTICE = booleanPreferencesKey("understand_notice_shown")
        private val ASSIST_ACTION = stringPreferencesKey("assist_action")
        private val CONTROL_SPEED = stringPreferencesKey("control_speed")
        private val SUMMARY_MINUTE = intPreferencesKey("summary_minute")
        private val QUIET_ON = booleanPreferencesKey("quiet_on")
        private val QUIET_START = intPreferencesKey("quiet_start")
        private val QUIET_END = intPreferencesKey("quiet_end")
        private val FONT_SIZE = stringPreferencesKey("font_size")
        private val UNFOLDED = stringPreferencesKey("unfolded_layout")
        private val VOICE_LANG = stringPreferencesKey("voice_language")
        private val READ_ALOUD = booleanPreferencesKey("read_aloud")
        private val SCREEN_CONTENT = stringPreferencesKey("screen_content")
        private val AUTONOMY_LEVEL = stringPreferencesKey("autonomy_level")
        private val OLLAMA_NUM_CTX = intPreferencesKey("ollama_num_ctx")
        private val OLLAMA_KEEP_ALIVE = stringPreferencesKey("ollama_keep_alive")
        private val INFERENCE_TEMPERATURE = floatPreferencesKey("inference_temperature")
        private val INFERENCE_MAX_TOKENS = intPreferencesKey("inference_max_tokens")
        private const val DEFAULT_MAX_TOKENS = 0
        private val MODEL_PROFILES = stringPreferencesKey("model_profiles")
        private val AUTO_SYNC_TARGET = stringPreferencesKey("auto_sync_target")
        private val TELEGRAM_API_ID = intPreferencesKey("telegram_api_id")
        private val TELEGRAM_STORAGE_CHAT_ID = longPreferencesKey("telegram_storage_chat_id")
        private val TELEGRAM_AUTO_SYNC = booleanPreferencesKey("telegram_auto_sync")
        private val TELEGRAM_WIFI_ONLY = booleanPreferencesKey("telegram_wifi_only")
        private val TELEGRAM_FILE_ENCRYPTION = booleanPreferencesKey("telegram_file_encryption")
        private val TELEGRAM_SYNC_PERIOD = intPreferencesKey("telegram_sync_period_hours")
        private val TELEGRAM_LAST_SYNC_AT = longPreferencesKey("telegram_last_sync_at_ms")
        private val TELEGRAM_LAST_SYNC_STATUS = stringPreferencesKey("telegram_last_sync_status")

        private val PORTABLE_EXCLUDED_SETTINGS = setOf(
            "active_workspace",
            "confirm_send",
            "risk_judge",
            "screen_content",
            "autonomy_level",
            "notifications_asked",
            "plan_welcome_shown",
            "plan_paused_until",
            "telegram_api_id",
            "telegram_storage_chat_id",
            "telegram_auto_sync",
            "telegram_wifi_only",
            "telegram_file_encryption",
            "telegram_sync_period_hours",
            "telegram_last_sync_at_ms",
            "telegram_last_sync_status",
            "auto_sync_target",
            "api_key",
        )
        private val PORTABLE_INCLUDED_SETTINGS = setOf(
            "auth_mode",
            "compatible_base_url",
            "compatible_providers",
            "fast_mode",
            "reasoning_effort",
            "theme_mode",
            "web_search",
            "show_raw_tool_output",
            "routine_light_model",
            "helper_model",
            "memory_enabled",
            "auto_remember",
            "call_name",
            "polite",
            "answer_length",
            "about_me",
            "retention_days",
            "understand_notifications",
            "assist_action",
            "control_speed",
            "summary_minute",
            "quiet_on",
            "quiet_start",
            "quiet_end",
            "font_size",
            "unfolded_layout",
            "voice_language",
            "read_aloud",
            "ollama_num_ctx",
            "ollama_keep_alive",
            "inference_temperature",
            "inference_max_tokens",
            "model",
            "model_claude",
            "model_grok",
            "model_gemini",
            "model_compatible",
            "model_profiles",
        )
        private val YT_DLP_VERSION = stringPreferencesKey("yt_dlp_version")

        private inline fun <reified E : Enum<E>> enumOf(name: String?, default: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

        private fun toolEnabledKey(capability: ToolCapability) = booleanPreferencesKey("tool_${capability.preferenceKey}_enabled")

        private fun extendedEnabledKey(capability: ExtendedCapability) = booleanPreferencesKey("ext_${capability.preferenceKey}_enabled")

        private fun secretKey(name: String) = stringPreferencesKey("secret_$name")
    }
}
