package com.nova.ai.tools

import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.int
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.data.db.DocumentDao
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.NoteDao
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

class SearchKnowledgeTool @Inject constructor(
    private val notes: NoteDao,
    private val documents: DocumentDao,
    private val memories: MemoryDao,
) : NovaTool {
    override val name = "search_knowledge"
    override val title = "Search my knowledge"
    override val description = "Offline search across the user's notes, imported documents and remembered facts."
    override val category = ToolCategory.KNOWLEDGE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("query", "string", "Keywords to search for"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val q = args.reqStr("query")
        val out = StringBuilder()
        memories.search(q).forEach { out.appendLine("[memory] ${it.content}") }
        notes.search(q, 8).forEach { out.appendLine("[note] ${it.title}: ${snippet(it.content, q)}") }
        documents.search(q).forEach { out.appendLine("[document #${it.id}] ${it.name}: ${snippet(it.text, q)}") }
        return ToolResult.ok(out.toString().trim().ifEmpty { "Nothing in notes, documents or memory matches \"$q\"." })
    }

    private fun snippet(text: String, q: String): String {
        val i = text.indexOf(q, ignoreCase = true)
        if (i < 0) return text.take(240).replace('\n', ' ')
        val start = (i - 120).coerceAtLeast(0)
        return "…" + text.substring(start, (i + q.length + 160).coerceAtMost(text.length)).replace('\n', ' ') + "…"
    }
}

class ListDocumentsTool @Inject constructor(private val dao: DocumentDao) : NovaTool {
    override val name = "list_documents"
    override val title = "List documents"
    override val description = "List documents the user imported into NOVA's library (PDF, text, OCR'd images)."
    override val category = ToolCategory.KNOWLEDGE
    override val risk = RiskLevel.LOW
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val docs = dao.all()
        if (docs.isEmpty()) return ToolResult.ok("The document library is empty. Import files in NOVA → Documents.")
        return ToolResult.ok(docs.joinToString("\n") { "#${it.id} ${it.name} (${it.charCount} chars)" })
    }
}

class ReadDocumentTool @Inject constructor(private val dao: DocumentDao) : NovaTool {
    override val name = "read_document"
    override val title = "Read document"
    override val description = "Return the text of an imported document by id or name (long documents are returned in parts)."
    override val category = ToolCategory.KNOWLEDGE
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("id", "integer", "Document id", required = false),
        ToolParam("name", "string", "Part of the document name", required = false),
        ToolParam("part", "integer", "Which 8000-character part to read, starting at 1", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val doc = args.int("id")?.let { dao.get(it.toLong()) } ?: args.str("name")?.let { dao.findByName(it) }
            ?: return ToolResult.fail("Document not found. Use list_documents to see what's available.")
        val parts = (doc.text.length + PART - 1) / PART
        val part = (args.int("part") ?: 1).coerceIn(1, parts.coerceAtLeast(1))
        val text = doc.text.substring((part - 1) * PART, (part * PART).coerceAtMost(doc.text.length))
        return ToolResult.ok("${doc.name} — part $part of $parts:\n$text")
    }

    private companion object {
        const val PART = 8000
    }
}
