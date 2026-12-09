package com.nova.ai.automation

import com.nova.ai.agent.PlanParser
import com.nova.ai.agent.Prompts
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import javax.inject.Inject
import javax.inject.Singleton

/** Natural language → structured workflow draft, shown to the user for review before saving. */
@Singleton
class WorkflowBuilder @Inject constructor(
    private val llm: LlmService,
    private val registry: ToolRegistry,
) {
    suspend fun build(description: String): WorkflowDraft {
        val tools = registry.all().filter { it.risk != RiskLevel.HIGH }
        val system = """
Convert the user's description into an automation for the NOVA Android assistant.
Respond with ONLY JSON:
{"name": "...", "description": "...",
 "trigger": {"type": "manual|daily|interval|battery_low|notification", "time": "HH:mm", "days": [1..7], "intervalMinutes": 15+, "batteryBelow": 20, "notificationKeyword": "...", "notificationApp": "..."},
 "steps": [{"tool": "<tool name>", "args": {...}, "condition": {"type": "prev_success|prev_failed|prev_contains|prev_not_contains|battery_below|battery_above|charging|not_charging|time_after|time_before|weekday", "value": "..."}, "stopOnFailure": false}]}
Only include trigger fields relevant to the type; omit "condition" when not needed.
Use "{{prev}}" in a string argument to insert the previous step's output, {{date}}/{{time}} for the current date/time.
Only these tools are allowed (sensitive tools are excluded from automations):
${Prompts.toolCatalog(tools)}
${Prompts.nowLine()}
""".trim()
        val raw = llm.complete(LlmRequest(system, listOf(ChatMessage(Role.USER, description)), jsonMode = true, temperature = 0.1))
        val json = PlanParser.extractJson(raw) ?: throw IllegalStateException("The model didn't return an automation. Try rephrasing.")
        return WorkflowCodec.draft(json)?.takeIf { it.steps.isNotEmpty() }
            ?: throw IllegalStateException("The model's automation couldn't be read. Try describing it more specifically.")
    }
}
