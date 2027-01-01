package com.lamsa.agent.models

enum class ProviderProtocol {
    OPENAI_COMPATIBLE,
    ANTHROPIC,
    GEMINI,
    LOCAL_GGUF,
}

data class ModelProviderPreset(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val defaultModel: String,
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI_COMPATIBLE,
    val supportsVision: Boolean = true,
    val supportsOAuth: Boolean = false,
    val isLocalLan: Boolean = false,
)

/**
 * Comprehensive ModelHub catalog covering cloud, vision-grounding, and local LAN/GGUF providers.
 */
object ProviderCatalog {
    val presets: List<ModelProviderPreset> = listOf(
        ModelProviderPreset("openai", "OpenAI (API / OAuth)", "https://api.openai.com/v1", "gpt-5", supportsOAuth = true),
        ModelProviderPreset("claude", "Anthropic Claude", "https://api.anthropic.com/v1", "claude-sonnet-4-5", ProviderProtocol.ANTHROPIC),
        ModelProviderPreset("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-pro", ProviderProtocol.GEMINI),
        ModelProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", supportsVision = false),
        ModelProviderPreset("grok", "xAI Grok", "https://api.x.ai/v1", "grok-3"),
        ModelProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "anthropic/claude-sonnet-4"),
        ModelProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", supportsVision = false),
        ModelProviderPreset(
            "freellmapi",
            "FreeLLMAPI (self-hosted router; 34 free providers / 635 endpoints)",
            "http://192.168.1.10:3001/v1",
            "auto",
            isLocalLan = true,
        ),
        ModelProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "llama-3.3-70b"),
        ModelProviderPreset("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "Meta-Llama-3.3-70B-Instruct"),
        ModelProviderPreset("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "meta/llama-3.3-70b-instruct"),
        ModelProviderPreset("together", "Together AI", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        ModelProviderPreset("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1", "accounts/fireworks/models/llama-v3p3-70b-instruct"),
        ModelProviderPreset("deepinfra", "DeepInfra", "https://api.deepinfra.com/v1/openai", "meta-llama/Llama-3.3-70B-Instruct"),
        ModelProviderPreset("mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-large-latest"),
        ModelProviderPreset("cohere", "Cohere", "https://api.cohere.ai/compatibility/v1", "command-r-plus"),
        ModelProviderPreset("perplexity", "Perplexity", "https://api.perplexity.ai", "sonar"),
        ModelProviderPreset("novita", "Novita AI", "https://api.novita.ai/v3/openai", "meta-llama/llama-3.3-70b-instruct"),
        ModelProviderPreset("hyperbolic", "Hyperbolic", "https://api.hyperbolic.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct"),
        ModelProviderPreset("github_models", "GitHub Models", "https://models.github.ai/inference", "openai/gpt-4.1"),
        ModelProviderPreset("cloudflare_ai", "Cloudflare AI", "https://gateway.ai.cloudflare.com/v1", "workers-ai"),
        ModelProviderPreset("modelscope", "ModelScope", "https://api-inference.modelscope.cn/v1", "Qwen/Qwen2.5-72B-Instruct"),
        ModelProviderPreset("pollinations", "Pollinations (free)", "https://text.pollinations.ai/openai", "openai", supportsOAuth = false),
        ModelProviderPreset("dashscope", "Alibaba DashScope (GUI-Owl-1.5)", "https://dashscope.aliyuncs.com/compatible-mode/v1", "gui-owl-1.5"),
        ModelProviderPreset("zhipu", "Zhipu (AutoGLM-Phone-9B)", "https://open.bigmodel.cn/api/paas/v4", "autoglm-phone-9b"),
        ModelProviderPreset("huggingface", "HuggingFace Inference", "https://router.huggingface.co/v1", "Qwen/Qwen2.5-VL-72B-Instruct"),
        ModelProviderPreset("ollama_lan", "Ollama (LAN)", "http://192.168.1.10:11434/v1", "qwen2.5:7b", isLocalLan = true),
        ModelProviderPreset("lmstudio_lan", "LM Studio (LAN)", "http://192.168.1.10:1234/v1", "local-model", isLocalLan = true),
        ModelProviderPreset("local_gguf", "On-Device GGUF (Offline)", "local://gguf", "qwen2.5-3b-instruct-q4_k_m.gguf", ProviderProtocol.LOCAL_GGUF, supportsVision = false, isLocalLan = true),
    )

    fun byId(id: String): ModelProviderPreset? = presets.firstOrNull { it.id.equals(id, ignoreCase = true) }

    fun customOpenAiCompatible(id: String, name: String, baseUrl: String, model: String, vision: Boolean = true): ModelProviderPreset =
        ModelProviderPreset(id = id, displayName = name, baseUrl = baseUrl.trimEnd('/'), defaultModel = model, supportsVision = vision)
}
