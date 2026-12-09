package com.nova.ai.agent

/**
 * Specialised agents. Each has its own focus and a scoped set of tool categories;
 * the orchestrator assigns every plan step to an agent and the executor only lets
 * that agent use tools within its scope.
 */
enum class AgentRole(
    val id: String,
    val label: String,
    val description: String,
    val categories: Set<ToolCategory>,
) {
    ANDROID("android", "Android Automation Agent", "Launches apps, opens settings screens, controls media, alarms, flashlight, clipboard and (with permission) notifications and system navigation.", setOf(ToolCategory.DEVICE)),
    PRODUCTIVITY("productivity", "Productivity Agent", "Notes, reminders, calendar events and daily planning.", setOf(ToolCategory.PRODUCTIVITY)),
    TASKS("tasks", "Personal Task Manager Agent", "Creates, lists, prioritises and completes tasks; builds and runs automations.", setOf(ToolCategory.PRODUCTIVITY, ToolCategory.AUTOMATION)),
    RESEARCH("research", "Research Agent", "Searches the web and reads pages to answer questions with sources.", setOf(ToolCategory.WEB, ToolCategory.KNOWLEDGE, ToolCategory.UTILITY)),
    WEB("web", "Web Assistant Agent", "Opens websites, fetches pages and calls HTTP APIs and your custom plugins.", setOf(ToolCategory.WEB, ToolCategory.PLUGIN)),
    CODING("coding", "Coding Agent", "Explains and writes code, analyses JSON and tests APIs.", setOf(ToolCategory.UTILITY, ToolCategory.WEB)),
    FILES("files", "File Assistant Agent", "Reads, searches and summarises documents in your NOVA library.", setOf(ToolCategory.KNOWLEDGE)),
    KNOWLEDGE("knowledge", "Knowledge Assistant Agent", "Remembers what you approve and searches your notes, documents and memory.", setOf(ToolCategory.KNOWLEDGE, ToolCategory.UTILITY)),
    ;

    fun allows(tool: NovaTool) = tool.category in categories

    companion object {
        fun byId(id: String?): AgentRole? = entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        /** Default owner for a tool when the planner didn't pick a valid agent. */
        fun defaultFor(tool: NovaTool): AgentRole = when (tool.category) {
            ToolCategory.DEVICE -> ANDROID
            ToolCategory.PRODUCTIVITY -> PRODUCTIVITY
            ToolCategory.AUTOMATION -> TASKS
            ToolCategory.KNOWLEDGE -> KNOWLEDGE
            ToolCategory.WEB -> RESEARCH
            ToolCategory.UTILITY -> CODING
            ToolCategory.PLUGIN -> WEB
        }
    }
}
