package com.nova.ai.ai

import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/** Single entry point the rest of the app uses to talk to the selected model. */
@Singleton
class LlmService @Inject constructor(
    private val settings: SettingsRepository,
    private val keys: SecureKeyStore,
    private val openAi: OpenAiCompatibleProvider,
    private val gemini: GeminiProvider,
) {
    fun configFor(id: ProviderId, s: AppSettings, requireModel: Boolean = true): ProviderConfig {
        val key = keys.get(id.keyName).orEmpty()
        if (id.keyRequired && key.isBlank()) {
            throw MissingConfigException("No ${id.label} API key yet. Add one in Settings → AI Models.")
        }
        val model = s.modelFor(id).trim()
        if (requireModel && model.isBlank()) throw MissingConfigException("Choose a ${id.label} model in Settings → AI Models.")
        val baseUrl = s.baseUrlFor(id).trim()
        if (baseUrl.isBlank()) throw MissingConfigException("Set a base URL for ${id.label} in Settings → AI Models.")
        return ProviderConfig(id, model, baseUrl, key, s.temperature.toDouble())
    }

    private fun providerFor(id: ProviderId): LlmProvider = if (id == ProviderId.GEMINI) gemini else openAi

    suspend fun isConfigured(): Boolean = runCatching { configFor(settings.current().provider, settings.current()) }.isSuccess

    fun stream(request: LlmRequest): Flow<String> = flow {
        val s = settings.current()
        val config = configFor(s.provider, s)
        emitAll(providerFor(config.provider).stream(config, request))
    }

    suspend fun complete(request: LlmRequest): String {
        val s = settings.current()
        val config = configFor(s.provider, s)
        return providerFor(config.provider).complete(config, request)
    }

    suspend fun listModels(id: ProviderId): List<String> {
        val config = configFor(id, settings.current(), requireModel = false)
        return providerFor(id).listModels(config)
    }

    /** Sends a tiny prompt to verify key, model and connectivity. */
    suspend fun testConnection(id: ProviderId): String {
        val config = configFor(id, settings.current())
        val reply = providerFor(id).complete(
            config,
            LlmRequest(system = "", messages = listOf(ChatMessage(Role.USER, "Reply with exactly: NOVA online")), temperature = 0.0),
        )
        return reply.trim().take(200)
    }
}
