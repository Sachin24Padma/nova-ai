package com.nova.ai.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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

/** Google Gemini API (generativelanguage.googleapis.com, v1beta). */
@Singleton
class GeminiProvider @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : LlmProvider {

    /** Gemini wants alternating user/model turns; merge consecutive same-role messages. */
    internal fun normalize(messages: List<ChatMessage>): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        messages.filter { it.role != Role.SYSTEM && it.content.isNotBlank() }.forEach { m ->
            val last = result.lastOrNull()
            if (last != null && last.role == m.role) {
                result[result.lastIndex] = last.copy(content = last.content + "\n\n" + m.content)
            } else {
                result += m
            }
        }
        if (result.firstOrNull()?.role == Role.ASSISTANT) result.add(0, ChatMessage(Role.USER, "(continuing our conversation)"))
        return result
    }

    internal fun body(config: ProviderConfig, request: LlmRequest): String = buildJsonObject {
        if (request.system.isNotBlank()) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject { put("text", request.system) } }
            }
        }
        putJsonArray("contents") {
            normalize(request.messages).forEach { m ->
                addJsonObject {
                    put("role", if (m.role == Role.ASSISTANT) "model" else "user")
                    putJsonArray("parts") { addJsonObject { put("text", m.content) } }
                }
            }
        }
        putJsonObject("generationConfig") {
            put("temperature", request.temperature ?: config.temperature)
            if (request.jsonMode) put("responseMimeType", "application/json")
        }
    }.toString()

    private fun modelPath(config: ProviderConfig) = config.model.removePrefix("models/").trim()

    private fun open(config: ProviderConfig, request: LlmRequest, stream: Boolean): Response {
        val method = if (stream) ":streamGenerateContent?alt=sse" else ":generateContent"
        val url = config.baseUrl.trimEnd('/') + "/models/" + modelPath(config) + method
        val httpRequest = Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey)
            .post(body(config, request).toRequestBody(JSON_MEDIA))
            .build()
        val response = client.newCall(httpRequest).execute()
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
            val source = response.body?.source() ?: throw LlmException("Empty response from Gemini")
            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                val data = SseParser.data(line) ?: continue
                val text = SseParser.geminiText(json, data)
                if (!text.isNullOrEmpty()) emit(text)
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun complete(config: ProviderConfig, request: LlmRequest): String = withContext(Dispatchers.IO) {
        open(config, request, stream = false).use { response ->
            val text = response.body?.string().orEmpty()
            SseParser.geminiText(json, text)?.takeIf { it.isNotBlank() }
                ?: throw LlmException("Gemini returned no text (the response may have been filtered).")
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/models?pageSize=200")
            .header("x-goog-api-key", config.apiKey)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw LlmException(HttpErrors.message(response.code, SseParser.errorBodyMessage(json, text), config.provider), response.code)
            }
            val models = (json.parseToJsonElement(text) as? JsonObject)?.get("models") as? JsonArray ?: return@withContext emptyList()
            models.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                if ("generateContent" !in methods) return@mapNotNull null
                (obj["name"] as? JsonPrimitive)?.contentOrNull?.removePrefix("models/")
            }.sorted()
        }
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
