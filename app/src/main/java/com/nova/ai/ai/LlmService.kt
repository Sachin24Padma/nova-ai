package com.nova.ai.ai

import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.IOException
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

    /** Models tried, in order, when the chosen one is overloaded ("high demand"), rate limited or briefly down. */
    fun fallbackModelsFor(id: ProviderId, current: String) = fallbackModels(id, current)

    internal fun fallbackModels(id: ProviderId, current: String): List<String> {
        val list = when (id) {
            ProviderId.GEMINI -> listOf("gemini-2.0-flash", "gemini-2.5-flash-lite", "gemini-1.5-flash")
            ProviderId.OPENAI -> listOf("gpt-4o-mini")
            else -> emptyList()
        }
        return list.filter { !it.equals(current.removePrefix("models/"), ignoreCase = true) }.take(2)
    }

    internal fun isTransient(e: Throwable): Boolean = when (e) {
        is LlmException -> e.httpCode in listOf(408, 429, 500, 502, 503, 504)
        is IOException -> true
        else -> false
    }

    /** Same request, with short retries and then lighter fallback models. Never retries after text has started streaming. */
    fun stream(request: LlmRequest): Flow<String> = flow {
        val s = settings.current()
        val base = configFor(s.provider, s)
        val models = listOf(base.model) + fallbackModels(base.provider, base.model)
        var lastError: Throwable? = null
        for ((index, model) in models.withIndex()) {
            val config = base.copy(model = model)
            val attempts = if (index == 0) 2 else 1
            for (attempt in 1..attempts) {
                var emitted = false
                try {
                    coroutineScope {
                        val ch = providerFor(config.provider).stream(config, request).produceIn(this)
                        val first = withTimeoutOrNull(FIRST_TOKEN_MS) { ch.receiveCatching() }
                        if (first == null) {
                            ch.cancel()
                            throw LlmException("The model did not start answering within ${FIRST_TOKEN_MS / 1000}s", 408)
                        }
                        first.exceptionOrNull()?.let { throw it }
                        first.getOrNull()?.let { emitted = true; emit(it) }
                        for (chunk in ch) { emitted = true; emit(chunk) }
                    }
                    return@flow
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (emitted || !isTransient(e)) throw e
                    lastError = e
                    if (attempt < attempts) delay(1500L * attempt)
                }
            }
        }
        throw LlmException(
            "The AI model is very busy right now (high demand) and the backup models were busy too. Please try again in a minute, or pick another model in Settings → AI models. (${lastError?.message.orEmpty().take(120)})",
            (lastError as? LlmException)?.httpCode,
        )
    }

    suspend fun complete(request: LlmRequest): String {
        val s = settings.current()
        val base = configFor(s.provider, s)
        val models = listOf(base.model) + fallbackModels(base.provider, base.model)
        var lastError: Throwable? = null
        for ((index, model) in models.withIndex()) {
            val config = base.copy(model = model)
            val attempts = if (index == 0) 2 else 1
            for (attempt in 1..attempts) {
                try {
                    return withTimeoutOrNull(COMPLETE_MS) { providerFor(config.provider).complete(config, request) }
                        ?: throw LlmException("The model did not answer within ${COMPLETE_MS / 1000}s", 408)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!isTransient(e)) throw e
                    lastError = e
                    if (attempt < attempts) delay(1500L * attempt)
                }
            }
        }
        throw LlmException(
            "The AI model is very busy right now (high demand) and the backup models were busy too. Please try again in a minute, or pick another model in Settings → AI models. (${lastError?.message.orEmpty().take(120)})",
            (lastError as? LlmException)?.httpCode,
        )
    }

    suspend fun listModels(id: ProviderId): List<String> {
        val config = configFor(id, settings.current(), requireModel = false)
        return providerFor(id).listModels(config)
    }

    /** Diagnostics: one tiny request against an explicit model, no retries. */
    suspend fun testModel(model: String): String {
        val s = settings.current()
        val config = configFor(s.provider, s).copy(model = model)
        return providerFor(config.provider).complete(
            config,
            LlmRequest(system = "", messages = listOf(ChatMessage(Role.USER, "Reply with exactly: OK")), temperature = 0.0),
        ).trim().take(60)
    }

    /** Diagnostics: checks key + network without using any model. */
    suspend fun checkKey(): Int = listModels(settings.current().provider).size

    /** Sends a tiny prompt to verify key, model and connectivity. */
    suspend fun testConnection(id: ProviderId): String {
        val config = configFor(id, settings.current())
        val reply = providerFor(id).complete(
            config,
            LlmRequest(system = "", messages = listOf(ChatMessage(Role.USER, "Reply with exactly: NOVA online")), temperature = 0.0),
        )
        return reply.trim().take(200)
    }

    private companion object {
        const val FIRST_TOKEN_MS = 30_000L
        const val COMPLETE_MS = 45_000L
    }
}
