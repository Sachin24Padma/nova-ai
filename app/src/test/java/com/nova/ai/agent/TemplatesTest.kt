package com.nova.ai.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class TemplatesTest {
    private val now = LocalDateTime.of(2026, 3, 5, 9, 7)

    @Test fun substitutesNestedPlaceholders() {
        val args = JsonObject(
            mapOf(
                "text" to JsonPrimitive("Summary for {{date}} at {{time}}: {{prev}}"),
                "count" to JsonPrimitive(3),
                "list" to JsonArray(listOf(JsonPrimitive("{{datetime}}"))),
                "nested" to JsonObject(mapOf("x" to JsonPrimitive("{{prev}}"))),
            ),
        )
        val out = Templates.substitute(args, "ok", now)
        assertEquals("Summary for 2026-03-05 at 09:07: ok", out["text"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive(3), out["count"])
        assertEquals("2026-03-05T09:07", out["list"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("ok", out["nested"]!!.jsonObject["x"]!!.jsonPrimitive.content)
    }

    @Test fun missingPreviousOutputBecomesEmpty() {
        val out = Templates.substitute(JsonObject(mapOf("t" to JsonPrimitive("[{{prev}}]"))), null, now)
        assertEquals("[]", out["t"]!!.jsonPrimitive.content)
    }

    @Test fun fillReplacesNamedValues() {
        assertEquals("https://api.x/q?city=Pune&u=c", Templates.fill("https://api.x/q?city={{city}}&u={{unit}}", mapOf("city" to "Pune", "unit" to "c")))
    }
}
