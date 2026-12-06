package com.lamsa.agent.models

import org.json.JSONArray
import org.json.JSONObject

/**
 * Real-time stream parser that separates reasoning/thinking blocks
 * (`reasoning_content`, `thinking`, or `<think>...</think>` tags)
 * from the final user-facing answer while keeping live tool/MCP events distinct.
 */
class ThinkingStreamParser {

    data class StreamDelta(
        val thinkingDelta: String = "",
        val answerDelta: String = "",
        val isThinkingPhase: Boolean = false,
    )

    private val tagBuffer = StringBuilder()
    private var insideThinkTag = false

    fun reset() {
        tagBuffer.clear()
        insideThinkTag = false
    }

    fun consume(
        contentChunk: String = "",
        reasoningChunk: String = "",
    ): StreamDelta {
        val outThinking = StringBuilder()
        val outAnswer = StringBuilder()

        if (reasoningChunk.isNotEmpty()) {
            outThinking.append(reasoningChunk)
        }

        if (contentChunk.isNotEmpty()) {
            tagBuffer.append(contentChunk)
            drainTags(outThinking, outAnswer)
        }

        return StreamDelta(
            thinkingDelta = outThinking.toString(),
            answerDelta = outAnswer.toString(),
            isThinkingPhase = insideThinkTag || (reasoningChunk.isNotEmpty() && outAnswer.isEmpty()),
        )
    }

    fun flush(): StreamDelta {
        val remaining = tagBuffer.toString()
        tagBuffer.clear()
        val res = if (insideThinkTag) {
            StreamDelta(thinkingDelta = remaining, isThinkingPhase = false)
        } else {
            StreamDelta(answerDelta = remaining, isThinkingPhase = false)
        }
        insideThinkTag = false
        return res
    }

    private fun drainTags(outThinking: StringBuilder, outAnswer: StringBuilder) {
        val openTag = "<think>"
        val closeTag = "</think>"

        while (tagBuffer.isNotEmpty()) {
            val current = tagBuffer.toString()
            if (!insideThinkTag) {
                val idx = current.indexOf(openTag, ignoreCase = true)
                if (idx >= 0) {
                    val before = current.substring(0, idx)
                    if (before.isNotEmpty()) outAnswer.append(before)
                    tagBuffer.delete(0, idx + openTag.length)
                    insideThinkTag = true
                    continue
                }
                val partialIdx = partialSuffixLength(current.lowercase(), openTag)
                val safeLen = current.length - partialIdx
                if (safeLen > 0) {
                    outAnswer.append(current.substring(0, safeLen))
                    tagBuffer.delete(0, safeLen)
                }
                break
            } else {
                val idx = current.indexOf(closeTag, ignoreCase = true)
                if (idx >= 0) {
                    val thought = current.substring(0, idx)
                    if (thought.isNotEmpty()) outThinking.append(thought)
                    tagBuffer.delete(0, idx + closeTag.length)
                    insideThinkTag = false
                    continue
                }
                val partialIdx = partialSuffixLength(current.lowercase(), closeTag)
                val safeLen = current.length - partialIdx
                if (safeLen > 0) {
                    outThinking.append(current.substring(0, safeLen))
                    tagBuffer.delete(0, safeLen)
                }
                break
            }
        }
    }

    private fun partialSuffixLength(text: String, marker: String): Int {
        val maxCheck = minOf(text.length, marker.length - 1)
        for (len in maxCheck downTo 1) {
            if (text.endsWith(marker.substring(0, len))) {
                return len
            }
        }
        return 0
    }
}

enum class ProviderPreset(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val isLocalLan: Boolean = false,
    val requiresApiKey: Boolean = true,
) {
    NVIDIA_NIM("nvidia_nim", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1"),
    OPENROUTER("openrouter", "OpenRouter", "https://openrouter.ai/api/v1"),
    GROQ("groq", "Groq", "https://api.groq.com/openai/v1"),
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com/v1"),
    TOGETHER("together", "Together AI", "https://api.together.xyz/v1"),
    MISTRAL("mistral", "Mistral AI", "https://api.mistral.ai/v1"),
    OPENAI_COMPATIBLE("openai_compat", "Custom OpenAI-Compatible", "https://api.openai.com/v1"),
    OLLAMA_LAN("ollama_lan", "Ollama (LAN)", "http://192.168.1.10:11434", isLocalLan = true, requiresApiKey = false),
    LM_STUDIO_LAN("lm_studio_lan", "LM Studio (LAN)", "http://192.168.1.10:1234/v1", isLocalLan = true, requiresApiKey = false),
    ANTHROPIC("anthropic", "Anthropic Claude", "https://api.anthropic.com/v1"),
    GEMINI("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta"),
}

data class InferenceRequestConfig(
    val preset: ProviderPreset,
    val baseUrl: String,
    val model: String,
    val temperature: Double = 0.2,
    val maxTokens: Int = 4096,
    val reasoningEffort: String = "medium", // off | low | medium | high
    val ollamaNumCtx: Int? = 8192,
    val ollamaKeepAlive: String? = "15m",
)

object MultiProviderPayloadBuilder {

    fun buildChatPayload(
        config: InferenceRequestConfig,
        systemPrompt: String,
        userPrompt: String,
        stream: Boolean = true,
        toolNames: List<String> = emptyList(),
    ): JSONObject {
        if (config.preset == ProviderPreset.OLLAMA_LAN) {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
                .put(JSONObject().put("role", "user").put("content", userPrompt))
            val options = JSONObject().put("temperature", config.temperature)
            if (config.ollamaNumCtx != null) {
                options.put("num_ctx", config.ollamaNumCtx)
            }
            return JSONObject()
                .put("model", config.model)
                .put("messages", messages)
                .put("stream", stream)
                .put("options", options)
                .apply {
                    if (!config.ollamaKeepAlive.isNullOrBlank()) {
                        put("keep_alive", config.ollamaKeepAlive)
                    }
                    if (config.reasoningEffort != "off") {
                        put("think", true)
                    }
                }
        }

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userPrompt))

        val payload = JSONObject()
            .put("model", config.model)
            .put("messages", messages)
            .put("temperature", config.temperature)
            .put("max_tokens", config.maxTokens)
            .put("stream", stream)

        if (config.reasoningEffort != "off") {
            payload.put("reasoning_effort", config.reasoningEffort)
        }

        if (toolNames.isNotEmpty()) {
            val toolsArr = JSONArray()
            for (name in toolNames) {
                toolsArr.put(
                    JSONObject()
                        .put("type", "function")
                        .put("function", JSONObject().put("name", name)),
                )
            }
            payload.put("tools", toolsArr)
        }
        return payload
    }
}
