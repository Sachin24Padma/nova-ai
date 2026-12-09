package com.nova.ai.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolExecutor
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.agent.ToolResult
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.CustomToolDao
import com.nova.ai.data.db.CustomToolEntity
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.RiskBadge
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.navigation.Routes
import com.nova.ai.ui.theme.NovaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject

@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val registry: ToolRegistry,
    private val executor: ToolExecutor,
    private val settingsRepo: SettingsRepository,
    private val customDao: CustomToolDao,
    private val logs: ActivityLogRepository,
) : ViewModel() {
    val tools: List<NovaTool> = registry.builtIns()
    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val plugins = customDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _result = MutableStateFlow<ToolResult?>(null)
    val result = _result.asStateFlow()
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    fun setEnabled(name: String, enabled: Boolean) = viewModelScope.launch {
        settingsRepo.update { s -> s.copy(disabledTools = if (enabled) s.disabledTools - name else s.disabledTools + name) }
        logs.log(LogCategory.SECURITY, "Tool ${if (enabled) "enabled" else "disabled"}: $name")
    }

    /** Runs a tool directly from its own form — the user is the one approving it. */
    fun run(name: String, values: Map<String, String>) = viewModelScope.launch {
        _running.value = true
        _result.value = null
        val args = JsonObject(
            values.filterValues { it.isNotBlank() }.mapValues { (_, v) -> parseValue(v) },
        )
        _result.value = executor.execute(name, args, ExecContext(background = false, source = "tools hub"))
        _running.value = false
    }

    private fun parseValue(v: String): JsonElement {
        val t = v.trim()
        if (t.startsWith("{") || t.startsWith("[")) runCatching { return Json.parseToJsonElement(t) }
        t.toLongOrNull()?.let { return JsonPrimitive(it) }
        t.toDoubleOrNull()?.let { return JsonPrimitive(it) }
        if (t == "true" || t == "false") return JsonPrimitive(t.toBoolean())
        return JsonPrimitive(v)
    }

    fun clearResult() { _result.value = null }

    fun savePlugin(p: CustomToolEntity) = viewModelScope.launch {
        customDao.upsert(p)
        logs.log(LogCategory.SECURITY, "Custom plugin saved: ${p.name}", "${p.method} ${p.urlTemplate}")
    }

    fun deletePlugin(id: Long) = viewModelScope.launch { customDao.delete(id) }
}

@Composable
fun ToolsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit, vm: ToolsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val plugins by vm.plugins.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<NovaTool?>(null) }
    var addPlugin by remember { mutableStateOf(false) }
    val context = LocalContext.current

    NovaScaffold(title = "Tools hub", subtitle = "${vm.tools.size} built-in tools · ${plugins.size} plugin(s)", onBack = onBack) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GlassCard {
                    Text("Every tool here is real and runs on its own form below. The AI agent uses the same tools. Turn a tool off to block the agent from using it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row {
                        TextButton(onClick = { onNavigate(Routes.DOCUMENTS) }) { Text("Documents & OCR") }
                        TextButton(onClick = { onNavigate(Routes.NOTES) }) { Text("Notes") }
                        TextButton(onClick = { onNavigate(Routes.TASKS) }) { Text("Tasks") }
                    }
                }
            }
            ToolCategory.entries.filter { it != ToolCategory.PLUGIN }.forEach { category ->
                val inCat = vm.tools.filter { it.category == category }
                if (inCat.isNotEmpty()) {
                    item { SectionTitle(category.label) }
                    items(inCat, key = { it.name }) { tool ->
                        val enabled = tool.name !in settings.disabledTools
                        GlassCard(onClick = { open = tool }, contentPadding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(tool.title, style = MaterialTheme.typography.titleSmall)
                                        Spacer(Modifier.width(8.dp))
                                        RiskBadge(tool.risk)
                                    }
                                    Text(tool.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    val needs = requirementText(context, tool)
                                    if (needs != null) Text(needs, style = MaterialTheme.typography.labelSmall, color = NovaColors.Warning)
                                }
                                Switch(checked = enabled, onCheckedChange = { vm.setEnabled(tool.name, it) })
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle("Custom plugins") { TextButton(onClick = { addPlugin = true }) { Text("Add plugin") } }
            }
            if (plugins.isEmpty()) {
                item { Text("Connect any HTTP API as a tool the agent can call (each call needs your approval).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(plugins, key = { "p${it.id}" }) { p ->
                GlassCard(contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Extension, null)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text("${p.method} ${p.urlTemplate}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                        Switch(checked = p.enabled, onCheckedChange = { vm.savePlugin(p.copy(enabled = it)) })
                        IconButton(onClick = { vm.deletePlugin(p.id) }) { Icon(Icons.Filled.Delete, "Delete plugin") }
                    }
                }
            }
        }
    }

    open?.let { tool -> ToolRunnerDialog(tool, vm, onDismiss = { open = null; vm.clearResult() }) }
    if (addPlugin) PluginDialog(onSave = { vm.savePlugin(it); addPlugin = false }, onDismiss = { addPlugin = false })
}

private fun requirementText(context: Context, tool: NovaTool): String? {
    val reason = tool.unavailableReason(context)
    if (reason != null) return reason
    if (tool.permissions.isNotEmpty()) return "Needs: " + tool.permissions.joinToString { it.substringAfterLast('.').lowercase().replace('_', ' ') }
    if (tool.name == "web_search") return "Needs a Brave Search API key (Settings → AI Models)"
    return null
}

@Composable
private fun ToolRunnerDialog(tool: NovaTool, vm: ToolsViewModel, onDismiss: () -> Unit) {
    val values = remember(tool.name) { mutableStateMapOf<String, String>() }
    val result by vm.result.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tool.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tool.description, style = MaterialTheme.typography.bodySmall)
                if (tool.risk != RiskLevel.LOW) Text("Running it here counts as your approval.", style = MaterialTheme.typography.labelSmall, color = NovaColors.Warning)
                tool.params.forEach { p ->
                    OutlinedTextField(
                        value = values[p.name].orEmpty(),
                        onValueChange = { values[p.name] = it },
                        label = { Text(p.name + if (p.required) " *" else "") },
                        supportingText = { Text("${p.type}: ${p.description}") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = if (p.type == "string" && (p.name in setOf("text", "json", "body", "content", "prompt"))) 3 else 1,
                    )
                }
                if (running) CircularProgressIndicator()
                result?.let { r ->
                    Text(if (r.success) "✓ Success" else "✗ Failed", color = if (r.success) NovaColors.Success else NovaColors.Danger, style = MaterialTheme.typography.labelLarge)
                    SelectionContainer { Text(r.output, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) }
                }
            }
        },
        confirmButton = { Button(onClick = { vm.run(tool.name, values.toMap()) }, enabled = !running) { Text("Run") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PluginDialog(onSave: (CustomToolEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("https://") }
    var headers by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var params by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add HTTP plugin") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("What it does (the AI reads this)") })
                OutlinedTextField(method, { method = it.uppercase() }, label = { Text("Method (GET/POST/…)") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("URL — use {{param}} placeholders") })
                OutlinedTextField(params, { params = it }, label = { Text("Parameters (comma separated)") }, singleLine = true)
                OutlinedTextField(headers, { headers = it }, label = { Text("Headers, one per line (Name: value)") })
                OutlinedTextField(body, { body = it }, label = { Text("Body template (optional)") })
                Text("Headers are stored on this device. Avoid putting long-lived secrets in plugins you share.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && url.startsWith("http"),
                onClick = { onSave(CustomToolEntity(name = name.trim(), description = description.trim(), method = method.trim().ifBlank { "GET" }, urlTemplate = url.trim(), headersTemplate = headers, bodyTemplate = body, paramNames = params, createdAt = System.currentTimeMillis())) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
