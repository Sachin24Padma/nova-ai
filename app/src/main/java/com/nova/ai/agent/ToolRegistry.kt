package com.nova.ai.agent

import com.nova.ai.tools.CustomToolFactory
import javax.inject.Inject
import javax.inject.Singleton

/** All tools NOVA can use: built-ins (Hilt multibinding) + user-defined HTTP plugins. */
@Singleton
class ToolRegistry @Inject constructor(
    builtIns: Set<@JvmSuppressWildcards NovaTool>,
    private val customTools: CustomToolFactory,
) {
    private val builtInMap: Map<String, NovaTool> = builtIns.associateBy { it.name }

    fun builtIns(): List<NovaTool> =
        builtInMap.values.sortedWith(compareBy<NovaTool> { it.category.ordinal }.thenBy { it.title })

    suspend fun all(): List<NovaTool> = builtIns() + customTools.load()

    suspend fun find(name: String): NovaTool? =
        builtInMap[name] ?: customTools.load().firstOrNull { it.name == name }
}
