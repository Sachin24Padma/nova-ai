package com.nova.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.automation.StepCondition
import com.nova.ai.automation.TriggerType
import com.nova.ai.automation.WorkflowDraft
import com.nova.ai.automation.WorkflowRepository
import com.nova.ai.automation.WorkflowStep
import com.nova.ai.automation.WorkflowTemplates
import com.nova.ai.automation.WorkflowTrigger
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.theme.NovaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/** Editable step: args kept as raw JSON text so any tool's arguments can be edited. */
data class EditableStep(val tool: String, val argsText: String, val conditionType: String?, val conditionValue: String, val stopOnFailure: Boolean)

@HiltViewModel
class WorkflowEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: WorkflowRepository,
    registry: ToolRegistry,
) : ViewModel() {
    val workflowId: Long = savedStateHandle.get<Long>("workflowId") ?: 0L
    private val template: Int = savedStateHandle.get<Int>("template") ?: -1

    /** Sensitive tools are excluded: automations can't use them. */
    val tools = registry.builtIns().filter { it.risk != RiskLevel.HIGH }.map { it.name to it.title }

    val name = MutableStateFlow("")
    val description = MutableStateFlow("")
    val trigger = MutableStateFlow(WorkflowTrigger())
    val steps = MutableStateFlow<List<EditableStep>>(emptyList())
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _saved = MutableStateFlow(false)
    val saved = _saved.asStateFlow()

    private val pretty = Json { prettyPrint = false }

    init {
        viewModelScope.launch {
            val draft = when {
                workflowId > 0 -> repository.draftOf(workflowId)
                template >= 0 -> WorkflowTemplates.all.getOrNull(template)
                else -> null
            }
            draft?.let { load(it) }
        }
    }

    private fun load(d: WorkflowDraft) {
        name.value = d.name
        description.value = d.description
        trigger.value = d.trigger
        steps.value = d.steps.map { EditableStep(it.tool, it.args.toString(), it.condition?.type, it.condition?.value.orEmpty(), it.stopOnFailure) }
    }

    fun addStep(tool: String) { steps.value = steps.value + EditableStep(tool, "{}", null, "", false) }
    fun updateStep(i: Int, s: EditableStep) { steps.value = steps.value.toMutableList().also { it[i] = s } }
    fun removeStep(i: Int) { steps.value = steps.value.toMutableList().also { it.removeAt(i) } }
    fun move(i: Int, delta: Int) {
        val j = i + delta
        if (j !in steps.value.indices) return
        steps.value = steps.value.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
    }

    fun save() = viewModelScope.launch {
        _error.value = null
        val parsed = steps.value.mapIndexed { i, s ->
            val args = runCatching { pretty.parseToJsonElement(s.argsText.ifBlank { "{}" }) as JsonObject }.getOrElse {
                _error.value = "Step ${i + 1}: arguments must be a JSON object, e.g. {\"title\": \"Hi\"}"
                return@launch
            }
            WorkflowStep(s.tool, args, s.conditionType?.let { StepCondition(it, s.conditionValue) }, s.stopOnFailure)
        }
        try {
            repository.save(WorkflowDraft(name.value, description.value, trigger.value, parsed), existingId = workflowId)
            _saved.value = true
        } catch (e: Exception) {
            _error.value = e.message
        }
    }
}

@Composable
fun WorkflowEditorScreen(onBack: () -> Unit, vm: WorkflowEditorViewModel = hiltViewModel()) {
    val name by vm.name.collectAsStateWithLifecycle()
    val description by vm.description.collectAsStateWithLifecycle()
    val trigger by vm.trigger.collectAsStateWithLifecycle()
    val steps by vm.steps.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    if (saved) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
    }
    var addMenu by remember { mutableStateOf(false) }

    NovaScaffold(title = if (vm.workflowId > 0) "Edit automation" else "New automation", onBack = onBack, actions = {
        TextButton(onClick = { vm.save() }) { Text("Save") }
    }) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 80.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(name, { vm.name.value = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { vm.description.value = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
            }
            item { SectionTitle("Trigger") }
            item {
                GlassCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        TriggerType.all.take(3).forEach { t -> FilterChip(trigger.type == t, { vm.trigger.value = trigger.copy(type = t) }, { Text(t.replace('_', ' ')) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TriggerType.all.drop(3).forEach { t -> FilterChip(trigger.type == t, { vm.trigger.value = trigger.copy(type = t) }, { Text(t.replace('_', ' ')) }) }
                    }
                    when (trigger.type) {
                        TriggerType.DAILY -> {
                            OutlinedTextField(trigger.time ?: "08:00", { vm.trigger.value = trigger.copy(time = it) }, label = { Text("Time (HH:mm, 24h)") }, singleLine = true)
                            Text("Days (none selected = every day)", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                WorkflowTrigger.DAY_NAMES.forEachIndexed { i, d ->
                                    val day = i + 1
                                    val selected = trigger.days?.contains(day) == true
                                    FilterChip(selected, {
                                        val cur = trigger.days.orEmpty()
                                        vm.trigger.value = trigger.copy(days = if (selected) cur - day else cur + day)
                                    }, { Text(d.take(2)) })
                                }
                            }
                        }
                        TriggerType.INTERVAL -> OutlinedTextField((trigger.intervalMinutes ?: 60).toString(), { vm.trigger.value = trigger.copy(intervalMinutes = it.toIntOrNull()) }, label = { Text("Every N minutes (min 15)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        TriggerType.BATTERY_LOW -> OutlinedTextField((trigger.batteryBelow ?: 20).toString(), { vm.trigger.value = trigger.copy(batteryBelow = it.toIntOrNull()) }, label = { Text("Battery below %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        TriggerType.NOTIFICATION -> {
                            OutlinedTextField(trigger.notificationApp.orEmpty(), { vm.trigger.value = trigger.copy(notificationApp = it.ifBlank { null }) }, label = { Text("From app (optional)") }, singleLine = true)
                            OutlinedTextField(trigger.notificationKeyword.orEmpty(), { vm.trigger.value = trigger.copy(notificationKeyword = it.ifBlank { null }) }, label = { Text("Contains keyword (optional)") }, singleLine = true)
                            Text("Requires Notification access (Permissions screen).", style = MaterialTheme.typography.labelSmall, color = NovaColors.Warning)
                        }
                        else -> Text("Run it from the Automations screen, or say “run ${name.ifBlank { "my workflow" }}” to NOVA.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(trigger.describe(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item {
                SectionTitle("Steps") {
                    Box {
                        TextButton(onClick = { addMenu = true }) { Icon(Icons.Filled.Add, null); Text("Add step") }
                        DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                            vm.tools.forEach { (toolName, title) ->
                                DropdownMenuItem(text = { Text("$title ($toolName)") }, onClick = { vm.addStep(toolName); addMenu = false })
                            }
                        }
                    }
                }
            }
            itemsIndexed(steps) { i, s ->
                StepEditor(i, s, onChange = { vm.updateStep(i, it) }, onDelete = { vm.removeStep(i) }, onUp = { vm.move(i, -1) }, onDown = { vm.move(i, 1) })
            }
            item {
                Text("Use {{prev}} to insert the previous step's output, {{date}} / {{time}} for now. Sensitive tools aren't available in automations.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, color = NovaColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                Button(onClick = { vm.save() }, modifier = Modifier.padding(top = 12.dp).fillMaxWidth()) { Text("Save automation") }
            }
        }
    }
}

@Composable
private fun StepEditor(index: Int, step: EditableStep, onChange: (EditableStep) -> Unit, onDelete: () -> Unit, onUp: () -> Unit, onDown: () -> Unit) {
    var condMenu by remember { mutableStateOf(false) }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}. ${step.tool}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onUp) { Icon(Icons.Filled.ArrowUpward, "Move up") }
            IconButton(onClick = onDown) { Icon(Icons.Filled.ArrowDownward, "Move down") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete step") }
        }
        OutlinedTextField(step.argsText, { onChange(step.copy(argsText = it)) }, label = { Text("Arguments (JSON)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                OutlinedButton(onClick = { condMenu = true }) { Text(step.conditionType?.let { "If: $it" } ?: "Always run") }
                DropdownMenu(expanded = condMenu, onDismissRequest = { condMenu = false }) {
                    DropdownMenuItem(text = { Text("Always run") }, onClick = { onChange(step.copy(conditionType = null)); condMenu = false })
                    StepCondition.TYPES.forEach { t ->
                        DropdownMenuItem(text = { Text(StepCondition(t, "…").describe()) }, onClick = { onChange(step.copy(conditionType = t)); condMenu = false })
                    }
                }
            }
        }
        if (step.conditionType != null && step.conditionType !in setOf("prev_success", "prev_failed", "charging", "not_charging")) {
            OutlinedTextField(step.conditionValue, { onChange(step.copy(conditionValue = it)) }, label = { Text("Condition value (text, %, HH:mm or days 1-7)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(step.stopOnFailure, { onChange(step.copy(stopOnFailure = it)) })
            Text("Stop the workflow if this step fails", style = MaterialTheme.typography.bodySmall)
        }
    }
}
