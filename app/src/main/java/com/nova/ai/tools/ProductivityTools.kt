package com.nova.ai.tools

import android.Manifest
import android.os.Build
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.bool
import com.nova.ai.agent.int
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.MemoryEntity
import com.nova.ai.data.db.NoteDao
import com.nova.ai.data.db.NoteEntity
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.TaskDao
import com.nova.ai.data.db.TaskEntity
import com.nova.ai.device.NotificationHelper
import com.nova.ai.productivity.ReminderScheduler
import com.nova.ai.util.DateParsing
import kotlinx.serialization.json.JsonObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private fun priorityName(p: Int) = when (p) {
    0 -> "low"
    2 -> "high"
    3 -> "urgent"
    else -> "normal"
}

private fun parsePriority(text: String?): Int = when (text?.lowercase()?.trim()) {
    "low", "0" -> 0
    "high", "2" -> 2
    "urgent", "critical", "3" -> 3
    else -> 1
}

class CreateNoteTool @Inject constructor(private val dao: NoteDao) : NovaTool {
    override val name = "create_note"
    override val title = "Create note"
    override val description = "Save a note (also used for bookmarks: put the URL in content and tag 'bookmark')."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("title", "string", "Note title"),
        ToolParam("content", "string", "Note body"),
        ToolParam("tags", "string", "Comma separated tags", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val now = System.currentTimeMillis()
        val id = dao.upsert(NoteEntity(title = args.reqStr("title"), content = args.str("content").orEmpty(), tags = args.str("tags").orEmpty(), createdAt = now, updatedAt = now))
        return ToolResult.ok("Note saved (id $id): ${args.reqStr("title")}")
    }
}

class SearchNotesTool @Inject constructor(private val dao: NoteDao) : NovaTool {
    override val name = "search_notes"
    override val title = "Search notes"
    override val description = "Search the user's notes and bookmarks by text; empty query returns recent notes."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("query", "string", "Search text", required = false))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val q = args.str("query")
        val notes = if (q == null) dao.recent(10) else dao.search(q, 10)
        if (notes.isEmpty()) return ToolResult.ok("No notes found${q?.let { " for \"$it\"" } ?: ""}.")
        return ToolResult.ok(notes.joinToString("\n\n") { "# ${it.title}${if (it.tags.isNotBlank()) " [${it.tags}]" else ""}\n${it.content.take(800)}" })
    }
}

class CreateTaskTool @Inject constructor(private val dao: TaskDao) : NovaTool {
    override val name = "create_task"
    override val title = "Create task"
    override val description = "Add a to-do task with optional due date and priority."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("title", "string", "Task title"),
        ToolParam("due", "string", "Due date-time YYYY-MM-DDTHH:MM", required = false),
        ToolParam("priority", "string", "low, normal, high or urgent", required = false),
        ToolParam("notes", "string", "Extra details", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val due = args.str("due")?.let { DateParsing.parseLocal(it) ?: throw ToolArgException("due must be YYYY-MM-DDTHH:MM") }
        val priority = parsePriority(args.str("priority"))
        val id = dao.upsert(TaskEntity(title = args.reqStr("title"), notes = args.str("notes").orEmpty(), priority = priority, dueAt = due, createdAt = System.currentTimeMillis()))
        return ToolResult.ok("Task #$id added: ${args.reqStr("title")} (${priorityName(priority)}${due?.let { ", due ${DateParsing.format(it)}" } ?: ""}).")
    }
}

class ListTasksTool @Inject constructor(private val dao: TaskDao) : NovaTool {
    override val name = "list_tasks"
    override val title = "List tasks"
    override val description = "List the user's tasks (open ones by default) with ids, priority and due dates."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("include_done", "boolean", "Also include completed tasks", required = false))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val tasks = dao.list(args.bool("include_done") == true, 50)
        if (tasks.isEmpty()) return ToolResult.ok("No tasks.")
        return ToolResult.ok(
            tasks.joinToString("\n") { t ->
                "#${t.id} [${if (t.done) "x" else " "}] ${t.title} — ${priorityName(t.priority)}${t.dueAt?.let { ", due ${DateParsing.format(it)}" } ?: ""}"
            },
        )
    }
}

class CompleteTaskTool @Inject constructor(private val dao: TaskDao) : NovaTool {
    override val name = "complete_task"
    override val title = "Complete task"
    override val description = "Mark a task done by id, or by matching its title."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("id", "integer", "Task id", required = false),
        ToolParam("title", "string", "Part of the task title", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val task = args.int("id")?.let { dao.get(it.toLong()) }
            ?: args.str("title")?.let { q -> dao.findOpen(q).let { if (it.size == 1) it.first() else if (it.size > 1) return ToolResult.fail("Several open tasks match \"$q\": ${it.joinToString { t -> "#${t.id} ${t.title}" }}. Which one?") else null } }
            ?: return ToolResult.fail("No matching open task found.")
        dao.setDone(task.id, true, System.currentTimeMillis())
        return ToolResult.ok("Marked done: #${task.id} ${task.title}")
    }
}

class SetReminderTool @Inject constructor(private val scheduler: ReminderScheduler) : NovaTool {
    override val name = "set_reminder"
    override val title = "Set reminder"
    override val description = "Schedule a reminder notification at a specific local date-time."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("text", "string", "What to remind about"),
        ToolParam("at", "string", "When, YYYY-MM-DDTHH:MM local time"),
    )
    override val permissions: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val at = DateParsing.parseLocal(args.reqStr("at")) ?: throw ToolArgException("'at' must be YYYY-MM-DDTHH:MM")
        if (at <= System.currentTimeMillis()) throw ToolArgException("that time is in the past")
        val reminder = scheduler.create(args.reqStr("text"), at)
        val precision = if (scheduler.exactAlarmsAllowed()) "" else " (exact alarms are off, so Android may deliver it a few minutes late — enable 'Alarms & reminders' in Permissions)"
        return ToolResult.ok("Reminder #${reminder.id} set for ${DateParsing.format(at)}: ${reminder.text}$precision")
    }
}

class ListRemindersTool @Inject constructor(private val dao: ReminderDao) : NovaTool {
    override val name = "list_reminders"
    override val title = "List reminders"
    override val description = "List upcoming reminders."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val items = dao.pending()
        if (items.isEmpty()) return ToolResult.ok("No upcoming reminders.")
        return ToolResult.ok(items.joinToString("\n") { "#${it.id} ${DateParsing.format(it.triggerAt)} — ${it.text}" })
    }
}

class NotifyTool @Inject constructor(private val notifications: NotificationHelper) : NovaTool {
    override val name = "notify"
    override val title = "Show notification"
    override val description = "Post a notification to the user right now (useful in automations)."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("title", "string", "Notification title"),
        ToolParam("text", "string", "Notification text"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val posted = notifications.post(NotificationHelper.CH_AUTOMATIONS, args.reqStr("title"), args.str("text").orEmpty())
        return if (posted) ToolResult.ok("Notification shown.") else ToolResult.fail("Notifications are disabled for NOVA. Allow them in NOVA → Permissions.")
    }
}

class CurrentTimeTool @Inject constructor() : NovaTool {
    override val name = "current_datetime"
    override val title = "Current date & time"
    override val description = "Get the current local date, time and weekday."
    override val category = ToolCategory.UTILITY
    override val risk = RiskLevel.LOW
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult =
        ToolResult.ok(LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm")))
}

class SaveMemoryTool @Inject constructor(private val dao: MemoryDao) : NovaTool {
    override val name = "save_memory"
    override val title = "Remember"
    override val description = "Store a fact, preference or instruction the user explicitly asked NOVA to remember."
    override val category = ToolCategory.KNOWLEDGE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("content", "string", "What to remember, as a short sentence"),
        ToolParam("category", "string", "fact, preference or instruction", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val category = args.str("category")?.lowercase()?.takeIf { it in setOf("fact", "preference", "instruction") } ?: "fact"
        dao.insert(MemoryEntity(content = args.reqStr("content"), category = category, createdAt = System.currentTimeMillis()))
        return ToolResult.ok("Remembered ($category): ${args.reqStr("content")}")
    }
}
