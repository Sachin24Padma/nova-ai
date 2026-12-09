package com.nova.ai.automation

import android.content.Context
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolExecutor
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.WorkflowDao
import com.nova.ai.data.db.WorkflowRunDao
import com.nova.ai.data.db.WorkflowRunEntity
import com.nova.ai.device.NotificationHelper
import com.nova.ai.tools.BatteryReader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs a saved workflow step by step through the same [ToolExecutor] the chat agent uses,
 * evaluating If/Then conditions, recording a run log, and notifying on failure.
 * Safety boundary: HIGH-risk tools are never executed by workflows.
 */
@Singleton
class WorkflowEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workflows: WorkflowDao,
    private val runs: WorkflowRunDao,
    private val registry: ToolRegistry,
    private val executor: ToolExecutor,
    private val notifications: NotificationHelper,
    private val logs: ActivityLogRepository,
) {
    private val running = Collections.synchronizedSet(mutableSetOf<Long>())

    suspend fun run(workflowId: Long, trigger: String, background: Boolean): WorkflowRunEntity? {
        val wf = workflows.get(workflowId) ?: return null
        if (!running.add(workflowId)) {
            logs.log(LogCategory.AUTOMATION, "${wf.name}: skipped (already running)", trigger, false)
            return null
        }
        try {
            val started = System.currentTimeMillis()
            var run = WorkflowRunEntity(workflowId = wf.id, workflowName = wf.name, trigger = trigger, startedAt = started, status = "RUNNING")
            run = run.copy(id = runs.insert(run))
            val steps = WorkflowCodec.steps(wf.stepsJson)
            val log = StringBuilder()
            var prevOutput: String? = null
            var prevSuccess: Boolean? = null
            var ran = 0
            var failed = 0
            for ((i, step) in steps.withIndex()) {
                val label = "${i + 1}. ${step.tool}"
                // Plain if (not ?.let) — `continue` inside an inline lambda is not allowed in Kotlin 2.0.
                val c = step.condition
                if (c != null) {
                    val battery = BatteryReader.read(context)
                    val env = ConditionEnv(battery?.percent, battery?.charging, LocalDateTime.now())
                    if (!ConditionEvaluator.evaluate(c, prevOutput, prevSuccess, env)) {
                        log.appendLine("$label — skipped (condition not met: ${c.describe()})")
                        continue
                    }
                }
                val tool = registry.find(step.tool)
                if (tool?.risk == RiskLevel.HIGH) {
                    failed++
                    prevSuccess = false
                    log.appendLine("$label — BLOCKED: sensitive tools never run inside automations")
                    continue
                }
                val result = executor.execute(step.tool, step.args, ExecContext(background, "automation: ${wf.name}"), prevOutput)
                ran++
                prevOutput = result.output
                prevSuccess = result.success
                if (!result.success) failed++
                log.appendLine("$label — ${if (result.success) "OK" else "FAILED"}: ${result.output.take(600)}")
                if (!result.success && step.stopOnFailure) {
                    log.appendLine("Stopped: step is marked 'stop on failure'.")
                    break
                }
            }
            val status = when {
                steps.isEmpty() -> "FAILED"
                failed == 0 -> "SUCCESS"
                failed >= ran && ran > 0 -> "FAILED"
                else -> "PARTIAL"
            }
            if (steps.isEmpty()) log.appendLine("This workflow has no steps.")
            run = run.copy(finishedAt = System.currentTimeMillis(), status = status, log = log.toString().trim())
            runs.update(run)
            workflows.setLastRun(wf.id, started)
            logs.log(LogCategory.AUTOMATION, "${wf.name}: $status ($trigger)", run.log, status == "SUCCESS")
            if (status != "SUCCESS") {
                notifications.post(NotificationHelper.CH_AUTOMATIONS, "Automation \"${wf.name}\" ${status.lowercase()}", run.log.take(500), route = "automations")
            }
            return run
        } finally {
            running.remove(workflowId)
        }
    }
}
