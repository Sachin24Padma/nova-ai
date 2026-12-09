package com.nova.ai.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Pure parsing helpers for server-sent-event streams (unit tested). */
object SseParser {

    fun data(line: String): String? {
        if (!line.startsWith("data:")) return null
        return line.substring(5).trim()
    }

    private fun parseObject(json: Json, data: String): JsonObject? =
        runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull()

    /** Text delta from an OpenAI-compatible chat.completion.chunk, or null. */
    fun openAiDelta(json: Json, data: String): String? {
        val obj = parseObject(json, data) ?: return null
        obj["error"]?.let { throw LlmException(errorMessage(it)) }
        val choice = runCatching { obj["choices"]?.jsonArray?.firstOrNull() as? JsonObject }.getOrNull() ?: return null
        val delta = choice["delta"] as? JsonObject ?: return null
        return (delta["content"] as? JsonPrimitive)?.contentOrNull
    }

    /** Concatenated text parts from a Gemini GenerateContentResponse chunk, or null. */
    fun geminiText(json: Json, data: String): String? {
        val obj = parseObject(json, data) ?: return null
        obj["error"]?.let { throw LlmException(errorMessage(it)) }
        val candidate = runCatching { obj["candidates"]?.jsonArray?.firstOrNull() as? JsonObject }.getOrNull()
        if (candidate == null) {
            val blockReason = ((obj["promptFeedback"] as? JsonObject)?.get("blockReason") as? JsonPrimitive)?.contentOrNull
            if (blockReason != null) throw LlmException("Gemini blocked this request ($blockReason).")
            return null
        }
        val parts = runCatching { (candidate["content"] as? JsonObject)?.get("parts")?.jsonArray }.getOrNull() ?: return null
        return parts.joinToString("") { part ->
            ((part as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
        }
    }

    fun errorMessage(element: JsonElement): String = when (element) {
        is JsonObject -> (element["message"] as? JsonPrimitive)?.contentOrNull ?: element.toString()
        is JsonPrimitive -> element.content
        else -> element.toString()
    }

    /** Extracts a human readable error from an HTTP error body. */
    fun errorBodyMessage(json: Json, body: String): String {
        val obj = parseObject(json, body)
        val fromJson = obj?.get("error")?.let { errorMessage(it) }
        if (fromJson != null) return fromJson
        // Some servers return [ {error: …} ]
        val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull()
        val first = arr?.firstOrNull()?.let { runCatching { it.jsonObject["error"] }.getOrNull() }
        if (first != null) return errorMessage(first)
        return body.take(300).ifBlank { "No details" }
    }
}

object HttpErrors {
    fun message(code: Int, detail: String, provider: ProviderId): String {
        val prefix = when (code) {
            400 -> "${provider.label} rejected the request"
            401, 403 -> "${provider.label} rejected the API key (check it in Settings → AI Models)"
            404 -> "${provider.label}: model or endpoint not found (check the model name / base URL)"
            408 -> "${provider.label} timed out"
            429 -> "${provider.label} rate limit or quota exceeded"
            in 500..599 -> "${provider.label} is having server problems"
            else -> "${provider.label} error $code"
        }
        return "$prefix: $detail"
    }
}
