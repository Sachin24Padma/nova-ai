package com.nova.ai.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        NoteEntity::class,
        TaskEntity::class,
        ReminderEntity::class,
        MemoryEntity::class,
        DocumentEntity::class,
        WorkflowEntity::class,
        WorkflowRunEntity::class,
        ActivityLogEntity::class,
        CustomToolEntity::class,
        SavedPromptEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun reminderDao(): ReminderDao
    abstract fun memoryDao(): MemoryDao
    abstract fun documentDao(): DocumentDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun workflowRunDao(): WorkflowRunDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun customToolDao(): CustomToolDao
    abstract fun savedPromptDao(): SavedPromptDao

    companion object {
        const val NAME = "nova.db"
    }
}
