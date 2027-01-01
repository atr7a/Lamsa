package com.lamsa.agent.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

enum class ProviderProtocol {
    OPENAI_SSE,
    OLLAMA_NDJSON,
    ANTHROPIC_NATIVE,
    GEMINI_NATIVE,
}

data class ProviderTemplate(
    val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: ProviderProtocol,
    val requiresApiKey: Boolean = true,
    val supportsReasoningEffort: Boolean = true,
    val supportsOllamaOptions: Boolean = false,
    val defaultModel: String = "",
)

data class OllamaRuntimeOptions(
    val numCtx: Int = 8192,
    val keepAlive: String = "10m",
    val reasoningEffort: String? = null,
)

data class ConnectionProbeResult(
    val ok: Boolean,
    val latencyMs: Long,
    val statusCode: Int?,
    val toolCallingSupported: Boolean,
    val message: String,
)

data class StreamCompletionResult(
    val thinking: String,
    val answer: String,
    val toolCalls: List<InputItem.FunctionCall>,
    val aborted: Boolean = false,
)

/**
 * Multi-API streaming engine supporting cloud OpenAI-compatible providers (NVIDIA NIM, OpenRouter, Groq,
 * DeepSeek, Together, Mistral), native Anthropic/Gemini endpoints, and LAN Ollama/LM Studio servers with
 * real SSE + NDJSON streaming, `num_ctx`, `keep_alive`, `reasoning_effort`, live model discovery,
 * connection+tool-call probing, and instant OkHttp call cancellation.
 *
 * Intentionally does NOT bundle any local `.gguf` weights inside the APK.
 */
class UnifiedMultiApiEngine(
    private val http: OkHttpClient = OkHttpClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val activeCall = AtomicReference<Call?>(null)

    /** Immediately aborts the active HTTP streaming call (Stop button). */
    fun abortActiveStream() {
        activeCall.getAndSet(null)?.cancel()
    }

    /** Fetches available model IDs from either OpenAI `GET /models` or Ollama `GET /api/tags`. */
    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String = "",
        protocol: ProviderProtocol = ProviderProtocol.OPENAI_SSE,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = baseUrl.trimEnd('/')
            val url = if (protocol == ProviderProtocol.OLLAMA_NDJSON || normalized.endsWith(":11434")) {
                "${normalized.removeSuffix("/v1")}/api/tags"
            } else {
                "$normalized/models"
            }
            val req = Request.Builder()
                .url(url)
                .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${body.take(240)}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                root["error"]?.let { throw IOException("Provider error: $it") }
                val modelsArr = (root["models"] as? JsonArray) ?: (root["data"] as? JsonArray) ?: return@use emptyList()
                modelsArr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    ((obj["id"] ?: obj["name"]) as? JsonPrimitive)?.contentOrNull
                        ?.removePrefix("models/")
                        ?.takeIf { it.isNotBlank() }
                }.distinct()
            }
        }
    }

    /**
     * Real connection + tool-calling diagnostic probe for Settings.
     * Sends a lightweight chat completion request with a dummy `ping_probe` tool declaration.
     */
    suspend fun testConnectionAndToolCalling(
        baseUrl: String,
        apiKey: String,
        model: String,
        protocol: ProviderProtocol = ProviderProtocol.OPENAI_SSE,
    ): ConnectionProbeResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val normalized = baseUrl.trimEnd('/')
            val (url, payload) = if (protocol == ProviderProtocol.OLLAMA_NDJSON) {
                val rootUrl = normalized.removeSuffix("/v1")
                "$rootUrl/api/chat" to buildJsonObject {
                    put("model", model)
                    put("stream", false)
                    put("messages", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", "Call ping_probe now.")
                        })
                    })
                    put("tools", buildJsonArray {
                        add(probeToolJson())
                    })
                    put("tool_choice", "required")
                }.toString()
            } else {
                "$normalized/chat/completions" to buildJsonObject {
                    put("model", model)
                    put("stream", false)
                    put("max_tokens", 64)
                    put("messages", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", "Reply OK or call ping_probe.")
                        })
                    })
                    put("tools", buildJsonArray {
                        add(probeToolJson())
                    })
                }.toString()
            }
            val req = Request.Builder()
                .url(url)
                .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            http.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ConnectionProbeResult(
                        ok = false,
                        latencyMs = latency,
                        statusCode = resp.code,
                        toolCallingSupported = false,
                        message = "HTTP ${resp.code}: ${body.take(200)}",
                    )
                }
                val error = runCatching { json.parseToJsonElement(body).jsonObject["error"] }.getOrNull()
                if (error != null) {
                    return@withContext ConnectionProbeResult(
                        ok = false,
                        latencyMs = latency,
                        statusCode = resp.code,
                        toolCallingSupported = false,
                        message = "HTTP ${resp.code}: $error",
                    )
                }
                val hasTools = body.contains("\"tool_calls\"") && body.contains("\"ping_probe\"")
                ConnectionProbeResult(
                    ok = true,
                    latencyMs = latency,
                    statusCode = resp.code,
                    toolCallingSupported = hasTools,
                    message = "Connected to $model in ${latency}ms (tool schema accepted).",
                )
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ConnectionProbeResult(
                ok = false,
                latencyMs = latency,
                statusCode = null,
                toolCallingSupported = false,
                message = e.message ?: e.javaClass.simpleName,
            )
        }
    }

    /**
     * Streams live reasoning + answer deltas from an OpenAI-compatible SSE endpoint
     * (NVIDIA NIM, OpenRouter, Groq, DeepSeek, Together, Mistral, LM Studio).
     */
    suspend fun streamOpenAiSse(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        reasoningEffort: String? = null,
        temperature: Float? = null,
        maxTokens: Int? = null,
        onThinkingDelta: (String) -> Unit = {},
        onAnswerDelta: (String) -> Unit = {},
    ): StreamCompletionResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", model)
            put("stream", true)
            reasoningEffort?.takeIf { it.isNotBlank() }?.let { put("reasoning_effort", it) }
            temperature?.let { put("temperature", it) }
            maxTokens?.takeIf { it > 0 }?.let { put("max_tokens", it) }
            put("messages", buildJsonArray {
                if (systemPrompt.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userMessage)
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeStreamingCall(req) { response ->
            val source = response.body?.source() ?: throw IOException("Empty SSE stream body")
            val sse = SseParser()
            val parser = ThinkingStreamParser()
            val fullThinking = StringBuilder()
            val fullAnswer = StringBuilder()

            fun emitChunk(chunk: ParsedStreamChunk) {
                if (chunk.thinkingDelta.isNotEmpty()) {
                    fullThinking.append(chunk.thinkingDelta)
                    onThinkingDelta(chunk.thinkingDelta)
                }
                if (chunk.answerDelta.isNotEmpty()) {
                    fullAnswer.append(chunk.answerDelta)
                    onAnswerDelta(chunk.answerDelta)
                }
            }

            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line()
                val event = if (line == null) sse.feed("") else sse.feed(line)
                if (event != null) {
                    val data = event.data.trim()
                    if (data == "[DONE]") break
                    val obj = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull()
                    obj?.get("error")?.let { providerError ->
                        throw ModelException(
                            status = 200,
                            message = "Provider returned error: $providerError",
                            retryable = false,
                        )
                    }
                    val choice = (obj?.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject
                    val delta = (choice?.get("delta") as? JsonObject) ?: (choice?.get("message") as? JsonObject)
                    if (delta != null) {
                        val reasoning = (delta["reasoning_content"] as? JsonPrimitive)?.contentOrNull
                            ?: (delta["thinking"] as? JsonPrimitive)?.contentOrNull
                            ?: (delta["reasoning"] as? JsonPrimitive)?.contentOrNull
                        emitChunk(parser.feedReasoning(reasoning))
                        val content = (delta["content"] as? JsonPrimitive)?.contentOrNull
                        emitChunk(parser.feedContent(content))
                    }
                }
                if (line == null) break
            }
            emitChunk(parser.flush())
            StreamCompletionResult(
                thinking = fullThinking.toString(),
                answer = fullAnswer.toString(),
                toolCalls = emptyList(),
            )
        }
    }

    /**
     * Streams via OpenAI-compatible SSE with automatic [com.lamsa.agent.models.RuntimeModelFallback]
     * rotation whenever a model returns HTTP 429 (rate limited) or transient 5xx.
     */
    suspend fun streamOpenAiSseWithFallback(
        baseUrl: String,
        apiKey: String,
        preferredModel: String,
        systemPrompt: String,
        userMessage: String,
        fallback: com.lamsa.agent.models.RuntimeModelFallback = com.lamsa.agent.models.RuntimeModelFallback(),
        maxAttempts: Int = 2,
        reasoningEffort: String? = null,
        temperature: Float? = null,
        maxTokens: Int? = null,
        onModelSelected: (String) -> Unit = {},
        onThinkingDelta: (String) -> Unit = {},
        onAnswerDelta: (String) -> Unit = {},
    ): StreamCompletionResult {
        var lastError: ModelException? = null
        val tried = LinkedHashSet<String>()
        repeat(maxAttempts.coerceAtLeast(1)) {
            val activeModel = fallback.selectActiveModel(preferredModel)
            if (!tried.add(activeModel)) return@repeat
            onModelSelected(activeModel)
            try {
                return streamOpenAiSse(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = activeModel,
                    systemPrompt = systemPrompt,
                    userMessage = userMessage,
                    reasoningEffort = reasoningEffort,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    onThinkingDelta = onThinkingDelta,
                    onAnswerDelta = onAnswerDelta,
                )
            } catch (e: ModelException) {
                lastError = e
                val code = e.status ?: 0
                if (code == 429 || code in 500..599) {
                    fallback.recordFailure(activeModel, code)
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: ModelException(null, "All fallback models failed.")
    }

    /**
     * Streams live reasoning + answer deltas from an Ollama native NDJSON `/api/chat` endpoint,
     * supporting `num_ctx`, `keep_alive`, `temperature`, `num_predict` (`max_tokens`),
     * `message.thinking`, and inline `<think>` tags.
     */
    suspend fun streamOllamaNdjson(
        baseUrl: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        ollamaOptions: OllamaRuntimeOptions = OllamaRuntimeOptions(),
        temperature: Float? = null,
        maxTokens: Int? = null,
        onThinkingDelta: (String) -> Unit = {},
        onAnswerDelta: (String) -> Unit = {},
    ): StreamCompletionResult = withContext(Dispatchers.IO) {
        val rootUrl = baseUrl.trimEnd('/').removeSuffix("/v1")
        val body = buildJsonObject {
            put("model", model)
            put("stream", true)
            put("keep_alive", ollamaOptions.keepAlive)
            put("options", buildJsonObject {
                put("num_ctx", ollamaOptions.numCtx)
                temperature?.let { put("temperature", it) }
                maxTokens?.takeIf { it > 0 }?.let { put("num_predict", it) }
            })
            put("messages", buildJsonArray {
                if (systemPrompt.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userMessage)
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("$rootUrl/api/chat")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeStreamingCall(req) { response ->
            val source = response.body?.source() ?: throw IOException("Empty NDJSON stream body")
            val parser = ThinkingStreamParser()
            val fullThinking = StringBuilder()
            val fullAnswer = StringBuilder()

            fun emitChunk(chunk: ParsedStreamChunk) {
                if (chunk.thinkingDelta.isNotEmpty()) {
                    fullThinking.append(chunk.thinkingDelta)
                    onThinkingDelta(chunk.thinkingDelta)
                }
                if (chunk.answerDelta.isNotEmpty()) {
                    fullAnswer.append(chunk.answerDelta)
                    onAnswerDelta(chunk.answerDelta)
                }
            }

            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val obj = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: continue
                obj["error"]?.let { providerError ->
                    throw ModelException(
                        status = 200,
                        message = "Provider returned error: $providerError",
                        retryable = false,
                    )
                }
                val msg = obj["message"] as? JsonObject
                if (msg != null) {
                    val thinking = (msg["thinking"] as? JsonPrimitive)?.contentOrNull
                        ?: (msg["reasoning_content"] as? JsonPrimitive)?.contentOrNull
                    emitChunk(parser.feedReasoning(thinking))
                    val content = (msg["content"] as? JsonPrimitive)?.contentOrNull
                    emitChunk(parser.feedContent(content))
                }
                if ((obj["done"] as? JsonPrimitive)?.contentOrNull == "true") break
            }
            emitChunk(parser.flush())
            StreamCompletionResult(
                thinking = fullThinking.toString(),
                answer = fullAnswer.toString(),
                toolCalls = emptyList(),
            )
        }
    }

    private suspend fun executeStreamingCall(
        request: Request,
        reader: suspend (okhttp3.Response) -> StreamCompletionResult,
    ): StreamCompletionResult = coroutineScope {
        val call = http.newCall(request)
        activeCall.set(call)
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    throw ModelException(
                        status = resp.code,
                        message = "HTTP ${resp.code}: ${err.take(300).ifBlank { "empty response body" }}",
                    )
                }
                reader(resp)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (call.isCanceled()) {
                StreamCompletionResult(thinking = "", answer = "", toolCalls = emptyList(), aborted = true)
            } else {
                throw ModelException(null, "Network error: ${e.message}", failure = ModelFailure.NETWORK)
            }
        } finally {
            activeCall.compareAndSet(call, null)
            watcher.cancel()
        }
    }

    private fun probeToolJson() = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", "ping_probe")
            put("description", "Health check probe tool.")
            put("parameters", buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            })
        })
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        /** Built-in one-tap provider templates (zero bundled .gguf weights). */
        val TEMPLATES: List<ProviderTemplate> = listOf(
            ProviderTemplate(
                id = "nvidia_nim",
                name = "NVIDIA NIM",
                baseUrl = "https://integrate.api.nvidia.com/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "deepseek-ai/deepseek-r1",
            ),
            ProviderTemplate(
                id = "openrouter",
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "anthropic/claude-3.7-sonnet",
            ),
            ProviderTemplate(
                id = "groq",
                name = "Groq",
                baseUrl = "https://api.groq.com/openai/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "llama-3.3-70b-versatile",
            ),
            ProviderTemplate(
                id = "deepseek",
                name = "DeepSeek",
                baseUrl = "https://api.deepseek.com/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "deepseek-reasoner",
            ),
            ProviderTemplate(
                id = "together",
                name = "Together",
                baseUrl = "https://api.together.xyz/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "Qwen/Qwen2.5-72B-Instruct-Turbo",
            ),
            ProviderTemplate(
                id = "mistral",
                name = "Mistral",
                baseUrl = "https://api.mistral.ai/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = true,
                defaultModel = "mistral-large-latest",
            ),
            ProviderTemplate(
                id = "anthropic",
                name = "Anthropic Claude",
                baseUrl = "https://api.anthropic.com/v1/",
                protocol = ProviderProtocol.ANTHROPIC_NATIVE,
                requiresApiKey = true,
                defaultModel = ClaudeClient.DEFAULT_MODEL,
            ),
            ProviderTemplate(
                id = "gemini",
                name = "Google Gemini",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
                protocol = ProviderProtocol.GEMINI_NATIVE,
                requiresApiKey = true,
                defaultModel = "gemini-2.5-flash",
            ),
            ProviderTemplate(
                id = "ollama_lan",
                name = "Ollama (LAN / Local)",
                baseUrl = "http://localhost:11434/",
                protocol = ProviderProtocol.OLLAMA_NDJSON,
                requiresApiKey = false,
                supportsOllamaOptions = true,
                defaultModel = "qwen2.5:14b",
            ),
            ProviderTemplate(
                id = "lm_studio_lan",
                name = "LM Studio (LAN / Local)",
                baseUrl = "http://localhost:1234/v1/",
                protocol = ProviderProtocol.OPENAI_SSE,
                requiresApiKey = false,
                supportsOllamaOptions = false,
                defaultModel = "local-model",
            ),
        )
    }
}
