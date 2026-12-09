package com.nova.ai.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query(
        """SELECT DISTINCT c.* FROM conversations c
           LEFT JOIN messages m ON m.conversationId = c.id
           WHERE c.title LIKE '%' || :query || '%' OR m.content LIKE '%' || :query || '%'
           ORDER BY c.updatedAt DESC""",
    )
    fun search(query: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE title = :title ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findByTitle(title: String): ConversationEntity?

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)

    @Query("UPDATE conversations SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM conversations")
    fun observeCount(): Flow<Int>
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id ASC")
    fun observe(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id DESC LIMIT :limit")
    suspend fun recent(conversationId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: Long): MessageEntity?

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("UPDATE messages SET payload = :payload, content = :content WHERE id = :id")
    suspend fun updatePlan(id: Long, content: String, payload: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query(
        """SELECT * FROM notes WHERE title LIKE '%' || :query || '%'
           OR content LIKE '%' || :query || '%' OR tags LIKE '%' || :query || '%'
           ORDER BY pinned DESC, updatedAt DESC LIMIT :limit""",
    )
    suspend fun search(query: String, limit: Int = 20): List<NoteEntity>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<NoteEntity>

    @Upsert
    suspend fun upsert(note: NoteEntity): Long

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM notes")
    suspend fun deleteAll()
}

@Dao
interface TaskDao {
    @Query(
        """SELECT * FROM tasks ORDER BY done ASC, priority DESC,
           CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, createdAt DESC""",
    )
    fun observeAll(): Flow<List<TaskEntity>>

    @Query(
        """SELECT * FROM tasks WHERE (:includeDone = 1 OR done = 0) ORDER BY done ASC, priority DESC,
           CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC LIMIT :limit""",
    )
    suspend fun list(includeDone: Boolean, limit: Int = 50): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE done = 0 AND title LIKE '%' || :query || '%' LIMIT 5")
    suspend fun findOpen(query: String): List<TaskEntity>

    @Upsert
    suspend fun upsert(task: TaskEntity): Long

    @Query("UPDATE tasks SET done = :done, completedAt = :completedAt WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean, completedAt: Long?)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE fired = 0 ORDER BY triggerAt ASC")
    fun observePending(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE fired = 0 ORDER BY triggerAt ASC")
    suspend fun pending(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): ReminderEntity?

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET fired = 1 WHERE id = :id")
    suspend fun markFired(id: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE content LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT 20")
    suspend fun search(query: String): List<MemoryEntity>

    @Insert
    suspend fun insert(memory: MemoryEntity): Long

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    suspend fun all(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents WHERE name LIKE '%' || :name || '%' ORDER BY createdAt DESC LIMIT 1")
    suspend fun findByName(name: String): DocumentEntity?

    @Query(
        """SELECT * FROM documents WHERE name LIKE '%' || :query || '%' OR text LIKE '%' || :query || '%'
           ORDER BY createdAt DESC LIMIT 10""",
    )
    suspend fun search(query: String): List<DocumentEntity>

    @Insert
    suspend fun insert(document: DocumentEntity): Long

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM documents")
    suspend fun deleteAll()
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows ORDER BY createdAt DESC")
    suspend fun all(): List<WorkflowEntity>

    @Query("SELECT * FROM workflows WHERE id = :id")
    suspend fun get(id: Long): WorkflowEntity?

    @Query("SELECT * FROM workflows WHERE name LIKE '%' || :name || '%' ORDER BY createdAt DESC LIMIT 1")
    suspend fun findByName(name: String): WorkflowEntity?

    @Query("SELECT * FROM workflows WHERE enabled = 1 AND triggerType = :type")
    suspend fun enabledByTrigger(type: String): List<WorkflowEntity>

    @Upsert
    suspend fun upsert(workflow: WorkflowEntity): Long

    @Query("UPDATE workflows SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE workflows SET lastRunAt = :time WHERE id = :id")
    suspend fun setLastRun(id: Long, time: Long)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface WorkflowRunDao {
    @Query("SELECT * FROM workflow_runs ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<WorkflowRunEntity>>

    @Insert
    suspend fun insert(run: WorkflowRunEntity): Long

    @Update
    suspend fun update(run: WorkflowRunEntity)

    @Query("DELETE FROM workflow_runs")
    suspend fun deleteAll()
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<ActivityLogEntity>>

    @Query("SELECT * FROM activity_logs WHERE category = :category ORDER BY timestamp DESC LIMIT :limit")
    fun observeByCategory(category: String, limit: Int): Flow<List<ActivityLogEntity>>

    @Query("SELECT * FROM activity_logs WHERE category IN (:categories) ORDER BY timestamp DESC LIMIT :limit")
    fun observeCategories(categories: List<String>, limit: Int): Flow<List<ActivityLogEntity>>

    @Insert
    suspend fun insert(entry: ActivityLogEntity): Long

    @Query("DELETE FROM activity_logs WHERE timestamp < :before")
    suspend fun deleteBefore(before: Long)

    @Query("DELETE FROM activity_logs")
    suspend fun deleteAll()
}

@Dao
interface CustomToolDao {
    @Query("SELECT * FROM custom_tools ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomToolEntity>>

    @Query("SELECT * FROM custom_tools WHERE enabled = 1 ORDER BY name ASC")
    suspend fun enabled(): List<CustomToolEntity>

    @Upsert
    suspend fun upsert(tool: CustomToolEntity): Long

    @Query("DELETE FROM custom_tools WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SavedPromptDao {
    @Query("SELECT * FROM saved_prompts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedPromptEntity>>

    @Insert
    suspend fun insert(prompt: SavedPromptEntity): Long

    @Query("DELETE FROM saved_prompts WHERE id = :id")
    suspend fun delete(id: Long)
}
