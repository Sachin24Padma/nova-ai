package com.nova.ai.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import com.nova.ai.data.db.DocumentDao
import com.nova.ai.data.db.DocumentEntity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Imports files chosen with the system file picker (Storage Access Framework — no broad
 * storage permission needed) and extracts text fully on-device:
 * PDFs via pdfbox-android, images via ML Kit OCR (Latin + Devanagari), text files directly.
 */
@Singleton
class DocumentService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DocumentDao,
    private val llm: LlmService,
) {
    suspend fun import(uri: Uri): DocumentEntity = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = displayName(uri)
        val mime = resolver.getType(uri) ?: guessMime(name)
        val text = when {
            mime == "application/pdf" || name.endsWith(".pdf", true) -> pdfText(uri)
            mime.startsWith("image/") -> ocr(uri)
            else -> plainText(uri)
        }.trim()
        if (text.isBlank()) throw IllegalStateException("No readable text found in \"$name\". Scanned PDFs need to be imported as images for OCR.")
        val stored = text.take(MAX_CHARS)
        val entity = DocumentEntity(
            name = name,
            mimeType = mime,
            text = stored,
            charCount = text.length,
            truncated = text.length > MAX_CHARS,
            createdAt = System.currentTimeMillis(),
        )
        entity.copy(id = dao.insert(entity))
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "document"

    private fun guessMime(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "json" -> "application/json"
        else -> "text/plain"
    }

    private fun plainText(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(MAX_TEXT_BYTES) }
            ?: throw IllegalStateException("Can't open the file.")
        val zeros = bytes.take(4000).count { it == 0.toByte() }
        if (zeros > 10) throw IllegalStateException("This looks like a binary file. Supported: PDF, images (OCR) and text-based files.")
        return String(bytes, Charsets.UTF_8)
    }

    private fun pdfText(uri: Uri): String {
        PDFBoxResourceLoader.init(context)
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Can't open the PDF.")
        return input.use { stream ->
            PDDocument.load(stream).use { doc -> PDFTextStripper().getText(doc) }
        }
    }

    private suspend fun ocr(uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        val latin = recognize(image, false)
        val devanagari = runCatching { recognize(image, true) }.getOrDefault("")
        // Devanagari model also reads Latin script; keep whichever recovered more text.
        return if (devanagari.length > latin.length) devanagari else latin
    }

    private suspend fun recognize(image: InputImage, devanagari: Boolean): String = suspendCancellableCoroutine { cont ->
        val recognizer = if (devanagari) {
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        } else {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }
        recognizer.process(image)
            .addOnSuccessListener { result ->
                recognizer.close()
                if (cont.isActive) cont.resume(result.text)
            }
            .addOnFailureListener { e ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(e)
            }
        cont.invokeOnCancellation { recognizer.close() }
    }

    /**
     * Streams a summary. Long documents are summarised chunk by chunk (map) and then
     * combined (reduce) so nothing is silently dropped; [onProgress] reports chunk progress.
     */
    fun summarize(doc: DocumentEntity, instruction: String, onProgress: (String) -> Unit): Flow<String> = flow {
        val ask = instruction.ifBlank { "Summarise this document: key points as bullets, then a 2-sentence overview." }
        val system = "You are NOVA's document assistant. Reply in the document's language unless asked otherwise. Base everything strictly on the provided text."
        if (doc.text.length <= CHUNK) {
            emitAll(llm.stream(LlmRequest(system, listOf(ChatMessage(Role.USER, "$ask\n\nDocument \"${doc.name}\":\n${doc.text}")))))
            return@flow
        }
        val chunks = doc.text.chunked(CHUNK).take(MAX_CHUNKS)
        val partials = chunks.mapIndexed { i, chunk ->
            onProgress("Reading part ${i + 1} of ${chunks.size}…")
            llm.complete(LlmRequest(system, listOf(ChatMessage(Role.USER, "Summarise part ${i + 1}/${chunks.size} of \"${doc.name}\" in concise bullets:\n$chunk")), temperature = 0.2))
        }
        onProgress("Combining…")
        val note = if (doc.text.length > CHUNK * MAX_CHUNKS || doc.truncated) "\n(Note: only the first ${CHUNK * MAX_CHUNKS} characters were analysed — mention this.)" else ""
        emitAll(llm.stream(LlmRequest(system, listOf(ChatMessage(Role.USER, "$ask\nBelow are summaries of consecutive parts of \"${doc.name}\".$note\n\n" + partials.joinToString("\n\n"))))))
    }

    private companion object {
        const val MAX_CHARS = 400_000
        const val MAX_TEXT_BYTES = 2_000_000
        const val CHUNK = 12_000
        const val MAX_CHUNKS = 10
    }
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (total < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - total))
        if (n < 0) break
        out.write(buffer, 0, n)
        total += n
    }
    return out.toByteArray()
}
