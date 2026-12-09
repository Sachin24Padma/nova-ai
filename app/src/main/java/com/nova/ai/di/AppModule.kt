package com.nova.ai.di

import android.content.Context
import androidx.room.Room
import com.nova.ai.data.db.ActivityLogDao
import com.nova.ai.data.db.ConversationDao
import com.nova.ai.data.db.CustomToolDao
import com.nova.ai.data.db.DocumentDao
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.MessageDao
import com.nova.ai.data.db.NoteDao
import com.nova.ai.data.db.NovaDatabase
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.SavedPromptDao
import com.nova.ai.data.db.TaskDao
import com.nova.ai.data.db.WorkflowDao
import com.nova.ai.data.db.WorkflowRunDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): NovaDatabase =
        Room.databaseBuilder(context, NovaDatabase::class.java, NovaDatabase.NAME).build()

    @Provides fun conversationDao(db: NovaDatabase): ConversationDao = db.conversationDao()
    @Provides fun messageDao(db: NovaDatabase): MessageDao = db.messageDao()
    @Provides fun noteDao(db: NovaDatabase): NoteDao = db.noteDao()
    @Provides fun taskDao(db: NovaDatabase): TaskDao = db.taskDao()
    @Provides fun reminderDao(db: NovaDatabase): ReminderDao = db.reminderDao()
    @Provides fun memoryDao(db: NovaDatabase): MemoryDao = db.memoryDao()
    @Provides fun documentDao(db: NovaDatabase): DocumentDao = db.documentDao()
    @Provides fun workflowDao(db: NovaDatabase): WorkflowDao = db.workflowDao()
    @Provides fun workflowRunDao(db: NovaDatabase): WorkflowRunDao = db.workflowRunDao()
    @Provides fun activityLogDao(db: NovaDatabase): ActivityLogDao = db.activityLogDao()
    @Provides fun customToolDao(db: NovaDatabase): CustomToolDao = db.customToolDao()
    @Provides fun savedPromptDao(db: NovaDatabase): SavedPromptDao = db.savedPromptDao()

    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}
