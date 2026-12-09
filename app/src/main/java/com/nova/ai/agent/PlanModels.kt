package com.nova.ai.agent

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
enum class StepStatus { PENDING, RUNNING, SUCCESS, FAILED, SKIPPED }

@Serializable
enum class PlanStatus { AWAITING_APPROVAL, RUNNING, COMPLETED, REJECTED }

@Serializable
data class PlanStep(
    val id: Int = 0,
    val agent: String = "",
    val tool: String = "",
    val args: JsonObject = JsonObject(emptyMap()),
    val reason: String = "",
    val status: StepStatus = StepStatus.PENDING,
    val output: String = "",
    val risk: RiskLevel = RiskLevel.LOW,
    val toolTitle: String = "",
)

/** Raw plan as produced by the model. */
@Serializable
data class AgentPlan(
    val summary: String = "",
    val steps: List<PlanStep> = emptyList(),
)

/** Plan + execution state, persisted in the chat as a plan card. */
@Serializable
data class PlanState(
    val summary: String,
    val steps: List<PlanStep>,
    val status: PlanStatus,
    val requiresApproval: Boolean,
) {
    fun updateStep(index: Int, transform: (PlanStep) -> PlanStep): PlanState =
        copy(steps = steps.mapIndexed { i, s -> if (i == index) transform(s) else s })

    fun encode(): String = codec.encodeToString(serializer(), this)

    companion object {
        private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        fun decode(raw: String?): PlanState? =
            raw?.let { runCatching { codec.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

object PlanParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** Pulls the outermost JSON object out of a model response (handles ``` fences and chatter). */
    fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    fun parse(text: String): AgentPlan? {
        val raw = extractJson(text) ?: return null
        val plan = runCatching { json.decodeFromString(AgentPlan.serializer(), raw) }.getOrNull() ?: return null
        return plan.copy(
            steps = plan.steps
                .filter { it.tool.isNotBlank() }
                .take(MAX_STEPS)
                .mapIndexed { i, s -> s.copy(id = i + 1, status = StepStatus.PENDING, output = "") },
        )
    }

    const val MAX_STEPS = 12
}
