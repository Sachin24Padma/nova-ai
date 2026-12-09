package com.nova.ai.agent

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs a single tool call with every safety check applied: tool enabled, background
 * boundaries, runtime permissions, special access, argument validation and bounded
 * retries for transient network errors. Every call is written to the activity log.
 */
@Singleton
class ToolExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ToolRegistry,
    private val settings: SettingsRepository,
    private val logs: ActivityLogRepository,
) {
    suspend fun execute(toolName: String, args: JsonObject, ctx: ExecContext, previousOutput: String? = null): ToolResult {
        val tool = registry.find(toolName)
        val result = if (tool == null) {
            ToolResult.fail("Unknown tool '$toolName'.")
        } else {
            guardedRun(tool, Templates.substitute(args, previousOutput), ctx)
        }
        logs.log(
            LogCategory.TOOL,
            "${tool?.title ?: toolName}: ${if (result.success) "success" else "failed"} (${ctx.source})",
            "Arguments: $args\n\nResult: ${result.output}",
            result.success,
        )
        return result
    }

    private suspend fun guardedRun(tool: NovaTool, args: JsonObject, ctx: ExecContext): ToolResult {
        if (tool.name in settings.current().disabledTools) {
            return ToolResult.fail("'${tool.title}' is turned off in Tools. Enable it there to use it.")
        }
        if (ctx.background && !ctx.attended && tool.risk == RiskLevel.HIGH) {
            return ToolResult.fail("Blocked: '${tool.title}' is sensitive and never runs unattended in automations.")
        }
        val missing = tool.permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            val names = missing.joinToString { it.substringAfterLast('.').replace('_', ' ').lowercase() }
            return ToolResult.fail("Permission needed: $names. Grant it in NOVA → Permissions, then try again.")
        }
        tool.unavailableReason(context)?.let { return ToolResult.fail(it) }

        var attempt = 0
        while (true) {
            try {
                return tool.execute(args, ctx)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ToolArgException) {
                return ToolResult.fail("Invalid arguments: ${e.message}")
            } catch (e: IOException) {
                if (tool.retryable && attempt < MAX_RETRIES) {
                    attempt++
                    delay(800L * attempt)
                    continue
                }
                return ToolResult.fail("Network error: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: SecurityException) {
                return ToolResult.fail("Android blocked this action: ${e.message}")
            } catch (e: Exception) {
                return ToolResult.fail("${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}
