package com.nova.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nova.ai.data.db.ConversationEntity
import com.nova.ai.data.db.MessageEntity
import com.nova.ai.data.db.NoteEntity
import com.nova.ai.data.db.NovaDatabase
import com.nova.ai.data.db.TaskEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real Room schema and SQL queries on a device/emulator (in-memory DB). */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: NovaDatabase

    @Before fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun close() = db.close()

    @Test fun notesSearchMatchesTitleContentAndTags() = runTest {
        val now = System.currentTimeMillis()
        db.noteDao().upsert(NoteEntity(title = "Groceries", content = "milk, eggs", createdAt = now, updatedAt = now))
        db.noteDao().upsert(NoteEntity(title = "Ideas", content = "app", tags = "work", pinned = true, createdAt = now, updatedAt = now))
        assertEquals(1, db.noteDao().search("eggs").size)
        assertEquals("Ideas", db.noteDao().search("work").single().title)
        assertEquals("Ideas", db.noteDao().observeAll().first().first().title) // pinned first
    }

    @Test fun tasksSortOpenByPriorityAndComplete() = runTest {
        val now = System.currentTimeMillis()
        val low = db.taskDao().upsert(TaskEntity(title = "low", priority = 0, createdAt = now))
        db.taskDao().upsert(TaskEntity(title = "urgent", priority = 3, createdAt = now))
        assertEquals(listOf("urgent", "low"), db.taskDao().list(includeDone = false).map { it.title })
        db.taskDao().setDone(low, true, now)
        assertEquals(listOf("urgent"), db.taskDao().list(includeDone = false).map { it.title })
        assertEquals(2, db.taskDao().list(includeDone = true).size)
        assertTrue(db.taskDao().get(low)!!.done)
    }

    @Test fun deletingConversationCascadesToMessages() = runTest {
        val now = System.currentTimeMillis()
        val id = db.conversationDao().insert(ConversationEntity(title = "Chat", createdAt = now, updatedAt = now))
        db.messageDao().insert(MessageEntity(conversationId = id, role = "user", content = "hello world", createdAt = now))
        assertEquals("Chat", db.conversationDao().search("world").first().single().title)
        db.conversationDao().delete(id)
        assertNull(db.conversationDao().get(id))
        assertTrue(db.messageDao().recent(id, 10).isEmpty())
    }
}
