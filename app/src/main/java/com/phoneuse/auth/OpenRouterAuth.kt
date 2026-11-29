package com.phoneuse.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * OpenRouter user-controlled API key flow (OAuth PKCE).
 * The existing LoopbackLogin supplies a random verifier/state and hosts a temporary 127.0.0.1 callback.
 */
object OpenRouterAuth {
    const val BASE_URL = "https://openrouter.ai/api/v1/"
    private const val AUTHORIZE_URL = "https://openrouter.ai/auth"
    private const val EXCHANGE_URL = "https://openrouter.ai/api/v1/auth/keys"
    private val json = Json { ignoreUnknownKeys = true }

    fun authorizeUrl(redirectUri: String, challenge: String, state: String): String {
        // OpenRouter returns to callback_url with ?code=; keep the one-time state in that URL as a CSRF guard.
        val callback = redirectUri.toHttpUrl().newBuilder()
            .addQueryParameter("state", state)
            .build()
            .toString()
        return AUTHORIZE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("callback_url", callback)
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    suspend fun exchange(http: OkHttpClient, code: String, verifier: String): String =
        withContext(Dispatchers.IO) {
            require(code.isNotBlank()) { "OpenRouter did not return an authorization code" }
            require(verifier.isNotBlank()) { "Missing PKCE verifier; restart the connection flow" }
            val payload = buildJsonObject {
                put("code", code)
                put("code_verifier", verifier)
                put("code_challenge_method", "S256")
            }.toString()
            val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(EXCHANGE_URL)
                .post(body)
                .header("Accept", "application/json")
                .build()
            try {
                http.newBuilder()
                    .callTimeout(java.time.Duration.ofSeconds(25))
                    .build()
                    .newCall(request)
                    .execute()
                    .use { response ->
                        val raw = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            throw AuthException("OpenRouter authorization exchange failed (HTTP ${response.code})", response.code)
                        }
                        val key = runCatching {
                            json.parseToJsonElement(raw).jsonObject["key"]?.jsonPrimitive?.content
                        }.getOrNull()?.takeIf { it.startsWith("sk-or-") && it.length > 20 }
                            ?: throw AuthException("OpenRouter response did not contain a valid user API key")
                        key
                    }
            } catch (e: IOException) {
                throw AuthException("Network error while connecting to OpenRouter")
            }
        }
}
