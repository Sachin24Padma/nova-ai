package com.nova.ai.agent

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
enum class RiskLevel(val label: String) {
    /** Read-only or trivially reversible. Runs without asking (unless "confirm all" is on). */
    LOW("Safe"),
    /** Changes something on the device or stores data. Shown in the plan and needs approval. */
    MEDIUM("Needs approval"),
    /** Privacy-sensitive or external side effects. Always needs approval; never runs in automations. */
    HIGH("Sensitive"),
}

enum class ToolCategory(val label: String) {
    DEVICE("Device control"),
    PRODUCTIVITY("Productivity"),
    KNOWLEDGE("Knowledge & files"),
    WEB("Web"),
    UTILITY("Utilities"),
    AUTOMATION("Automation"),
    PLUGIN("Custom plugins"),
}

data class ToolParam(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = true,
)

/** Where a tool call comes from. Background calls cannot open activities (Android restriction). */
data class ExecContext(
    val background: Boolean = false,
    val source: String = "chat",
    /** True when the user is actively giving/approving this command (e.g. confirmed by voice), so sensitive tools may run even though the app isn't on screen. Never true for scheduled automations. */
    val attended: Boolean = false,
)

data class ToolResult(val success: Boolean, val output: String) {
    companion object {
        fun ok(output: String) = ToolResult(true, output)
        fun fail(output: String) = ToolResult(false, output)
    }
}

class ToolArgException(message: String) : Exception(message)

/**
 * A capability NOVA can actually execute. Every tool states its risk, the runtime
 * permissions it needs, and reports real outcomes — never assumed success.
 */
interface NovaTool {
    val name: String
    val title: String
    val description: String
    val category: ToolCategory
    val risk: RiskLevel
    val params: List<ToolParam>

    /** Safe to retry on transient network failure (idempotent reads). */
    val retryable: Boolean get() = false

    /** Runtime permissions that must be granted before execution. */
    val permissions: List<String> get() = emptyList()

    /** Non-null when special access (accessibility, notification access…) is missing. */
    fun unavailableReason(context: Context): String? = null

    suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult
}
