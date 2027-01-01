package com.lamsa.agent.app

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The "OpenAI-compatible" provider ([AuthMode.COMPATIBLE]): any server that speaks Chat Completions, reached at a
 * base URL the user enters or picks from [PRESETS]. Plain http is allowed only for loopback and private RFC1918 LAN
 * hosts; anything else needs https.
 */
object CompatibleEndpoints {
    const val FREELLMAPI_CATALOG_URL = "https://freellmapi.co/models.html"
    const val FREELLMAPI_PROVIDER_SOURCE_URL =
        "https://github.com/Srvankit/freellmapi/blob/main/docs/en/providers/01-supported-platforms.md"

    /** A known server: [baseUrl] ends with a slash; [needsKey] false for zero-key public or local servers. */
    data class Preset(val name: String, val baseUrl: String, val needsKey: Boolean = true)

    val PRESETS = listOf(
        // OpenAI-compatible API endpoints; availability and key requirements can change by provider.
        Preset("Pollinations (Free)", "https://text.pollinations.ai/openai/", needsKey = false),
        Preset("FreeLLMAPI (LAN router)", "http://192.168.1.10:3001/v1/", needsKey = true),
        Preset("OpenRouter", "https://openrouter.ai/api/v1/"),
        Preset("Groq", "https://api.groq.com/openai/v1/"),
        Preset("NVIDIA NIM", "https://integrate.api.nvidia.com/v1/"),
        Preset("Cerebras", "https://api.cerebras.ai/v1/"),
        Preset("SambaNova", "https://api.sambanova.ai/v1/"),
        Preset("Mistral", "https://api.mistral.ai/v1/"),
        Preset("GitHub Models", "https://models.github.ai/inference/"),
        Preset("HuggingFace", "https://router.huggingface.co/v1/"),
        Preset("Cohere", "https://api.cohere.ai/compatibility/v1/"),
        // Additional cloud & zero-key local LAN servers
        Preset("DeepSeek", "https://api.deepseek.com/v1/"),
        Preset("Together", "https://api.together.xyz/v1/"),
        Preset("Fireworks AI", "https://api.fireworks.ai/inference/v1/"),
        Preset("DeepInfra", "https://api.deepinfra.com/v1/openai/"),
        Preset("Perplexity", "https://api.perplexity.ai/"),
        Preset("Novita AI", "https://api.novita.ai/v3/openai/"),
        Preset("Hyperbolic", "https://api.hyperbolic.xyz/v1/"),
        Preset("Experiential Labs", "https://api.experientiallabs.ai/v1/"),
        Preset("CrowLLM", "https://crowllm.com/v1/"),
        Preset("B.AI", "https://api.b.ai/v1/"),
        Preset("AnyAPI", "https://api.anyapi.ai/v1/"),
        Preset("AMD Radeon Cloud", "https://developer.amd.com.cn/radeon/api/v1/"),
        Preset("Ollama Cloud", "https://ollama.com/v1/"),
        Preset("Kilo Gateway", "https://api.kilo.ai/api/gateway/v1/", needsKey = false),
        Preset("LLM7.io", "https://api.llm7.io/v1/"),
        Preset("OpenCode Zen", "https://opencode.ai/zen/v1/"),
        Preset("OVHcloud AI Endpoints", "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1/", needsKey = false),
        Preset("Agnes AI", "https://apihub.agnes-ai.com/v1/"),
        Preset("Reka", "https://api.reka.ai/v1/"),
        Preset("SiliconFlow", "https://api.siliconflow.com/v1/"),
        Preset("Routeway", "https://api.routeway.ai/v1/"),
        Preset("BazaarLink", "https://bazaarlink.ai/api/v1/"),
        Preset("AINative Studio", "https://api.ainative.studio/api/v1/"),
        Preset("Aion Labs", "https://api.aionlabs.ai/v1/"),
        Preset("Requesty", "https://router.requesty.ai/v1/"),
        Preset("NavyAI", "https://api.navy/v1/"),
        Preset("NaraRouter", "https://router.bynara.id/v1/"),
        Preset("SEA-LION", "https://api.sea-lion.ai/v1/"),
        Preset("OrcaRouter", "https://api.orcarouter.ai/v1/"),
        Preset("UnoRouter", "https://api.unorouter.com/v1/"),
        Preset("xKiro", "https://api.xkiro.com/v1/"),
        Preset("Baidu Qianfan", "https://qianfan.baidubce.com/v2/"),
        Preset("Volcengine Ark", "https://ark.cn-beijing.volces.com/api/v3/"),
        Preset("LongCat", "https://api.longcat.chat/openai/v1/"),
        Preset("iFlytek Spark", "https://spark-api-open.xf-yun.com/v1/"),
        Preset("Ollama", "http://localhost:11434/v1/", needsKey = false),
        Preset("LM Studio", "http://localhost:1234/v1/", needsKey = false),
    )

    /** Loopback hosts allowed by the coding egress policy; RFC1918 hosts are checked separately by [isAllowedCleartextHost]. */
    val CLEARTEXT_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

    /** True for loopback and private RFC1918 LAN hosts (e.g. Ollama / LM Studio on home Wi-Fi). */
    fun isAllowedCleartextHost(host: String): Boolean {
        val h = host.lowercase()
        if (h in CLEARTEXT_HOSTS || h.endsWith(".local")) return true
        val parts = h.split('.')
        if (parts.size == 4) {
            val octets = parts.map { it.toIntOrNull() }
            if (octets.all { it != null && it in 0..255 }) {
                val a = octets[0]!!
                val b = octets[1]!!
                if (a == 10) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
            }
        }
        return false
    }

    sealed interface Parsed {
        data class Ok(val baseUrl: String) : Parsed
        data object Invalid : Parsed
        /** http to a host other than loopback or private LAN: ask for https. */
        data object NeedsHttps : Parsed
    }

    /**
     * [raw] as a base URL ending with a slash: trimmed, a pasted `…/chat/completions` or `…/models` cut back to
     * the base, query and fragment dropped.
     */
    fun parse(raw: String): Parsed {
        val text = raw.trim()
        if (text.isEmpty()) return Parsed.Invalid
        val url = text.toHttpUrlOrNull() ?: return Parsed.Invalid
        if (url.scheme == "http" && !isAllowedCleartextHost(url.host)) return Parsed.NeedsHttps
        val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        when {
            segments.takeLast(2) == listOf("chat", "completions") -> repeat(2) { segments.removeAt(segments.lastIndex) }
            segments.lastOrNull() == "models" -> segments.removeAt(segments.lastIndex)
        }
        val path = segments.joinToString("/") { it }
        val base = url.newBuilder().query(null).fragment(null).encodedPath("/" + if (path.isEmpty()) "" else "$path/").build()
        return Parsed.Ok(base.toString())
    }

    /** The host shown in Settings and the drawer ("openrouter.ai", "localhost:11434"). */
    fun displayHost(baseUrl: String): String {
        val url = baseUrl.toHttpUrlOrNull() ?: return baseUrl
        val defaultPort = if (url.scheme == "https") 443 else 80
        return if (url.port == defaultPort) url.host else "${url.host}:${url.port}"
    }
}
