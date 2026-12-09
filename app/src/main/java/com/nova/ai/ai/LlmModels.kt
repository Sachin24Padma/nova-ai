package com.nova.ai.ai

import com.nova.ai.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow

enum class Role { SYSTEM, USER, ASSISTANT }

data class ChatMessage(val role: Role, val content: String)

data class LlmRequest(
    val system: String,
    val messages: List<ChatMessage>,
    val jsonMode: Boolean = false,
    val temperature: Double? = null,
)

/**
 * Supported providers. Default model names are only starting points — use
 * "Fetch models" in Settings → AI Models to pick from what your key can access.
 */
enum class ProviderId(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyName: String,
    val keyRequired: Boolean,
) {
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", SecureKeyStore.OPENAI, true),
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash", SecureKeyStore.GEMINI, true),
    CUSTOM("Custom (OpenAI-compatible)", "http://localhost:11434/v1", "llama3.1", SecureKeyStore.CUSTOM, false),
}

data class ProviderConfig(
    val provider: ProviderId,
    val model: String,
    val baseUrl: String,
    val apiKey: String,
    val temperature: Double,
)

class LlmException(message: String, val httpCode: Int? = null) : Exception(message)

class MissingConfigException(message: String) : Exception(message)

interface LlmProvider {
    /** Emits text deltas as they arrive. Throws [LlmException] on provider errors. */
    fun stream(config: ProviderConfig, request: LlmRequest): Flow<String>

    suspend fun complete(config: ProviderConfig, request: LlmRequest): String

    suspend fun listModels(config: ProviderConfig): List<String>
}
