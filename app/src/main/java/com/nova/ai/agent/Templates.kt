package com.nova.ai.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Substitutes placeholders inside tool arguments:
 *  {{prev}} – output of the previous step, {{date}} – yyyy-MM-dd, {{time}} – HH:mm,
 *  {{datetime}} – yyyy-MM-ddTHH:mm.
 */
object Templates {
    fun substitute(args: JsonObject, previousOutput: String?, now: LocalDateTime = LocalDateTime.now()): JsonObject {
        val values = mapOf(
            "{{prev}}" to (previousOutput ?: ""),
            "{{date}}" to now.format(DateTimeFormatter.ISO_LOCAL_DATE),
            "{{time}}" to now.format(DateTimeFormatter.ofPattern("HH:mm")),
            "{{datetime}}" to now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")),
        )
        return JsonObject(args.mapValues { (_, v) -> replace(v, values) })
    }

    private fun replace(element: JsonElement, values: Map<String, String>): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (_, v) -> replace(v, values) })
        is JsonArray -> JsonArray(element.map { replace(it, values) })
        is JsonPrimitive -> if (element.isString && element.content.contains("{{")) {
            var s = element.content
            values.forEach { (k, v) -> s = s.replace(k, v) }
            JsonPrimitive(s)
        } else {
            element
        }
    }

    /** Fills {{name}} placeholders from a flat map (used by custom HTTP plugins). */
    fun fill(template: String, values: Map<String, String>): String {
        var s = template
        values.forEach { (k, v) -> s = s.replace("{{$k}}", v) }
        return s
    }
}
