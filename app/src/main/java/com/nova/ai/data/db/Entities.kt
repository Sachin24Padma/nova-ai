package com.nova.ai.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * kind = "text" for normal messages, "plan" for an agent execution plan card
 * (payload holds the serialized PlanState).
 */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val content: String,
    val createdAt: Long,
    val kind: String = "text",
    val payload: String? = null,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val tags: String = "",
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** 0 = low, 1 = normal, 2 = high, 3 = urgent */
    val priority: Int = 1,
    val dueAt: Long? = null,
    val done: Boolean = false,
    val createdAt: Long,
    val completedAt: Long? = null,
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val triggerAt: Long,
    val fired: Boolean = false,
    val createdAt: Long,
)

/** Facts, preferences and instructions the user explicitly approved NOVA to remember. */
@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val category: String = "fact",
    val createdAt: Long,
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mimeType: String,
    val text: String,
    val charCount: Int,
    val truncated: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "workflows", indices = [Index("triggerType")])
data class WorkflowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val triggerType: String,
    val triggerJson: String,
    val stepsJson: String,
    val enabled: Boolean = true,
    val createdAt: Long,
    val lastRunAt: Long? = null,
)

@Entity(tableName = "workflow_runs", indices = [Index("workflowId")])
data class WorkflowRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workflowId: Long,
    val workflowName: String,
    val trigger: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    /** RUNNING, SUCCESS, PARTIAL, FAILED */
    val status: String,
    val log: String = "",
)

@Entity(tableName = "activity_logs", indices = [Index("timestamp"), Index("category")])
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val category: String,
    val title: String,
    val detail: String = "",
    val success: Boolean = true,
)

/** User-defined HTTP plugin exposed to the agent as a tool. */
@Entity(tableName = "custom_tools")
data class CustomToolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val method: String = "GET",
    val urlTemplate: String,
    val headersTemplate: String = "",
    val bodyTemplate: String = "",
    /** Comma separated parameter names used as {{param}} in the templates. */
    val paramNames: String = "",
    val enabled: Boolean = true,
    val createdAt: Long,
)

@Entity(tableName = "saved_prompts")
data class SavedPromptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val prompt: String,
    val createdAt: Long,
)
