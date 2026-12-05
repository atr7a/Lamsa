package com.lamsa.agent.models

import java.io.File

data class LocalGgufModelSpec(
    val filePath: String,
    val contextTokens: Int = 4096,
    val threads: Int = 4,
)

/**
 * Clean abstraction for offline on-device GGUF LLM inference (llama.cpp / MediaPipe / MLC).
 */
interface LocalLlmEngine {
    val isLoaded: Boolean
    suspend fun load(spec: LocalGgufModelSpec): Result<Unit>
    suspend fun generate(prompt: String, maxTokens: Int = 512): Result<String>
    fun unload()

    companion object {
        fun validateModelFile(file: File): Boolean =
            file.isFile && file.name.endsWith(".gguf", ignoreCase = true) && file.length() > 0L
    }
}
