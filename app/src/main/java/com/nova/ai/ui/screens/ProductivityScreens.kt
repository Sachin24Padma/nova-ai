package com.nova.ai.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.ai.ChatMessage
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import com.nova.ai.data.db.NoteDao
import com.nova.ai.data.db.NoteEntity
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.TaskDao
import com.nova.ai.data.db.TaskEntity
import com.nova.ai.productivity.ReminderScheduler
import com.nova.ai.ui.components.EmptyState
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.Pill
import com.nova.ai.ui.components.RichMessageText
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.theme.NovaColors
import com.nova.ai.util.DateParsing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ───────────────────────────── Notes & bookmarks ─────────────────────────────

@HiltViewModel
class NotesViewModel @Inject constructor(private val dao: NoteDao) : ViewModel() {
    val query = MutableStateFlow("")
    val notes = combine(dao.observeAll(), query) { all, q ->
        if (q.isBlank()) all else all.filter { it.title.contains(q, true) || it.content.contains(q, true) || it.tags.contains(q, true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(note: NoteEntity) = viewModelScope.launch { dao.upsert(note.copy(updatedAt = System.currentTimeMillis())) }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
}

@Composable
fun NotesScreen(onBack: () -> Unit, vm: NotesViewModel = hiltViewModel()) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<NoteEntity?>(null) }
    NovaScaffold(title = "Notes & bookmarks", subtitle = "Stored offline on this device", onBack = onBack, actions = {
        IconButton(onClick = { val now = System.currentTimeMillis(); editing = NoteEntity(title = "", content = "", createdAt = now, updatedAt = now) }) { Icon(Icons.Filled.Add, "New note") }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(query, { vm.query.value = it }, leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Search notes, tags, bookmarks") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(query.equals("bookmark", true), { vm.query.value = if (query.equals("bookmark", true)) "" else "bookmark" }, { Text("Bookmarks") })
            }
            if (notes.isEmpty()) EmptyState(Icons.Filled.EditNote, "No notes", "Tap + or ask NOVA: “Save a note…”. Tag a note 'bookmark' to keep links.")
            LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notes, key = { it.id }) { n ->
                    GlassCard(onClick = { editing = n }, contentPadding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(end = 6.dp))
                            Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (n.tags.isNotBlank()) Pill(n.tags, MaterialTheme.colorScheme.primary)
                        }
                        Text(n.content, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    editing?.let { note ->
        var title by remember(note.id) { mutableStateOf(note.title) }
        var content by remember(note.id) { mutableStateOf(note.content) }
        var tags by remember(note.id) { mutableStateOf(note.tags) }
        var pinned by remember(note.id) { mutableStateOf(note.pinned) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (note.id == 0L) "New note" else "Edit note") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(content, { content = it }, label = { Text("Content") }, minLines = 5)
                    OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pinned, { pinned = it }); Text("Pin to top") }
                }
            },
            confirmButton = { Button(onClick = { vm.save(note.copy(title = title, content = content, tags = tags, pinned = pinned)); editing = null }, enabled = title.isNotBlank() || content.isNotBlank()) { Text("Save") } },
            dismissButton = {
                Row {
                    if (note.id != 0L) TextButton(onClick = { vm.delete(note.id); editing = null }) { Text("Delete", color = NovaColors.Danger) }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            },
        )
    }
}

// ───────────────────────────── Tasks & reminders ─────────────────────────────

@HiltViewModel
class TasksViewModel @Inject constructor(
    private val dao: TaskDao,
    reminderDao: ReminderDao,
    private val reminders: ReminderScheduler,
    private val llm: LlmService,
) : ViewModel() {
    val tasks = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pendingReminders = reminderDao.observePending().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _advice = MutableStateFlow<String?>(null)
    val advice = _advice.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun add(title: String, priority: Int, due: String) = viewModelScope.launch {
        val dueAt = due.takeIf { it.isNotBlank() }?.let { DateParsing.parseLocal(it) }
        if (due.isNotBlank() && dueAt == null) { _message.value = "Due date must look like 2026-12-31 18:00"; return@launch }
        dao.upsert(TaskEntity(title = title.trim(), priority = priority, dueAt = dueAt, createdAt = System.currentTimeMillis()))
    }

    fun toggle(t: TaskEntity) = viewModelScope.launch { dao.setDone(t.id, !t.done, if (!t.done) System.currentTimeMillis() else null) }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }

    fun addReminder(text: String, at: String) = viewModelScope.launch {
        val time = DateParsing.parseLocal(at)
        when {
            time == null -> _message.value = "Time must look like 2026-12-31 18:00"
            time <= System.currentTimeMillis() -> _message.value = "That time is in the past"
            else -> {
                reminders.create(text.trim(), time)
                _message.value = "Reminder set for ${DateParsing.format(time)}" + if (!reminders.exactAlarmsAllowed()) " (may be a few minutes late — allow exact alarms in Permissions)" else ""
            }
        }
    }

    fun cancelReminder(id: Long) = viewModelScope.launch { reminders.cancel(id) }

    /** AI task prioritisation: suggests an order with reasons; never changes tasks by itself. */
    fun prioritize() = viewModelScope.launch {
        val open = tasks.value.filter { !it.done }
        if (open.isEmpty()) { _advice.value = "No open tasks to prioritise."; return@launch }
        _advice.value = "Thinking…"
        _advice.value = try {
            llm.complete(
                LlmRequest(
                    system = "You are a productivity coach. Order the user's open tasks by what to do first (urgency, importance, due date, effort). Give a numbered list with a one-line reason each, then one sentence of advice. Be concise.",
                    messages = listOf(ChatMessage(Role.USER, "Now: ${DateParsing.format(System.currentTimeMillis())}\n" + open.joinToString("\n") { "#${it.id} ${it.title} (priority ${it.priority}${it.dueAt?.let { d -> ", due ${DateParsing.format(d)}" } ?: ""})" })),
                    temperature = 0.3,
                ),
            )
        } catch (e: Exception) {
            "⚠ ${ErrorMessages.friendly(e)}"
        }
    }

    fun clearAdvice() { _advice.value = null }
    fun consumeMessage() { _message.value = null }
}

private val PRIORITIES = listOf("Low", "Normal", "High", "Urgent")

@Composable
fun TasksScreen(onBack: () -> Unit, vm: TasksViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val reminders by vm.pendingReminders.collectAsStateWithLifecycle()
    val advice by vm.advice.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    var title by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(1) }
    var due by remember { mutableStateOf("") }
    var reminderDialog by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    NovaScaffold(title = "Tasks & reminders", subtitle = "Works offline", onBack = onBack, snackbar = snackbar, actions = {
        TextButton(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            reminderDialog = true
        }) { Text("+ Reminder") }
    }) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GlassCard {
                    OutlinedTextField(title, { title = it }, label = { Text("New task") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PRIORITIES.forEachIndexed { i, p -> FilterChip(priority == i, { priority = i }, { Text(p) }) }
                    }
                    OutlinedTextField(due, { due = it }, label = { Text("Due (optional) e.g. 2026-12-31 18:00") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row {
                        Button(onClick = { vm.add(title, priority, due); title = ""; due = "" }, enabled = title.isNotBlank()) { Icon(Icons.Filled.Add, null); Text(" Add task") }
                        TextButton(onClick = vm::prioritize) { Icon(Icons.Filled.AutoAwesome, null); Text(" AI prioritise") }
                    }
                }
            }
            advice?.let { a ->
                item {
                    GlassCard(highlight = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Suggested order", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::clearAdvice) { Text("Hide") }
                        }
                        RichMessageText(a)
                    }
                }
            }
            if (reminders.isNotEmpty()) {
                item { SectionTitle("Upcoming reminders") }
                items(reminders, key = { "r${it.id}" }) { r ->
                    GlassCard(contentPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.text, style = MaterialTheme.typography.bodyLarge)
                                Text(DateParsing.format(r.triggerAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { vm.cancelReminder(r.id) }) { Icon(Icons.Filled.Delete, "Cancel reminder") }
                        }
                    }
                }
            }
            item { SectionTitle("Tasks") }
            if (tasks.isEmpty()) item { EmptyState(Icons.Filled.TaskAlt, "No tasks", "Add one above or tell NOVA “add a task to…”.") }
            items(tasks, key = { it.id }) { t ->
                GlassCard(contentPadding = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t.done, { vm.toggle(t) })
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (t.done) TextDecoration.LineThrough else null)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill(PRIORITIES.getOrElse(t.priority) { "Normal" }, when (t.priority) { 3 -> NovaColors.Danger; 2 -> NovaColors.Warning; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                                t.dueAt?.let { Text("Due ${DateParsing.format(it)}", style = MaterialTheme.typography.labelSmall, color = if (!t.done && it < System.currentTimeMillis()) NovaColors.Danger else MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                        IconButton(onClick = { vm.delete(t.id) }) { Icon(Icons.Filled.Delete, "Delete task") }
                    }
                }
            }
        }
    }
    if (reminderDialog) {
        var text by remember { mutableStateOf("") }
        var at by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reminderDialog = false },
            title = { Text("New reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, label = { Text("Remind me to…") })
                    OutlinedTextField(at, { at = it }, label = { Text("When: YYYY-MM-DD HH:MM") }, singleLine = true)
                }
            },
            confirmButton = { Button(onClick = { vm.addReminder(text, at); reminderDialog = false }, enabled = text.isNotBlank() && at.isNotBlank()) { Text("Set") } },
            dismissButton = { TextButton(onClick = { reminderDialog = false }) { Text("Cancel") } },
        )
    }
}
