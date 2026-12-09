package com.nova.ai.ai

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SseParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun dataLines() {
        assertEquals("{}", SseParser.data("data: {}"))
        assertEquals("[DONE]", SseParser.data("data:[DONE]"))
        assertNull(SseParser.data(": keep-alive"))
        assertNull(SseParser.data("event: message"))
    }

    @Test fun openAiDeltas() {
        assertEquals("Hel", SseParser.openAiDelta(json, """{"choices":[{"delta":{"content":"Hel"}}]}"""))
        assertNull(SseParser.openAiDelta(json, """{"choices":[{"delta":{"role":"assistant"}}]}"""))
        assertNull(SseParser.openAiDelta(json, """{"choices":[]}"""))
        assertNull(SseParser.openAiDelta(json, "[DONE]"))
        assertThrows(LlmException::class.java) { SseParser.openAiDelta(json, """{"error":{"message":"bad key"}}""") }
    }

    @Test fun geminiChunks() {
        assertEquals("Hi there", SseParser.geminiText(json, """{"candidates":[{"content":{"parts":[{"text":"Hi "},{"text":"there"}]}}]}"""))
        val e = assertThrows(LlmException::class.java) { SseParser.geminiText(json, """{"promptFeedback":{"blockReason":"SAFETY"}}""") }
        assertTrue(e.message!!.contains("SAFETY"))
    }

    @Test fun errorBodies() {
        assertEquals("Invalid API key", SseParser.errorBodyMessage(json, """{"error":{"message":"Invalid API key","code":401}}"""))
        assertEquals("quota", SseParser.errorBodyMessage(json, """[{"error":{"message":"quota"}}]"""))
        assertEquals("plain text", SseParser.errorBodyMessage(json, "plain text"))
        assertEquals("No details", SseParser.errorBodyMessage(json, ""))
    }

    @Test fun httpErrorMessagesNameTheProvider() {
        assertTrue(HttpErrors.message(401, "x", ProviderId.OPENAI).startsWith("OpenAI rejected the API key"))
        assertTrue(HttpErrors.message(429, "x", ProviderId.GEMINI).contains("rate limit"))
    }
}
