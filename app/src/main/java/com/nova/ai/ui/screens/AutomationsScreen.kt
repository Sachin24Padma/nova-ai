package com.nova.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.automation.WorkflowBuilder
import com.nova.ai.automation.WorkflowCodec
import com.nova.ai.automation.WorkflowDraft
import com.nova.ai.automation.WorkflowEngine
import com.nova.ai.automation.WorkflowRepository
import com.nova.ai.automation.WorkflowTemplates
import com.nova.ai.data.db.WorkflowRunDao
import com.nova.ai.ui.components.EmptyState
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.Pill
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.theme.NovaColors
import com.nova.ai.util.DateParsing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutomationsViewModel @Inject constructor(
    private val repository: WorkflowRepository,
    private val engine: WorkflowEngine,
    private val builder: WorkflowBuilder,
    runDao: WorkflowRunDao,
) : ViewModel() {
    val workflows = repository.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val runs = runDao.observeRecent(100).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _building = MutableStateFlow(false)
    val building = _building.asStateFlow()
    private val _draft = MutableStateFlow<WorkflowDraft?>(null)
    val draft = _draft.asStateFlow()
    private val _running = MutableStateFlow<Long?>(null)
    val running = _running.asStateFlow()

    fun setEnabled(id: Long, enabled: Boolean) = viewModelScope.launch { repository.setEnabled(id, enabled) }
    fun delete(id: Long) = viewModelScope.launch { repository.delete(id) }

    /** Manual trigger, run in the foreground so app launches and screens are allowed. */
    fun runNow(id: Long) = viewModelScope.launch {
        _running.value = id
        val run = engine.run(id, "manual", background = false)
        _running.value = null
        _message.value = run?.let { "${it.workflowName}: ${it.status}" } ?: "Already running"
    }

    fun build(description: String) = viewModelScope.launch {
        _building.value = true
        try {
            _draft.value = builder.build(description)
        } catch (e: Exception) {
            _message.value = ErrorMessages.friendly(e)
        } finally {
            _building.value = false
        }
    }

    fun saveDraft(enabled: Boolean, onSaved: (Long) -> Unit = {}) = viewModelScope.launch {
        val d = _draft.value ?: return@launch
        try {
            val id = repository.save(d, enabled = enabled)
            _draft.value = null
            _message.value = "Saved \"${d.name}\""
            onSaved(id)
        } catch (e: Exception) {
            _message.value = e.message
        }
    }

    fun discardDraft() { _draft.value = null }
    fun consumeMessage() { _message.value = null }
}

@Composable
fun AutomationsScreen(onBack: () -> Unit, onEdit: (Long, Int) -> Unit, vm: AutomationsViewModel = hiltViewModel()) {
    val workflows by vm.workflows.collectAsStateWithLifecycle()
    val runs by vm.runs.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val building by vm.building.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var describe by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

    NovaScaffold(title = "Automations", onBack = onBack, snackbar = snackbar, actions = {
        TextButton(onClick = { onEdit(0L, -1) }) { Text("New") }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Workflows") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Run history") })
            }
            if (tab == 0) {
                LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        GlassCard(highlight = true) {
                            Text("Describe an automation", style = MaterialTheme.typography.titleMedium)
                            Text("e.g. “Every weekday at 7:30 remind me to pack my lunch” — you'll review it before it's saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(describe, { describe = it }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { vm.build(describe) }, enabled = describe.isNotBlank() && !building) {
                                if (building) CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.AutoAwesome, null)
                                Text("  Build with AI")
                            }
                        }
                    }
                    item { SectionTitle("Your automations") }
                    if (workflows.isEmpty()) item { EmptyState(Icons.Filled.AutoMode, "No automations yet", "Start from a template below or describe one above.") }
                    items(workflows, key = { it.id }) { wf ->
                        val trigger = WorkflowCodec.trigger(wf.triggerJson)
                        val steps = WorkflowCodec.steps(wf.stepsJson)
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(wf.name, style = MaterialTheme.typography.titleMedium)
                                    Text(trigger.describe(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Switch(checked = wf.enabled, onCheckedChange = { vm.setEnabled(wf.id, it) })
                            }
                            Text(steps.joinToString(" → ") { it.tool }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            wf.lastRunAt?.let { Text("Last run ${DateParsing.format(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Row {
                                TextButton(onClick = { vm.runNow(wf.id) }, enabled = running == null) {
                                    if (running == wf.id) CircularProgressIndicator(Modifier.width(16.dp).height(16.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.PlayArrow, null)
                                    Text(" Run now")
                                }
                                TextButton(onClick = { onEdit(wf.id, -1) }) { Icon(Icons.Filled.Edit, null); Text(" Edit") }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { vm.delete(wf.id) }) { Icon(Icons.Filled.Delete, "Delete") }
                            }
                        }
                    }
                    item { SectionTitle("Templates (work offline)") }
                    items(WorkflowTemplates.all.size) { i ->
                        val t = WorkflowTemplates.all[i]
                        GlassCard(onClick = { onEdit(0L, i) }) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium)
                            Text(t.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(t.trigger.describe(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (runs.isEmpty()) item { EmptyState(Icons.Filled.AutoMode, "No runs yet", "Every automation run is recorded here with its step-by-step log.") }
                    items(runs, key = { it.id }) { r ->
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(r.workflowName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Pill(r.status, when (r.status) { "SUCCESS" -> NovaColors.Success; "PARTIAL", "RUNNING" -> NovaColors.Warning; else -> NovaColors.Danger })
                            }
                            Text("${DateParsing.format(r.startedAt)} · ${r.trigger}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (r.log.isNotBlank()) Text(r.log, style = MaterialTheme.typography.bodySmall, maxLines = 12, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    draft?.let { d ->
        AlertDialog(
            onDismissRequest = vm::discardDraft,
            title = { Text("Review automation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    if (d.description.isNotBlank()) Text(d.description, style = MaterialTheme.typography.bodySmall)
                    Text("Trigger: ${d.trigger.describe()}", color = MaterialTheme.colorScheme.primary)
                    d.steps.forEachIndexed { i, s ->
                        Text("${i + 1}. ${s.tool} ${s.args}" + (s.condition?.let { "\n    only if ${it.describe()}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Nothing runs until you save. Sensitive tools are rejected automatically.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { Button(onClick = { vm.saveDraft(true) }) { Text("Save & activate") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.saveDraft(false) { id -> onEdit(id, -1) } }) { Text("Edit first") }
                    TextButton(onClick = vm::discardDraft) { Text("Discard") }
                }
            },
        )
    }
}
