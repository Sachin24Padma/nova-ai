package com.nova.ai.tools

import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.double
import com.nova.ai.agent.reqStr
import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import com.nova.ai.util.Calculator
import com.nova.ai.util.UnitConverter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject

class CalculatorTool @Inject constructor() : NovaTool {
    override val name = "calculator"
    override val title = "Calculator"
    override val description = "Evaluate a maths expression exactly (offline). Supports + - * / % ^ ( ) sqrt abs sin cos tan log ln pi e."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("expression", "string", "e.g. (12.5*4)^2 / sqrt(16)"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val expr = args.reqStr("expression")
        return try {
            ToolResult.ok("$expr = ${Calculator.format(Calculator.evaluate(expr))}")
        } catch (e: Calculator.CalcException) {
            ToolResult.fail("Can't evaluate: ${e.message}")
        }
    }
}

class UnitConvertTool @Inject constructor() : NovaTool {
    override val name = "unit_convert"
    override val title = "Unit converter"
    override val description = "Convert length, mass, volume, temperature, speed, area, data size or time units (offline)."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("value", "number", "Amount"),
        ToolParam("from", "string", "Source unit, e.g. km, lb, f, mph, gb"),
        ToolParam("to", "string", "Target unit"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val value = args.double("value") ?: throw ToolArgException("value must be a number")
        return try {
            val r = UnitConverter.convert(value, args.reqStr("from"), args.reqStr("to"))
            ToolResult.ok("${Calculator.format(value)} ${args.reqStr("from")} = ${Calculator.format(r)} ${args.reqStr("to")}")
        } catch (e: UnitConverter.UnitException) {
            ToolResult.fail(e.message.orEmpty())
        }
    }
}

class JsonAnalyzeTool @Inject constructor() : NovaTool {
    override val name = "json_analyze"
    override val title = "JSON analyzer"
    override val description = "Validate JSON, describe its structure and pretty-print it (offline)."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("json", "string", "JSON text"))

    private val pretty = Json { prettyPrint = true }

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val text = args.reqStr("json")
        val element = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            return ToolResult.fail("Invalid JSON: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        val stats = Stats().also { it.walk(element, 1) }
        val top = when (element) {
            is JsonObject -> "object with ${element.size} key(s): ${element.keys.take(30).joinToString()}"
            is JsonArray -> "array with ${element.size} item(s)"
            else -> "single value"
        }
        return ToolResult.ok(
            "Valid JSON — $top\nDepth ${stats.depth}, ${stats.objects} object(s), ${stats.arrays} array(s), ${stats.values} value(s), ${stats.nulls} null(s).\n\n" +
                pretty.encodeToString(JsonElement.serializer(), element).take(5000),
        )
    }

    private class Stats {
        var depth = 0
        var objects = 0
        var arrays = 0
        var values = 0
        var nulls = 0

        fun walk(e: JsonElement, level: Int) {
            depth = maxOf(depth, level)
            when (e) {
                is JsonObject -> { objects++; e.values.forEach { walk(it, level + 1) } }
                is JsonArray -> { arrays++; e.forEach { walk(it, level + 1) } }
                is JsonNull -> nulls++
                is JsonPrimitive -> values++
            }
        }
    }
}

class TranslateTool @Inject constructor(private val llm: LlmService) : NovaTool {
    override val name = "translate"
    override val title = "Translate"
    override val description = "Translate text into another language using the selected AI model (needs internet)."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("text", "string", "Text to translate"),
        ToolParam("target_language", "string", "e.g. Hindi, English, Spanish"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val out = llm.complete(
            LlmRequest(
                system = "You are a translator. Translate the user's text into ${args.reqStr("target_language")}. Output only the translation.",
                messages = listOf(ChatMessage(Role.USER, args.reqStr("text"))),
                temperature = 0.2,
            ),
        )
        return ToolResult.ok(out.trim())
    }
}

class AskAiTool @Inject constructor(private val llm: LlmService) : NovaTool {
    override val name = "ask_ai"
    override val title = "Ask AI"
    override val description = "Run a prompt through the AI model, e.g. to summarise or rewrite the previous step's output inside an automation (use {{prev}})."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val retryable = true
    override val params = listOf(ToolParam("prompt", "string", "Instruction plus any text to process"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val out = llm.complete(
            LlmRequest(
                system = "You are NOVA, a concise personal assistant. Answer in plain text suitable for a phone notification or short report.",
                messages = listOf(ChatMessage(Role.USER, args.reqStr("prompt"))),
            ),
        )
        return ToolResult.ok(out.trim())
    }
}
