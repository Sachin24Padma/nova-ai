package com.nova.ai.automation

import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.WorkflowDao
import com.nova.ai.data.db.WorkflowEntity
import javax.inject.Inject
import javax.inject.Singleton

class WorkflowValidationException(message: String) : Exception(message)

@Singleton
class WorkflowRepository @Inject constructor(
    private val dao: WorkflowDao,
    private val scheduler: WorkflowScheduler,
    private val registry: ToolRegistry,
    private val logs: ActivityLogRepository,
) {
    fun observe() = dao.observeAll()

    /** Rejects unknown tools and sensitive (HIGH-risk) tools — the automation safety boundary. */
    suspend fun validate(draft: WorkflowDraft) {
        if (draft.name.isBlank()) throw WorkflowValidationException("Give the automation a name.")
        if (draft.steps.isEmpty()) throw WorkflowValidationException("Add at least one step.")
        if (draft.trigger.type !in TriggerType.all) throw WorkflowValidationException("Unknown trigger '${draft.trigger.type}'.")
        if (draft.trigger.type == TriggerType.NOTIFICATION && draft.trigger.notificationApp.isNullOrBlank() && draft.trigger.notificationKeyword.isNullOrBlank()) {
            throw WorkflowValidationException("Notification triggers need an app or a keyword.")
        }
        draft.steps.forEach { step ->
            val tool = registry.find(step.tool) ?: throw WorkflowValidationException("Unknown tool '${step.tool}'.")
            if (tool.risk == RiskLevel.HIGH) throw WorkflowValidationException("'${tool.title}' is sensitive and can't be used in automations.")
        }
    }

    suspend fun save(draft: WorkflowDraft, existingId: Long = 0, enabled: Boolean = true): Long {
        validate(draft)
        val existing = if (existingId > 0) dao.get(existingId) else null
        val entity = WorkflowEntity(
            id = existingId.coerceAtLeast(0),
            name = draft.name.trim(),
            description = draft.description.trim(),
            triggerType = draft.trigger.type,
            triggerJson = WorkflowCodec.encodeTrigger(draft.trigger),
            stepsJson = WorkflowCodec.encodeSteps(draft.steps),
            enabled = enabled,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            lastRunAt = existing?.lastRunAt,
        )
        val id = dao.upsert(entity).let { if (it > 0) it else existingId }
        scheduler.schedule(entity.copy(id = id), hasBattery())
        logs.log(LogCategory.AUTOMATION, "Saved automation \"${entity.name}\"", draft.trigger.describe())
        return id
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        dao.setEnabled(id, enabled)
        dao.get(id)?.let { scheduler.schedule(it, hasBattery()) }
        logs.log(LogCategory.AUTOMATION, "Automation #$id ${if (enabled) "resumed" else "paused"}")
    }

    suspend fun delete(id: Long) {
        scheduler.cancel(id)
        dao.delete(id)
        scheduler.updateBatteryMonitor(hasBattery())
        logs.log(LogCategory.AUTOMATION, "Deleted automation #$id")
    }

    suspend fun draftOf(id: Long): WorkflowDraft? = dao.get(id)?.let {
        WorkflowDraft(it.name, it.description, WorkflowCodec.trigger(it.triggerJson), WorkflowCodec.steps(it.stepsJson))
    }

    private suspend fun hasBattery() = dao.enabledByTrigger(TriggerType.BATTERY_LOW).isNotEmpty()
}
