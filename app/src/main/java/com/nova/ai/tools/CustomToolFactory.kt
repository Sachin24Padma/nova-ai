package com.nova.ai.tools

import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.Templates
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.asText
import com.nova.ai.data.db.CustomToolDao
import com.nova.ai.data.db.CustomToolEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom plugins: user-defined HTTP endpoints exposed to the agent as tools.
 * Each call needs approval in chat (MEDIUM risk). Values are URL-encoded in the URL template.
 */
@Singleton
class CustomToolFactory @Inject constructor(
    private val dao: CustomToolDao,
    private val client: OkHttpClient,
) {
    suspend fun load(): List<NovaTool> = dao.enabled().map { CustomHttpTool(it, client) }

    companion object {
        const val PREFIX = "plugin_"
        fun toolName(entityName: String) = PREFIX + entityName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }
}

class CustomHttpTool(private val def: CustomToolEntity, private val client: OkHttpClient) : NovaTool {
    override val name = CustomToolFactory.toolName(def.name)
    override val title = def.name
    override val description = "Custom plugin: ${def.description}"
    override val category = ToolCategory.PLUGIN
    override val risk = RiskLevel.MEDIUM
    override val retryable = def.method.equals("GET", true)
    override val params = def.paramNames.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        .map { ToolParam(it, "string", "Value for {{$it}}") }

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult = withContext(Dispatchers.IO) {
        val raw = params.associate { p -> p.name to (args[p.name]?.asText() ?: throw ToolArgException("missing '${p.name}'")) }
        val encoded = raw.mapValues { URLEncoder.encode(it.value, "UTF-8") }
        val url = Templates.fill(def.urlTemplate, encoded).toHttpUrlOrNull() ?: throw ToolArgException("plugin URL is invalid after filling parameters")
        val builder = Request.Builder().url(url)
        var contentType = "application/json"
        Templates.fill(def.headersTemplate, raw).lines().map { it.trim() }.filter { it.contains(':') }.forEach { line ->
            val (k, v) = line.split(':', limit = 2).map { it.trim() }
            builder.header(k, v)
            if (k.equals("content-type", true)) contentType = v
        }
        val method = def.method.uppercase()
        val body = if (method == "GET" || method == "HEAD") null else Templates.fill(def.bodyTemplate, raw).toRequestBody(contentType.toMediaTypeOrNull())
        builder.method(method, body)
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty().take(6000)
            if (response.isSuccessful) ToolResult.ok("HTTP ${response.code}\n$text") else ToolResult.fail("HTTP ${response.code}\n$text")
        }
    }
}
