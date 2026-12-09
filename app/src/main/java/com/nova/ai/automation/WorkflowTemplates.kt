package com.nova.ai.automation

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Ready-made, offline-available automation templates. */
object WorkflowTemplates {
    val all: List<WorkflowDraft> = listOf(
        WorkflowDraft(
            name = "Morning task briefing",
            description = "Every morning, list open tasks and send them as a notification.",
            trigger = WorkflowTrigger(type = TriggerType.DAILY, time = "08:00"),
            steps = listOf(
                WorkflowStep("list_tasks"),
                WorkflowStep("notify", buildJsonObject { put("title", "Today's tasks"); put("text", "{{prev}}") }, StepCondition("prev_success")),
            ),
        ),
        WorkflowDraft(
            name = "Study mode",
            description = "Run manually: set a 50-minute focus timer and open your study app.",
            trigger = WorkflowTrigger(type = TriggerType.MANUAL),
            steps = listOf(
                WorkflowStep("set_timer", buildJsonObject { put("seconds", 3000); put("label", "Focus session") }),
                WorkflowStep("launch_app", buildJsonObject { put("app_name", "Google Classroom") }),
            ),
        ),
        WorkflowDraft(
            name = "Daily productivity report",
            description = "Every evening, AI summarises your tasks into a short report notification (needs internet).",
            trigger = WorkflowTrigger(type = TriggerType.DAILY, time = "20:00"),
            steps = listOf(
                WorkflowStep("list_tasks", buildJsonObject { put("include_done", JsonPrimitive(true)) }),
                WorkflowStep("ask_ai", buildJsonObject { put("prompt", "Write a 3-line productivity report (done vs pending, one suggestion for tomorrow) from these tasks:\n{{prev}}") }),
                WorkflowStep("notify", buildJsonObject { put("title", "Your day in review"); put("text", "{{prev}}") }, StepCondition("prev_success")),
            ),
        ),
        WorkflowDraft(
            name = "Low battery alert",
            description = "When battery drops below 20% and you're not charging, remind you to plug in.",
            trigger = WorkflowTrigger(type = TriggerType.BATTERY_LOW, batteryBelow = 20),
            steps = listOf(
                WorkflowStep("notify", buildJsonObject { put("title", "Battery low"); put("text", "Battery is below 20%. Plug in or turn on Battery Saver.") }, StepCondition("not_charging")),
            ),
        ),
        WorkflowDraft(
            name = "OTP / bank alert to notes",
            description = "When a notification mentions 'debited', save it as a note (needs notification access).",
            trigger = WorkflowTrigger(type = TriggerType.NOTIFICATION, notificationKeyword = "debited"),
            steps = listOf(
                WorkflowStep("create_note", buildJsonObject { put("title", "Bank alert {{datetime}}"); put("content", "A 'debited' notification arrived at {{time}}."); put("tags", "finance") }),
            ),
        ),
    )
}
