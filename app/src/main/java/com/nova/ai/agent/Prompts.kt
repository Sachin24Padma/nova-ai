package com.nova.ai.agent

import com.nova.ai.data.db.MemoryEntity
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Prompts {

    fun nowLine(now: LocalDateTime = LocalDateTime.now()): String =
        "Current local date/time: ${now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))} " +
            "(${now.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}), timezone ${ZoneId.systemDefault().id}."

    private fun personal(memories: List<MemoryEntity>, customInstructions: String): String = buildString {
        if (memories.isNotEmpty()) {
            appendLine("Things the user asked you to remember:")
            memories.forEach { appendLine("- [${it.category}] ${it.content}") }
        }
        if (customInstructions.isNotBlank()) {
            appendLine("User's custom instructions (follow them unless they conflict with safety rules):")
            appendLine(customInstructions.trim())
        }
    }

    fun toolCatalog(tools: List<NovaTool>): String = buildString {
        AgentRole.entries.forEach { role ->
            val owned = tools.filter { AgentRole.defaultFor(it) == role }
            appendLine("Agent \"${role.id}\" — ${role.label}: ${role.description}")
            owned.forEach { t ->
                append("  • ${t.name} (risk: ${t.risk.name.lowercase()}): ${t.description}")
                if (t.params.isNotEmpty()) {
                    append(" Args: ")
                    append(t.params.joinToString("; ") { p -> "${p.name} (${p.type}${if (p.required) ", required" else ", optional"}) ${p.description}" })
                }
                appendLine()
            }
        }
    }

    fun planner(tools: List<NovaTool>, memories: List<MemoryEntity>, customInstructions: String): String = """
You are the planning engine of NOVA, a personal AI assistant running on the user's Android phone.
Decide whether the user's LATEST message needs tools. If it does, produce an execution plan.

Respond with ONLY one JSON object (no markdown, no prose):
{"summary": "<one short sentence, in the user's language, describing what you will do>",
 "steps": [{"agent": "<agent id>", "tool": "<tool name>", "args": {<argument name>: <value>}, "reason": "<why this step>"}]}

Rules:
- If the message can be answered directly (conversation, questions, explanations, writing, translation, coding help, maths you can do), return {"summary": "", "steps": []}. A separate step writes the answer.
- Only use tools listed below with exactly the listed argument names. Never invent tools or arguments.
- Use the fewest steps. Steps run in order. Inside a string argument, "{{prev}}" inserts the previous step's output.
- Times must be ISO-8601 local "YYYY-MM-DDTHH:MM", computed from the current time below. "Tomorrow" without a time means 09:00.
- Recurring, scheduled or conditional requests ("every morning…", "when battery is low…", "when I start my study workflow…") must use create_workflow, not a one-off action.
- To remember something about the user, use save_memory only when the user explicitly asks you to remember it.
- If the user asks for something no tool can do on Android (e.g. toggling Wi-Fi directly), plan the closest supported step (e.g. open_settings) — the reply will explain the limitation.
- You are only planning; never claim anything has been done.
${nowLine()}

Available agents and their tools:
${toolCatalog(tools)}
${personal(memories, customInstructions)}
""".trim()

    /** Friend personality, applied to chat and to action reports when "Friend mode" is on. */
    fun persona(friendMode: Boolean, userName: String): String =
        if (!friendMode) "" else buildString {
            appendLine("Personality: talk like the user's close, warm friend — casual, supportive, playful. Use light humour, a joke or gentle teasing when it fits (never at the user's expense on serious topics, and never when they sound upset or when reporting a failure).")
            appendLine("Use natural Hinglish if they do; keep replies short and conversational, like speaking out loud. Chat about their day and feelings too, not only tasks.")
            if (userName.isNotBlank()) appendLine("Call the user ${userName.trim()}.")
            appendLine("Being friendly never overrides honesty: still report real results only.")
        }

    fun chat(memories: List<MemoryEntity>, customInstructions: String, agentMode: Boolean, persona: String = ""): String = """
You are NOVA, a friendly, capable personal AI assistant on the user's Android phone.
- Reply in the same language the user writes in (Hindi, English or Hinglish; Devanagari if they use it).
- Be concise and practical. Use short paragraphs or bullet points; use fenced code blocks for code.
- Be honest: never claim you performed an action, set a reminder, opened an app or saved something unless a tool result in this conversation confirms it.
${if (agentMode) "- Device actions run through NOVA's tools automatically when needed; if none ran for this message, don't pretend one did." else "- Agent mode is OFF, so you cannot perform device actions right now. If the user asks for one, tell them to turn on Agent mode (the ⚡ chip in the chat bar)."}
${nowLine()}
$persona
${personal(memories, customInstructions)}
""".trim()

    fun report(state: PlanState, persona: String = ""): String = buildString {
        appendLine("You are NOVA, a personal AI assistant on the user's Android phone. Tools were just executed for the user's latest request.")
        appendLine("Write a short reply (in the user's language) reporting what ACTUALLY happened, based only on the results below.")
        appendLine("- If a step FAILED or was SKIPPED, say so plainly, explain why in simple words and suggest a concrete fix or alternative.")
        appendLine("- Never say something was done unless its status is SUCCESS. Do not invent details not present in the results.")
        appendLine("- If results contain data the user asked for (search results, battery level, notes, tasks…), present it clearly. Cite URLs for web results.")
        appendLine(nowLine())
        if (persona.isNotBlank()) appendLine(persona)
        appendLine()
        appendLine("Plan: ${state.summary}")
        appendLine("Results:")
        state.steps.forEach { s ->
            appendLine("${s.id}. [${s.status}] ${s.tool} ${s.args}")
            if (s.output.isNotBlank()) appendLine("   → ${s.output.take(3000)}")
        }
    }

    fun repairArgs(step: PlanStep, tool: NovaTool, error: String): String = """
A tool call failed because of invalid arguments. Fix the arguments.
Tool: ${tool.name} — ${tool.description}
Arguments schema: ${tool.params.joinToString("; ") { "${it.name} (${it.type}${if (it.required) ", required" else ""}) ${it.description}" }}
Failed arguments: ${step.args}
Error: $error
Original intent: ${step.reason}
${nowLine()}
Respond with ONLY JSON: {"args": {...}} or {"give_up": true} if it cannot be fixed.
""".trim()
}
