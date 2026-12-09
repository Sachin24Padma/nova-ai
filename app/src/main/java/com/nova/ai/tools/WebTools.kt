package com.nova.ai.tools

import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.asText
import com.nova.ai.agent.int
import com.nova.ai.agent.obj
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.security.SecureKeyStore
import com.nova.ai.util.HtmlText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) NOVA-AI/1.0"

class WebSearchTool @Inject constructor(
    private val client: OkHttpClient,
    private val keys: SecureKeyStore,
    private val json: Json,
) : NovaTool {
    override val name = "web_search"
    override val title = "Web search"
    override val description = "Search the web (Brave Search API) and return top results with titles, URLs and snippets."
    override val category = ToolCategory.WEB
    override val risk = RiskLevel.LOW
    override val retryable = true
    override val params = listOf(
        ToolParam("query", "string", "Search query"),
        ToolParam("count", "integer", "Number of results 1-10 (default 5)", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult = withContext(Dispatchers.IO) {
        val key = keys.get(SecureKeyStore.BRAVE)
            ?: return@withContext ToolResult.fail("Web search needs a Brave Search API key (free tier available at api.search.brave.com). Add it in Settings → AI Models → Web search.")
        val url = "https://api.search.brave.com/res/v1/web/search".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("q", args.reqStr("query"))
            .addQueryParameter("count", (args.int("count") ?: 5).coerceIn(1, 10).toString())
            .build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Subscription-Token", key)
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) return@withContext ToolResult.fail("Search failed (HTTP ${response.code}): ${body.take(200)}")
            val results = ((json.parseToJsonElement(body) as? JsonObject)?.get("web") as? JsonObject)?.get("results") as? JsonArray
            if (results.isNullOrEmpty()) return@withContext ToolResult.ok("No results.")
            ToolResult.ok(
                results.mapIndexedNotNull { i, el ->
                    val o = el as? JsonObject ?: return@mapIndexedNotNull null
                    fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    "${i + 1}. ${HtmlText.toText(s("title"))}\n   ${s("url")}\n   ${HtmlText.toText(s("description"))}"
                }.joinToString("\n"),
            )
        }
    }
}

class FetchWebpageTool @Inject constructor(private val client: OkHttpClient) : NovaTool {
    override val name = "fetch_webpage"
    override val title = "Read web page"
    override val description = "Download a web page and return its readable text (first ~8000 characters)."
    override val category = ToolCategory.WEB
    override val risk = RiskLevel.LOW
    override val retryable = true
    override val params = listOf(ToolParam("url", "string", "http(s) URL"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult = withContext(Dispatchers.IO) {
        val url = args.reqStr("url").let { if (it.startsWith("http")) it else "https://$it" }.toHttpUrlOrNull()
            ?: throw ToolArgException("invalid URL")
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext ToolResult.fail("Page returned HTTP ${response.code}.")
            val type = response.header("Content-Type").orEmpty()
            if (!type.contains("html") && !type.contains("text") && !type.contains("json")) {
                return@withContext ToolResult.fail("Unsupported content type '$type'.")
            }
            val source = response.body?.source() ?: return@withContext ToolResult.fail("Empty page.")
            source.request(MAX_BYTES)
            val raw = source.buffer.snapshot().utf8().take(MAX_BYTES.toInt())
            val text = if (type.contains("html")) HtmlText.toText(raw) else raw
            val title = if (type.contains("html")) HtmlText.title(raw) else null
            ToolResult.ok(listOfNotNull(title?.let { "Title: $it" }, "URL: $url", text.take(8000)).joinToString("\n"))
        }
    }

    private companion object {
        const val MAX_BYTES = 1_500_000L
    }
}

class HttpRequestTool @Inject constructor(private val client: OkHttpClient) : NovaTool {
    override val name = "http_request"
    override val title = "API tester (HTTP request)"
    override val description = "Send an HTTP request to an API and return status, key headers and body."
    override val category = ToolCategory.WEB
    override val risk = RiskLevel.HIGH
    override val params = listOf(
        ToolParam("method", "string", "GET, POST, PUT, PATCH or DELETE"),
        ToolParam("url", "string", "Full URL"),
        ToolParam("headers", "object", "Header name → value", required = false),
        ToolParam("body", "string", "Request body (JSON text for JSON APIs)", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult = withContext(Dispatchers.IO) {
        val method = args.reqStr("method").uppercase()
        if (method !in setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")) throw ToolArgException("unsupported method $method")
        val url = args.reqStr("url").toHttpUrlOrNull() ?: throw ToolArgException("invalid URL")
        val builder = Request.Builder().url(url)
        var contentType = "application/json"
        args.obj("headers")?.forEach { (k, v) ->
            builder.header(k, v.asText())
            if (k.equals("content-type", true)) contentType = v.asText()
        }
        val body = args.str("body")
        val requestBody = when {
            method == "GET" || method == "HEAD" -> null
            else -> (body ?: "").toRequestBody(contentType.toMediaTypeOrNull())
        }
        builder.method(method, requestBody)
        val started = System.currentTimeMillis()
        client.newCall(builder.build()).execute().use { response ->
            val elapsed = System.currentTimeMillis() - started
            val text = response.body?.string().orEmpty()
            val headers = listOf("content-type", "content-length", "cache-control", "location")
                .mapNotNull { h -> response.header(h)?.let { "$h: $it" } }
            val result = "HTTP ${response.code} ${response.message} in ${elapsed}ms\n${headers.joinToString("\n")}\n\n${text.take(6000)}"
            if (response.isSuccessful) ToolResult.ok(result) else ToolResult.fail(result)
        }
    }
}
