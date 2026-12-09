package com.nova.ai.tools

import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.automation.WorkflowCodec
import com.nova.ai.automation.WorkflowDraft
import com.nova.ai.automation.WorkflowEngine
import com.nova.ai.automation.WorkflowRepository
import com.nova.ai.automation.WorkflowValidationException
import com.nova.ai.data.db.WorkflowDao
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Provider

// Provider<> breaks the dependency cycle tools → registry → tools.

class CreateWorkflowTool @Inject constructor(private val repository: Provider<WorkflowRepository>) : NovaTool {
    override val name = "create_workflow"
    override val title = "Create automation"
    override val description = "Save a reusable automation (recurring, conditional or manually started multi-step workflow)."
    override val category = ToolCategory.AUTOMATION
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("name", "string", "Short name"),
        ToolParam("description", "string", "What it does", required = false),
        ToolParam(
            "trigger", "object",
            "{\"type\": \"manual\"|\"daily\"|\"interval\"|\"battery_low\"|\"notification\", \"time\": \"HH:mm\" (daily), \"days\": [1-7] (optional, 1=Mon), \"intervalMinutes\": >=15, \"batteryBelow\": percent, \"notificationKeyword\": text, \"notificationApp\": app name}",
        ),
        ToolParam(
            "steps", "array",
            "[{\"tool\": tool name, \"args\": {…}, \"condition\": {\"type\": \"prev_success|prev_failed|prev_contains|battery_below|charging|not_charging|time_after|time_before|weekday\", \"value\": \"…\"} (optional)}]. Use {{prev}} for the previous step's output. Sensitive tools are not allowed.",
        ),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val draft = WorkflowCodec.draft(args.toString())?.takeIf { it.name.isNotBlank() }
            ?: throw ToolArgException("could not read name/trigger/steps")
        return try {
            val id = repository.get().save(draft)
            ToolResult.ok("Automation #$id \"${draft.name}\" saved — ${draft.trigger.describe()}; ${draft.steps.size} step(s): ${draft.steps.joinToString(" → ") { it.tool }}. Manage it in Automations.")
        } catch (e: WorkflowValidationException) {
            ToolResult.fail("Automation not saved: ${e.message}")
        }
    }
}

class RunWorkflowTool @Inject constructor(
    private val engine: Provider<WorkflowEngine>,
    private val dao: WorkflowDao,
) : NovaTool {
    override val name = "run_workflow"
    override val title = "Run automation"
    override val description = "Run a saved automation now, by name (e.g. 'study workflow')."
    override val category = ToolCategory.AUTOMATION
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(ToolParam("name", "string", "Automation name or part of it"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val query = args.reqStr("name")
        val wf = dao.findByName(query) ?: dao.findByName(query.replace("workflow", "", true).trim())
            ?: return ToolResult.fail("No automation named \"$query\". Use list_workflows to see them.")
        if (ctx.source.startsWith("automation")) return ToolResult.fail("Automations can't start other automations (loop protection).")
        val run = engine.get().run(wf.id, "requested in ${ctx.source}", ctx.background)
            ?: return ToolResult.fail("\"${wf.name}\" is already running.")
        return if (run.status == "SUCCESS") ToolResult.ok("\"${wf.name}\" ran successfully:\n${run.log}") else ToolResult.fail("\"${wf.name}\" finished with status ${run.status}:\n${run.log}")
    }
}

class ListWorkflowsTool @Inject constructor(private val dao: WorkflowDao) : NovaTool {
    override val name = "list_workflows"
    override val title = "List automations"
    override val description = "List saved automations with their triggers and whether they're active."
    override val category = ToolCategory.AUTOMATION
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("filter", "string", "Name filter", required = false))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val f = args.str("filter")
        val items = dao.all().filter { f == null || it.name.contains(f, true) }
        if (items.isEmpty()) return ToolResult.ok("No automations yet.")
        return ToolResult.ok(items.joinToString("\n") { "#${it.id} ${it.name} — ${WorkflowCodec.trigger(it.triggerJson).describe()} (${if (it.enabled) "active" else "paused"})" })
    }
}
