package com.nova.ai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.data.db.DocumentDao
import com.nova.ai.data.db.DocumentEntity
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.MemoryEntity
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.documents.DocumentService
import com.nova.ai.ui.components.EmptyState
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.Pill
import com.nova.ai.ui.components.RichMessageText
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.util.DateParsing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ───────────────────────────── Document library ─────────────────────────────

@HiltViewModel
class DocumentsViewModel @Inject constructor(
    private val dao: DocumentDao,
    private val service: DocumentService,
) : ViewModel() {
    val documents = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _importing = MutableStateFlow(false)
    val importing = _importing.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _summary = MutableStateFlow<String?>(null)
    val summary = _summary.asStateFlow()
    private val _progress = MutableStateFlow<String?>(null)
    val progress = _progress.asStateFlow()
    private var summaryJob: Job? = null

    fun import(uri: Uri) = viewModelScope.launch {
        _importing.value = true
        try {
            val doc = service.import(uri)
            _message.value = "Imported \"${doc.name}\" (${doc.charCount} characters${if (doc.truncated) ", stored partially" else ""})"
        } catch (e: Exception) {
            _message.value = "Import failed: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            _importing.value = false
        }
    }

    fun summarize(doc: DocumentEntity, instruction: String) {
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            _summary.value = ""
            val sb = StringBuilder()
            try {
                service.summarize(doc, instruction) { _progress.value = it }.collect { sb.append(it); _progress.value = null; _summary.value = sb.toString() }
            } catch (e: Exception) {
                _summary.value = "⚠ ${ErrorMessages.friendly(e)}"
            } finally {
                _progress.value = null
            }
        }
    }

    fun closeSummary() { summaryJob?.cancel(); _summary.value = null; _progress.value = null }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    fun consumeMessage() { _message.value = null }
}

@Composable
fun DocumentsScreen(onBack: () -> Unit, vm: DocumentsViewModel = hiltViewModel()) {
    val docs by vm.documents.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    var selected by remember { mutableStateOf<DocumentEntity?>(null) }
    var viewing by remember { mutableStateOf<DocumentEntity?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }

    NovaScaffold(title = "Document library", subtitle = "Text is extracted on-device", onBack = onBack, snackbar = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GlassCard(highlight = true) {
                    Text("Import a PDF, text file or image", style = MaterialTheme.typography.titleMedium)
                    Text("PDF text extraction and OCR (English + Hindi/Devanagari) run offline. Summaries and questions use your AI model and need internet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { picker.launch(arrayOf("application/pdf", "text/*", "application/json", "text/csv")) }, enabled = !importing) { Icon(Icons.Filled.UploadFile, null); Text(" File / PDF") }
                        OutlinedButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !importing) { Icon(Icons.Filled.DocumentScanner, null); Text(" Image (OCR)") }
                    }
                    if (importing) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) { CircularProgressIndicator(Modifier.padding(end = 8.dp)); Text("Extracting text…") }
                }
            }
            if (docs.isEmpty()) item { EmptyState(Icons.Filled.Description, "No documents", "Imported documents are searchable by NOVA (“what does my lease say about…”).") }
            items(docs, key = { it.id }) { d ->
                GlassCard(contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.titleSmall)
                            Text("${d.charCount} chars · ${DateParsing.format(d.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (d.truncated) Pill("partial", MaterialTheme.colorScheme.tertiary)
                        IconButton(onClick = { vm.delete(d.id) }) { Icon(Icons.Filled.Delete, "Delete document") }
                    }
                    Row {
                        TextButton(onClick = { selected = d; vm.summarize(d, "") }) { Icon(Icons.Filled.Summarize, null); Text(" Summarize") }
                        TextButton(onClick = { viewing = d }) { Text("View text") }
                    }
                }
            }
        }
    }

    if (summary != null && selected != null) {
        var instruction by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = vm::closeSummary,
            title = { Text(selected!!.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    progress?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    RichMessageText(summary.orEmpty().ifEmpty { "Working…" })
                    OutlinedTextField(instruction, { instruction = it }, label = { Text("Ask about this document") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { vm.summarize(selected!!, instruction) }, enabled = instruction.isNotBlank()) { Text("Ask") } },
            dismissButton = { TextButton(onClick = vm::closeSummary) { Text("Close") } },
        )
    }
    viewing?.let { d ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(d.name) },
            text = { SelectionContainer { Text(d.text.take(20_000), style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) } },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("Close") } },
        )
    }
}

// ───────────────────────────── Memory & personalisation ─────────────────────────────

@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val dao: MemoryDao,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {
    val memories = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun add(content: String, category: String) = viewModelScope.launch {
        dao.insert(MemoryEntity(content = content.trim(), category = category, createdAt = System.currentTimeMillis()))
    }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    fun clear() = viewModelScope.launch { dao.deleteAll() }
    fun setUseMemory(on: Boolean) = viewModelScope.launch { settingsRepo.update { it.copy(useMemory = on) } }
    fun setInstructions(text: String) = viewModelScope.launch { settingsRepo.update { it.copy(customInstructions = text) } }
}

@Composable
fun MemoryScreen(onBack: () -> Unit, vm: MemoryViewModel = hiltViewModel()) {
    val memories by vm.memories.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var newMemory by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("preference") }
    var instructions by remember(settings.customInstructions) { mutableStateOf(settings.customInstructions) }

    NovaScaffold(title = "Memory & instructions", onBack = onBack) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use memory in conversations", style = MaterialTheme.typography.titleSmall)
                            Text("Only things you add here, or explicitly approve in chat, are remembered. Memory is sent to your AI provider as context.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(settings.useMemory, { vm.setUseMemory(it) })
                    }
                }
            }
            item { SectionTitle("Custom instructions") }
            item {
                GlassCard {
                    OutlinedTextField(instructions, { instructions = it }, placeholder = { Text("e.g. Call me Arjun. Reply in Hinglish. Keep answers short.") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                    TextButton(onClick = { vm.setInstructions(instructions) }, enabled = instructions != settings.customInstructions) { Text("Save instructions") }
                }
            }
            item { SectionTitle("Remembered (${memories.size})") { if (memories.isNotEmpty()) TextButton(onClick = vm::clear) { Text("Forget all") } } }
            item {
                GlassCard {
                    OutlinedTextField(newMemory, { newMemory = it }, label = { Text("Something NOVA should remember") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("preference", "fact", "instruction").forEach { c -> FilterChip(category == c, { category = c }, { Text(c) }) }
                    }
                    Button(onClick = { vm.add(newMemory, category); newMemory = "" }, enabled = newMemory.isNotBlank()) { Text("Remember") }
                }
            }
            if (memories.isEmpty()) item { EmptyState(Icons.Filled.Psychology, "Nothing remembered", "Say “remember that I'm vegetarian” in chat — NOVA will ask before saving.") }
            items(memories, key = { it.id }) { m ->
                GlassCard(contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(m.category, MaterialTheme.colorScheme.primary)
                        Text(m.content, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { vm.delete(m.id) }) { Icon(Icons.Filled.Delete, "Forget") }
                    }
                }
            }
        }
    }
}
