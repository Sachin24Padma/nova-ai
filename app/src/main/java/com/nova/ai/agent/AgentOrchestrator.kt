package com.nova.ai.agent

import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.MemoryEntity
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plan → (approval) → execute → observe → report.
 *
 * 1. The planner model turns the request into structured steps, each owned by an agent.
 * 2. [prepare] validates tools, enforces agent scopes and decides whether approval is needed.
 * 3. [execute] runs steps through [ToolExecutor], repairing invalid arguments once.
 * 4. [reportRequest] asks the model to describe the real results — statuses come from tools, not the model.
 */
@Singleton
class AgentOrchestrator @Inject constructor(
    private val llm: LlmService,
    private val registry: ToolRegistry,
    private val executor: ToolExecutor,
    private val memoryDao: MemoryDao,
    private val settings: SettingsRepository,
    private val logs: ActivityLogRepository,
    private val json: Json,
) {
    private suspend fun memories(s: AppSettings): List<MemoryEntity> =
        if (s.useMemory) memoryDao.recent(40) else emptyList()

    suspend fun plan(history: List<ChatMessage>): AgentPlan? {
        val s = settings.current()
        val tools = registry.all().filter { it.name !in s.disabledTools }
        val system = Prompts.planner(tools, memories(s), s.customInstructions)
        val raw = llm.complete(LlmRequest(system, history, jsonMode = true, temperature = 0.1))
        val plan = PlanParser.parse(raw)
        logs.log(
            LogCategory.AGENT,
            if (plan == null) "Planner returned unreadable output" else "Planner: ${plan.steps.size} step(s)",
            if (plan == null) raw.take(1500) else plan.summary + "\n" + plan.steps.joinToString("\n") { "${it.id}. [${it.agent}] ${it.tool} ${it.args}" },
            plan != null,
        )
        return plan
    }

    suspend fun prepare(plan: AgentPlan): PlanState {
        val s = settings.current()
        val steps = plan.steps.map { step ->
            val tool = registry.find(step.tool)
            when {
                tool == null -> step.copy(status = StepStatus.SKIPPED, output = "Skipped: NOVA has no tool named '${step.tool}'.", toolTitle = step.tool)
                tool.name in s.disabledTools -> step.copy(status = StepStatus.SKIPPED, output = "Skipped: '${tool.title}' is turned off in Tools.", toolTitle = tool.title, risk = tool.risk)
                else -> {
                    val requested = AgentRole.byId(step.agent)
                    val owner = if (requested != null && requested.allows(tool)) requested else AgentRole.defaultFor(tool)
                    if (requested != null && owner != requested) {
                        logs.log(LogCategory.SECURITY, "Agent scope enforced", "${requested.label} may not use ${tool.name}; reassigned to ${owner.label}.")
                    }
                    step.copy(agent = owner.id, risk = tool.risk, toolTitle = tool.title)
                }
            }
        }
        val runnable = steps.filter { it.status == StepStatus.PENDING }
        val needsApproval = runnable.isNotEmpty() && (s.confirmAllActions || runnable.any { it.risk != RiskLevel.LOW })
        return PlanState(
            summary = plan.summary.ifBlank { "Run ${runnable.size} action(s)" },
            steps = steps,
            status = if (needsApproval) PlanStatus.AWAITING_APPROVAL else PlanStatus.RUNNING,
            requiresApproval = needsApproval,
        )
    }

    suspend fun execute(state: PlanState, ctx: ExecContext, onUpdate: suspend (PlanState) -> Unit): PlanState {
        var current = state.copy(status = PlanStatus.RUNNING)
        onUpdate(current)
        var previous: String? = null
        try {
            for (index in current.steps.indices) {
                val step = current.steps[index]
                if (step.status != StepStatus.PENDING) continue
                current = current.updateStep(index) { it.copy(status = StepStatus.RUNNING) }
                onUpdate(current)

                var result = executor.execute(step.tool, step.args, ctx, previous)
                if (!result.success && result.output.startsWith("Invalid arguments")) {
                    repair(step, result.output)?.let { fixedArgs ->
                        logs.log(LogCategory.AGENT, "Retrying ${step.tool} with repaired arguments", fixedArgs.toString())
                        result = executor.execute(step.tool, fixedArgs, ctx, previous)
                    }
                }
                previous = result.output
                current = current.updateStep(index) {
                    it.copy(status = if (result.success) StepStatus.SUCCESS else StepStatus.FAILED, output = result.output.take(6000))
                }
                onUpdate(current)
            }
        } finally {
            // If cancelled mid-way, never leave steps looking like they are still running.
            val finished = current.copy(
                status = PlanStatus.COMPLETED,
                steps = current.steps.map {
                    if (it.status == StepStatus.PENDING || it.status == StepStatus.RUNNING) {
                        it.copy(status = StepStatus.SKIPPED, output = it.output.ifBlank { "Stopped before this step ran." })
                    } else {
                        it
                    }
                },
            )
            current = finished
            withContext(NonCancellable) { onUpdate(finished) }
        }
        val ok = current.steps.count { it.status == StepStatus.SUCCESS }
        logs.log(LogCategory.AGENT, "Plan finished: $ok/${current.steps.size} succeeded (${ctx.source})", current.summary, ok == current.steps.size)
        return current
    }

    private suspend fun repair(step: PlanStep, error: String): JsonObject? {
        val tool = registry.find(step.tool) ?: return null
        return runCatching {
            val raw = llm.complete(
                LlmRequest(
                    system = Prompts.repairArgs(step, tool, error),
                    messages = listOf(ChatMessage(Role.USER, "Fix the arguments.")),
                    jsonMode = true,
                    temperature = 0.0,
                ),
            )
            val obj = json.parseToJsonElement(PlanParser.extractJson(raw) ?: return null) as? JsonObject ?: return null
            if ((obj["give_up"] as? JsonPrimitive)?.booleanOrNull == true) null else obj["args"] as? JsonObject
        }.getOrNull()
    }

    suspend fun chatRequest(history: List<ChatMessage>): LlmRequest {
        val s = settings.current()
        return LlmRequest(Prompts.chat(memories(s), s.customInstructions, s.agentMode, Prompts.persona(s.friendMode, s.userName)), history)
    }

    suspend fun reportRequest(history: List<ChatMessage>, state: PlanState): LlmRequest {
        val s = settings.current()
        val system = Prompts.report(state, Prompts.persona(s.friendMode, s.userName)) + "\n" + (if (s.customInstructions.isNotBlank()) "User instructions: ${s.customInstructions}" else "")
        return LlmRequest(system, history, temperature = 0.3)
    }
}
