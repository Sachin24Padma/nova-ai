package com.nova.ai.automation

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * type: manual | daily | interval | battery_low | notification
 * daily: time "HH:mm", optional days (1=Mon … 7=Sun)
 * interval: intervalMinutes (>= 15, Android WorkManager minimum)
 * battery_low: batteryBelow (percent)
 * notification: notificationKeyword and/or notificationApp
 */
@Serializable
data class WorkflowTrigger(
    val type: String = TriggerType.MANUAL,
    val time: String? = null,
    val days: List<Int>? = null,
    val intervalMinutes: Int? = null,
    val batteryBelow: Int? = null,
    val notificationKeyword: String? = null,
    val notificationApp: String? = null,
) {
    fun describe(): String = when (type) {
        TriggerType.DAILY -> "Every day at ${time ?: "08:00"}" + (days?.takeIf { it.isNotEmpty() && it.size < 7 }?.let { d -> " on " + d.sorted().joinToString { DAY_NAMES.getOrElse(it - 1) { "?" } } } ?: "")
        TriggerType.INTERVAL -> "Every ${intervalMinutes ?: 60} minutes"
        TriggerType.BATTERY_LOW -> "When battery drops below ${batteryBelow ?: 20}%"
        TriggerType.NOTIFICATION -> "When a notification" + (notificationApp?.let { " from $it" } ?: "") + (notificationKeyword?.let { " contains \"$it\"" } ?: "") + " arrives"
        else -> "Manual — run it yourself or ask NOVA"
    }

    companion object {
        val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    }
}

object TriggerType {
    const val MANUAL = "manual"
    const val DAILY = "daily"
    const val INTERVAL = "interval"
    const val BATTERY_LOW = "battery_low"
    const val NOTIFICATION = "notification"
    val all = listOf(MANUAL, DAILY, INTERVAL, BATTERY_LOW, NOTIFICATION)
}

/**
 * If/Then condition checked before a step runs; the step is skipped when false.
 * type: prev_success | prev_failed | prev_contains | prev_not_contains |
 *       battery_below | battery_above | charging | not_charging | time_after | time_before | weekday
 */
@Serializable
data class StepCondition(val type: String, val value: String = "") {
    fun describe(): String = when (type) {
        "prev_success" -> "previous step succeeded"
        "prev_failed" -> "previous step failed"
        "prev_contains" -> "previous output contains \"$value\""
        "prev_not_contains" -> "previous output doesn't contain \"$value\""
        "battery_below" -> "battery below $value%"
        "battery_above" -> "battery above $value%"
        "charging" -> "phone is charging"
        "not_charging" -> "phone is not charging"
        "time_after" -> "time is after $value"
        "time_before" -> "time is before $value"
        "weekday" -> "day is one of $value"
        else -> type
    }

    companion object {
        val TYPES = listOf("prev_success", "prev_failed", "prev_contains", "prev_not_contains", "battery_below", "battery_above", "charging", "not_charging", "time_after", "time_before", "weekday")
    }
}

@Serializable
data class WorkflowStep(
    val tool: String,
    val args: JsonObject = JsonObject(emptyMap()),
    val condition: StepCondition? = null,
    val stopOnFailure: Boolean = false,
)

@Serializable
data class WorkflowDraft(
    val name: String = "",
    val description: String = "",
    val trigger: WorkflowTrigger = WorkflowTrigger(),
    val steps: List<WorkflowStep> = emptyList(),
)

object WorkflowCodec {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; encodeDefaults = false }

    fun trigger(raw: String): WorkflowTrigger = runCatching { json.decodeFromString(WorkflowTrigger.serializer(), raw) }.getOrDefault(WorkflowTrigger())
    fun steps(raw: String): List<WorkflowStep> = runCatching { json.decodeFromString(ListSerializer(WorkflowStep.serializer()), raw) }.getOrDefault(emptyList())
    fun encodeTrigger(t: WorkflowTrigger): String = json.encodeToString(WorkflowTrigger.serializer(), t)
    fun encodeSteps(s: List<WorkflowStep>): String = json.encodeToString(ListSerializer(WorkflowStep.serializer()), s)
    fun draft(raw: String): WorkflowDraft? = runCatching { json.decodeFromString(WorkflowDraft.serializer(), raw) }.getOrNull()
}
