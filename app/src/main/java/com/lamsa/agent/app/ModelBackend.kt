package com.lamsa.agent.app

import com.lamsa.agent.auth.ApiKeyAuth
import com.lamsa.agent.auth.SettingsPlanStore
import com.lamsa.agent.model.ChatCompletionsClient
import com.lamsa.agent.model.ClaudeClient
import com.lamsa.agent.model.ModelAuth
import com.lamsa.agent.model.ModelClient
import com.lamsa.agent.model.ModelOptions
import com.lamsa.agent.model.OpenAiResponsesClient
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

/** Whether [baseUrl] points at a device-local server (localhost or a private LAN address): it needs no internet. */
internal fun isLocalModelEndpoint(baseUrl: String): Boolean {
    val host = baseUrl.substringAfter("://").substringBefore('/').substringBefore(':')
    if (host.isEmpty()) return false
    if (host == "localhost" || host == "::1" || host == "[::1]") return true
    val parts = host.split('.').mapNotNull { it.toIntOrNull() }
    if (parts.size != 4) return false
    return parts[0] == 127 || parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) ||
        (parts[0] == 172 && parts[1] in 16..31)
}

/** WP-2 offline fail-fast: a run may start only when its backend needs no internet or the network is validated. */
internal fun runBlockedOffline(requiresInternet: Boolean, networkValidated: Boolean): Boolean =
    requiresInternet && !networkValidated

/** Where a run's model calls go, as the settings say (see [AgentRunner.resolveBackend]); [client] builds one. */
sealed interface ModelBackend {
    val mode: AuthMode

    /** Whether this backend's calls need internet: false only for a device-local (localhost/LAN) endpoint. */
    val requiresInternet: Boolean
        get() = true

    /** A client for [options]. */
    fun client(options: ModelOptions, http: OkHttpClient): ModelClient

    /** The quick model for side calls (helper, suggestions, briefs); null = this provider has none, use the chosen one. */
    val lightModel: String?

    class OpenAi(
        override val mode: AuthMode,
        val auth: ModelAuth,
        override val lightModel: String? = ModelProviders.lightModel(mode),
    ) : ModelBackend {
        override fun client(options: ModelOptions, http: OkHttpClient): ModelClient =
            OpenAiResponsesClient(auth, options, http)
    }

    class Claude(private val apiKey: String, override val lightModel: String? = ModelProviders.lightModel(AuthMode.CLAUDE)) : ModelBackend {
        override val mode get() = AuthMode.CLAUDE

        // Fast mode is OpenAI's priority tier.
        override fun client(options: ModelOptions, http: OkHttpClient): ModelClient =
            ClaudeClient(ClaudeClient.sdkClient(apiKey), options.copy(fast = false))
    }

    class Chat(override val mode: AuthMode, private val endpoint: ChatCompletionsClient.Endpoint, private val apiKey: String) : ModelBackend {
        override val lightModel: String? get() = null

        override val requiresInternet: Boolean get() = !isLocalModelEndpoint(endpoint.baseUrl)

        override fun client(options: ModelOptions, http: OkHttpClient): ModelClient =
            ChatCompletionsClient(endpoint, apiKey, options.copy(fast = false, webSearch = false), http)
    }
}

/**
 * The provider and sign-in these settings choose, or null when it has nothing configured (signed out, no key).
 * [planAuth] is the caller's one plan sign-in.
 */
internal suspend fun SettingsStore.chosenBackend(planAuth: ModelAuth): ModelBackend? = when (val mode = authMode.first()) {
    AuthMode.CHATGPT -> if (SettingsPlanStore(this).load() != null) ModelBackend.OpenAi(mode, planAuth, lightModel.first()) else null
    AuthMode.API_KEY -> apiKey.first().takeIf { it.isNotBlank() }?.let { ModelBackend.OpenAi(mode, ApiKeyAuth(it), lightModel.first()) }
    AuthMode.CLAUDE -> providerKey(mode).first().takeIf { it.isNotBlank() }?.let { ModelBackend.Claude(it, lightModel.first()) }
    AuthMode.GROK, AuthMode.GEMINI -> providerKey(mode).first().takeIf { it.isNotBlank() }?.let { key ->
        ModelBackend.Chat(mode, ModelProviders.endpoint(mode)!!, key)
    }
    // A local server may take no key; a server and a model are what it needs.
    AuthMode.COMPATIBLE -> compatibleBaseUrl.first().takeIf { it.isNotBlank() && model.first().isNotBlank() }?.let { base ->
        ModelBackend.Chat(mode, ModelProviders.compatibleEndpoint(base), providerKey(mode).first())
    }
}
