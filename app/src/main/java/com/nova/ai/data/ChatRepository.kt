package com.nova.ai.data

import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.Role
import com.nova.ai.data.db.ConversationDao
import com.nova.ai.data.db.ConversationEntity
import com.nova.ai.data.db.MessageDao
import com.nova.ai.data.db.MessageEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val conversations: ConversationDao,
    private val messages: MessageDao,
) {
    fun observeConversations(query: String): Flow<List<ConversationEntity>> =
        if (query.isBlank()) conversations.observeAll() else conversations.search(query.trim())

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> = messages.observe(conversationId)

    suspend fun createConversation(title: String): Long {
        val now = System.currentTimeMillis()
        return conversations.insert(ConversationEntity(title = title.ifBlank { "New chat" }, createdAt = now, updatedAt = now))
    }

    suspend fun voiceConversation(): Long =
        conversations.findByTitle(VOICE_TITLE)?.id ?: createConversation(VOICE_TITLE)

    suspend fun addMessage(
        conversationId: Long,
        role: Role,
        content: String,
        kind: String = KIND_TEXT,
        payload: String? = null,
    ): Long {
        val now = System.currentTimeMillis()
        val id = messages.insert(
            MessageEntity(
                conversationId = conversationId,
                role = role.name,
                content = content,
                createdAt = now,
                kind = kind,
                payload = payload,
            ),
        )
        conversations.touch(conversationId, now)
        return id
    }

    suspend fun getMessage(id: Long): MessageEntity? = messages.get(id)

    suspend fun updatePlan(messageId: Long, summary: String, payload: String) =
        messages.updatePlan(messageId, summary, payload)

    /** Recent text turns (oldest first) used as model context. Plan cards are excluded. */
    suspend fun history(conversationId: Long, window: Int): List<ChatMessage> =
        messages.recent(conversationId, window.coerceIn(2, 100))
            .reversed()
            .filter { it.kind == KIND_TEXT && it.content.isNotBlank() }
            .mapNotNull { m -> runCatching { Role.valueOf(m.role) }.getOrNull()?.let { ChatMessage(it, m.content) } }

    suspend fun rename(id: Long, title: String) = conversations.rename(id, title)
    suspend fun delete(id: Long) = conversations.delete(id)
    suspend fun deleteAll() = conversations.deleteAll()

    companion object {
        const val KIND_TEXT = "text"
        const val KIND_PLAN = "plan"
        const val VOICE_TITLE = "Voice session"
    }
}
