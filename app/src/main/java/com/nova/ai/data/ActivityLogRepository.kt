package com.nova.ai.data

import com.nova.ai.data.db.ActivityLogDao
import com.nova.ai.data.db.ActivityLogEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

enum class LogCategory(val label: String) {
    CHAT("Chat"),
    AGENT("Agent"),
    TOOL("Tool"),
    AUTOMATION("Automation"),
    SECURITY("Security"),
    ERROR("Error"),
}

/** Transparent, user-visible record of everything NOVA does on the user's behalf. */
@Singleton
class ActivityLogRepository @Inject constructor(private val dao: ActivityLogDao) {

    fun observe(category: LogCategory?): Flow<List<ActivityLogEntity>> =
        if (category == null) dao.observe(LIMIT) else dao.observeByCategory(category.name, LIMIT)

    fun observeAgentActivity(): Flow<List<ActivityLogEntity>> =
        dao.observeCategories(listOf(LogCategory.AGENT.name, LogCategory.TOOL.name), 200)

    suspend fun log(category: LogCategory, title: String, detail: String = "", success: Boolean = true) {
        dao.insert(
            ActivityLogEntity(
                timestamp = System.currentTimeMillis(),
                category = category.name,
                title = title.take(200),
                detail = detail.take(4000),
                success = success,
            ),
        )
    }

    suspend fun prune(retentionDays: Int) {
        dao.deleteBefore(System.currentTimeMillis() - retentionDays.coerceAtLeast(1) * 86_400_000L)
    }

    suspend fun clear() = dao.deleteAll()

    private companion object {
        const val LIMIT = 500
    }
}
