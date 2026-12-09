package com.nova.ai.ai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Exercises the real HTTP + SSE code paths against a local MockWebServer (no network, no keys). */
class ProvidersTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient()
    private val request = LlmRequest(system = "Be brief", messages = listOf(ChatMessage(Role.USER, "Hi")))

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun config(p: ProviderId) = ProviderConfig(p, "test-model", server.url("/v1").toString(), "sk-test", 0.5)

    @Test fun openAiStreamsDeltasAndSendsAuth() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n" +
                    ": keep-alive\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\n" +
                    "data: [DONE]\n\n",
            ),
        )
        val chunks = OpenAiCompatibleProvider(client, json).stream(config(ProviderId.OPENAI), request).toList()
        assertEquals(listOf("Hel", "lo"), chunks)
        val recorded = server.takeRequest()
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer sk-test", recorded.getHeader("Authorization"))
        val body = json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("system", body["messages"]!!.jsonArray[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("true", body["stream"]!!.jsonPrimitive.content)
    }

    @Test fun openAiRetriesWithoutTemperatureWhenRejected() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Unsupported value: 'temperature'"}}"""))
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"ok"}}]}"""))
        val text = OpenAiCompatibleProvider(client, json).complete(config(ProviderId.OPENAI), request)
        assertEquals("ok", text)
        server.takeRequest()
        val retry = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertFalse(retry.containsKey("temperature"))
    }

    @Test fun openAiAuthErrorIsReadable() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key"}}"""))
        val e = assertThrows(LlmException::class.java) {
            runBlocking { OpenAiCompatibleProvider(client, json).complete(config(ProviderId.OPENAI), request) }
        }
        assertEquals(401, e.httpCode)
        assertTrue(e.message!!.contains("Incorrect API key"))
    }

    @Test fun customProviderWithoutKeySendsNoAuthHeader() = runTest {
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"b-model"},{"id":"a-model"}]}"""))
        val models = OpenAiCompatibleProvider(client, json).listModels(config(ProviderId.CUSTOM).copy(apiKey = ""))
        assertEquals(listOf("a-model", "b-model"), models)
        assertEquals(null, server.takeRequest().getHeader("Authorization"))
    }

    @Test fun geminiStreamsAndUsesHeaderKey() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Nam\"}]}}]}\r\n\r\n" +
                    "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"aste\"}]}}]}\r\n\r\n",
            ),
        )
        val chunks = GeminiProvider(client, json).stream(config(ProviderId.GEMINI), request).toList()
        assertEquals("Namaste", chunks.joinToString(""))
        val recorded = server.takeRequest()
        assertEquals("/v1/models/test-model:streamGenerateContent?alt=sse", recorded.path)
        assertEquals("sk-test", recorded.getHeader("x-goog-api-key"))
        assertFalse(recorded.path!!.contains("key="))
    }

    @Test fun geminiNormalizesAlternatingTurns() {
        val p = GeminiProvider(client, json)
        val out = p.normalize(
            listOf(
                ChatMessage(Role.ASSISTANT, "Hello"),
                ChatMessage(Role.USER, "a"),
                ChatMessage(Role.USER, "b"),
                ChatMessage(Role.SYSTEM, "ignored"),
                ChatMessage(Role.ASSISTANT, " "),
            ),
        )
        assertEquals(listOf(Role.USER, Role.ASSISTANT, Role.USER), out.map { it.role })
        assertEquals("a\n\nb", out.last().content)
    }

    @Test fun geminiListsOnlyGenerativeModels() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"models":[{"name":"models/gemini-x","supportedGenerationMethods":["generateContent"]},{"name":"models/embed","supportedGenerationMethods":["embedContent"]}]}""",
            ),
        )
        assertEquals(listOf("gemini-x"), GeminiProvider(client, json).listModels(config(ProviderId.GEMINI)))
    }
}
