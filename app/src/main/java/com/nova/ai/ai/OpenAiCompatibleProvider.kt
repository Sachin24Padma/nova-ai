package com.nova.ai.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OpenAI Chat Completions API. Also serves any OpenAI-compatible server
 * (OpenRouter, Groq, Together, Mistral, DeepSeek, LM Studio, Ollama, vLLM …)
 * through the "Custom" provider with its own base URL.
 */
@Singleton
class OpenAiCompatibleProvider @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : LlmProvider {

    internal fun body(config: ProviderConfig, request: LlmRequest, stream: Boolean, includeTemperature: Boolean): String =
        buildJsonObject {
            put("model", config.model)
            put("stream", stream)
            if (includeTemperature) put("temperature", request.temperature ?: config.temperature)
            putJsonArray("messages") {
                if (request.system.isNotBlank()) {
                    addJsonObject {
                        put("role", "system")
                        put("content", request.system)
                    }
                }
                request.messages.forEach { m ->
                    addJsonObject {
                        put("role", m.role.name.lowercase())
                        put("content", m.content)
                    }
                }
            }
            if (request.jsonMode && config.provider == ProviderId.OPENAI) {
                putJsonObject("response_format") { put("type", "json_object") }
            }
        }.toString()

    private fun httpRequest(config: ProviderConfig, path: String, body: String?): Request {
        val builder = Request.Builder().url(config.baseUrl.trimEnd('/') + path)
        if (config.apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${config.apiKey}")
        if (body != null) builder.post(body.toRequestBody(JSON_MEDIA)) else builder.get()
        return builder.build()
    }

    /**
     * Executes the request. Some reasoning models only accept the default temperature;
     * if the server says so we retry once without it.
     */
    private fun open(config: ProviderConfig, request: LlmRequest, stream: Boolean): Response {
        var response = client.newCall(httpRequest(config, PATH, body(config, request, stream, true))).execute()
        if (response.code == 400) {
            val error = response.body?.string().orEmpty()
            response.close()
            if (error.contains("temperature", ignoreCase = true)) {
                response = client.newCall(httpRequest(config, PATH, body(config, request, stream, false))).execute()
            } else {
                throw LlmException(HttpErrors.message(400, SseParser.errorBodyMessage(json, error), config.provider), 400)
            }
        }
        if (!response.isSuccessful) {
            val code = response.code
            val error = response.body?.string().orEmpty()
            response.close()
            throw LlmException(HttpErrors.message(code, SseParser.errorBodyMessage(json, error), config.provider), code)
        }
        return response
    }

    override fun stream(config: ProviderConfig, request: LlmRequest): Flow<String> = flow {
        open(config, request, stream = true).use { response ->
            val source = response.body?.source() ?: throw LlmException("Empty response from ${config.provider.label}")
            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                val data = SseParser.data(line) ?: continue
                if (data == "[DONE]") break
                val delta = SseParser.openAiDelta(json, data)
                if (!delta.isNullOrEmpty()) emit(delta)
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun complete(config: ProviderConfig, request: LlmRequest): String = withContext(Dispatchers.IO) {
        open(config, request, stream = false).use { response ->
            val text = response.body?.string().orEmpty()
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: throw LlmException("Unreadable response from ${config.provider.label}")
            val choice = obj["choices"]?.jsonArray?.firstOrNull() as? JsonObject
            val message = choice?.get("message") as? JsonObject
            (message?.get("content") as? JsonPrimitive)?.contentOrNull
                ?: throw LlmException("${config.provider.label} returned no text")
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> = withContext(Dispatchers.IO) {
        client.newCall(httpRequest(config, "/models", null)).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw LlmException(HttpErrors.message(response.code, SseParser.errorBodyMessage(json, text), config.provider), response.code)
            }
            val obj = json.parseToJsonElement(text) as? JsonObject ?: return@withContext emptyList()
            obj["data"]?.jsonArray.orEmpty()
                .mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull }
                .sorted()
        }
    }

    private companion object {
        const val PATH = "/chat/completions"
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
