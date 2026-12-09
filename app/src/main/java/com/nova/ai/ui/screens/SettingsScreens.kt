package com.nova.ai.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nova.ai.BuildConfig
import com.nova.ai.agent.AgentRole
import com.nova.ai.agent.ToolRegistry
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.ProviderId
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.ChatRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.ActivityLogEntity
import com.nova.ai.data.db.DocumentDao
import com.nova.ai.data.db.MemoryDao
import com.nova.ai.data.db.NoteDao
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.TaskDao
import com.nova.ai.data.db.WorkflowRunDao
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.data.settings.ThemeMode
import com.nova.ai.device.NovaAccessibilityService
import com.nova.ai.device.NovaNotificationListener
import com.nova.ai.security.SecureKeyStore
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.Pill
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.navigation.Routes
import com.nova.ai.ui.theme.NovaAccents
import com.nova.ai.ui.theme.NovaColors
import com.nova.ai.util.DateParsing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ───────────────────────────── Settings ─────────────────────────────

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val keys: SecureKeyStore,
    private val chat: ChatRepository,
    private val notes: NoteDao,
    private val tasks: TaskDao,
    private val reminders: ReminderDao,
    private val memory: MemoryDao,
    private val documents: DocumentDao,
    private val runs: WorkflowRunDao,
    private val logs: ActivityLogRepository,
    private val greeting: com.nova.ai.greeting.GreetingScheduler,
    val tts: com.nova.ai.voice.TtsController,
    private val diagnostics: com.nova.ai.diagnostics.Diagnostics,
) : ViewModel() {
    val report = MutableStateFlow<String?>(null)
    val checking = MutableStateFlow(false)
    fun runDiagnostics() = viewModelScope.launch {
        checking.value = true
        report.value = runCatching { diagnostics.run() }.getOrElse { "Diagnostics failed: ${it.message}" }
        checking.value = false
    }

    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(transform) }

    fun delete(what: String) = viewModelScope.launch {
        when (what) {
            "conversations" -> chat.deleteAll()
            "notes" -> notes.deleteAll()
            "tasks" -> { tasks.deleteAll(); reminders.deleteAll() }
            "memory" -> memory.deleteAll()
            "documents" -> documents.deleteAll()
            "logs" -> { logs.clear(); runs.deleteAll() }
            "keys" -> keys.clearAll()
            "everything" -> {
                chat.deleteAll(); notes.deleteAll(); tasks.deleteAll(); reminders.deleteAll()
                memory.deleteAll(); documents.deleteAll(); runs.deleteAll(); logs.clear(); keys.clearAll()
            }
        }
        if (what != "logs" && what != "everything") logs.log(LogCategory.SECURITY, "User deleted $what")
        _message.value = "Deleted $what"
    }

    fun notify(text: String) { _message.value = text }
    fun consumeMessage() { _message.value = null }

    fun updateGreeting(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        repo.update(transform)
        greeting.apply()
        if (repo.current().greetingEnabled && !greeting.exactAllowed()) {
            _message.value = "Greeting set. For exact timing allow 'Alarms & reminders' in Permissions."
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    NovaScaffold(title = "Settings", onBack = onBack, snackbar = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SectionTitle("AI") }
            item {
                GlassCard {
                    NavRow("AI models & API keys", "${s.provider.label} · ${s.modelFor(s.provider)}") { onNavigate(Routes.MODELS) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    NavRow("Memory & custom instructions", if (s.useMemory) "Memory on" else "Memory off") { onNavigate(Routes.MEMORY) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    NavRow("Agents", "${AgentRole.entries.size} specialised agents") { onNavigate(Routes.AGENTS) }
                }
            }
            item { SectionTitle("Assistant behaviour") }
            item {
                GlassCard {
                    ToggleRow("Agent mode", "Let NOVA plan and use tools. Off = plain chat.", s.agentMode) { on -> vm.update { it.copy(agentMode = on) } }
                    ToggleRow("Confirm every action", "Ask before running even safe (low-risk) tools.", s.confirmAllActions) { on -> vm.update { it.copy(confirmAllActions = on) } }
                    Text("Conversation memory: last ${s.historyWindow} messages", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    Slider(s.historyWindow.toFloat(), { v -> vm.update { it.copy(historyWindow = v.toInt()) } }, valueRange = 4f..60f, steps = 13)
                }
            }
            item { SectionTitle("Voice") }
            item {
                GlassCard {
                    ToggleRow("Speak replies in voice mode", null, s.autoSpeak) { on -> vm.update { it.copy(autoSpeak = on) } }
                    Text("Recognition language", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("en-IN" to "English (India)", "hi-IN" to "Hindi", "en-US" to "English (US)").forEach { (tag, label) ->
                            FilterChip(s.voiceLanguage == tag, { vm.update { it.copy(voiceLanguage = tag) } }, { Text(label) })
                        }
                    }
                    Text("Voice (speaker)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    var voices by remember { mutableStateOf(emptyList<com.nova.ai.voice.VoiceInfo>()) }
                    var showVoices by remember { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { voices = vm.tts.installedVoices(); showVoices = !showVoices }) { Text(if (showVoices) "Hide voices" else "Choose voice") }
                        OutlinedButton(onClick = { vm.tts.speak("Namaste! Main Nova hoon. Ye meri awaaz hai.") }) { Text("Test voice") }
                    }
                    Text(
                        if (s.ttsVoice.isBlank()) "Automatic: NOVA picks a female voice if your phone has one." else "Selected: ${s.ttsVoice}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (showVoices) {
                        if (voices.isEmpty()) {
                            Text("No voices found. Install or update “Speech Recognition & Synthesis by Google” and download Hindi / English (India) voice data in Android Settings → Text-to-speech.", style = MaterialTheme.typography.bodySmall)
                        }
                        FilterChip(s.ttsVoice.isBlank(), { vm.update { it.copy(ttsVoice = "") } }, { Text("Automatic (female)") })
                        voices.forEach { v ->
                            FilterChip(s.ttsVoice == v.name, { vm.update { it.copy(ttsVoice = v.name) }; vm.tts.speak("Namaste! Main Nova hoon.") }, { Text("${v.localeTag} · ${v.name.substringAfter("-x-", v.name)}${if (com.nova.ai.voice.VoicePicker.isLikelyFemale(v)) " ♀" else ""}") })
                        }
                    }
                    Text("Speed", style = MaterialTheme.typography.bodySmall)
                    Slider(s.ttsRate, { v -> vm.update { it.copy(ttsRate = v) } }, valueRange = 0.6f..1.5f)
                    Text("Pitch (higher = more feminine)", style = MaterialTheme.typography.bodySmall)
                    Slider(s.ttsPitch, { v -> vm.update { it.copy(ttsPitch = v) } }, valueRange = 0.8f..1.4f)
                    Text("Replies are spoken in Hindi automatically when written in Devanagari.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { SectionTitle("Friend mode & daily greeting") }
            item {
                var nameDraft by remember(s.userName) { mutableStateOf(s.userName) }
                var cityDraft by remember(s.city) { mutableStateOf(s.city) }
                var timeDraft by remember(s.greetingTime) { mutableStateOf(s.greetingTime) }
                GlassCard {
                    ToggleRow("Talk like a friend", "Warm, playful Hinglish with a bit of humour. Honesty and safety rules stay the same.", s.friendMode) { on -> vm.update { it.copy(friendMode = on) } }
                    OutlinedTextField(nameDraft, { v -> nameDraft = v; vm.update { it.copy(userName = v.trim()) } }, label = { Text("What should I call you?") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(cityDraft, { v -> cityDraft = v; vm.update { it.copy(city = v.trim()) } }, label = { Text("Your city (for weather)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Only the city name is sent to Open-Meteo (free, no key) when you ask for weather or hear the morning greeting.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    ToggleRow("Good-morning greeting", "Every day NOVA says good morning and reads the weather aloud, even with the screen locked.", s.greetingEnabled) { on -> vm.updateGreeting { it.copy(greetingEnabled = on) } }
                    OutlinedTextField(timeDraft, { v -> timeDraft = v; if (Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(v)) vm.updateGreeting { it.copy(greetingTime = v) } }, label = { Text("Time (24-hour, e.g. 07:00)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("It speaks through the phone speaker at your media volume. Set a city first, otherwise the weather is skipped.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { SectionTitle("Something not working? Run self-check") }
            item {
                val report by vm.report.collectAsStateWithLifecycle()
                val checking by vm.checking.collectAsStateWithLifecycle()
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                GlassCard {
                    Text("Tests your AI key, microphone, voice, permissions and shows the last crash. Nothing personal is included.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { vm.runDiagnostics() }, enabled = !checking) { Text(if (checking) "Checking…" else "Run self-check") }
                        report?.let { r -> OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(r)); vm.notify("Report copied — paste it to Claude") }) { Text("Copy report") } }
                    }
                    report?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
            item { SectionTitle("Appearance") }
            item {
                GlassCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemeMode.entries.forEach { m -> FilterChip(s.themeMode == m, { vm.update { it.copy(themeMode = m) } }, { Text(m.name.lowercase().replaceFirstChar { c -> c.uppercase() }) }) }
                    }
                    Text("Accent", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        NovaAccents.forEachIndexed { i, a ->
                            Box(
                                Modifier.size(if (s.accent == i) 40.dp else 32.dp).clip(CircleShape).background(a.gradient).clickable { vm.update { it.copy(accent = i, dynamicColor = false) } },
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ToggleRow("Use wallpaper colours (Material You)", null, s.dynamicColor) { on -> vm.update { it.copy(dynamicColor = on) } }
                    }
                }
            }
            item { SectionTitle("Privacy & security") }
            item {
                GlassCard {
                    NavRow("Permissions", "See and manage everything NOVA can access") { onNavigate(Routes.PERMISSIONS) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    NavRow("Activity log", "Every tool call, plan and automation run") { onNavigate(Routes.LOGS) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("Keep activity logs for ${s.logRetentionDays} days", style = MaterialTheme.typography.bodyMedium)
                    Slider(s.logRetentionDays.toFloat(), { v -> vm.update { it.copy(logRetentionDays = v.toInt()) } }, valueRange = 1f..90f)
                    Text(
                        "• API keys are encrypted with an Android Keystore key that never leaves this device.\n" +
                            "• Chats, notes, tasks and documents stay in app-private storage (encrypted at rest by Android file-based encryption). Backups are disabled.\n" +
                            "• Data is sent only to the AI provider/APIs you configure, and only when you use cloud features.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { SectionTitle("Delete data") }
            item {
                GlassCard {
                    listOf("conversations", "notes", "tasks", "memory", "documents", "logs", "keys").forEach { what ->
                        TextButton(onClick = { confirmDelete = what }) { Text("Delete ${if (what == "keys") "API keys" else what}") }
                    }
                    Button(onClick = { confirmDelete = "everything" }) { Text("Delete everything") }
                }
            }
            item {
                Text("NOVA AI ${BuildConfig.VERSION_NAME} · open source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
    confirmDelete?.let { what ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete $what?") },
            text = { Text("This permanently removes it from this device and can't be undone.") },
            confirmButton = { Button(onClick = { vm.delete(what); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NavRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, onChange)
    }
}

// ───────────────────────────── AI models & API configuration ─────────────────────────────

@HiltViewModel
class ModelsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val keys: SecureKeyStore,
    private val llm: LlmService,
) : ViewModel() {
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val keyVersion = keys.version
    private val _models = MutableStateFlow<Map<ProviderId, List<String>>>(emptyMap())
    val models = _models.asStateFlow()
    private val _status = MutableStateFlow<Pair<Boolean, String>?>(null)
    val status = _status.asStateFlow()
    private val _working = MutableStateFlow(false)
    val working = _working.asStateFlow()

    fun hasKey(id: ProviderId) = keys.has(id.keyName)
    fun maskedKey(id: ProviderId) = keys.masked(id.keyName)
    fun hasBrave() = keys.has(SecureKeyStore.BRAVE)

    fun saveKey(id: ProviderId, value: String) {
        _status.value = try {
            keys.put(id.keyName, value)
            if (keys.get(id.keyName) == value.trim()) true to "${id.label} key saved securely ✓" else false to "Key could not be stored. Try again."
        } catch (e: Exception) {
            false to "Couldn't save the key: ${e.message ?: e.javaClass.simpleName}"
        }
    }
    fun clearKey(id: ProviderId) { keys.remove(id.keyName); _status.value = true to "${id.label} key removed" }
    fun saveBrave(value: String) { keys.put(SecureKeyStore.BRAVE, value); _status.value = true to "Web search key saved" }
    fun clearBrave() { keys.remove(SecureKeyStore.BRAVE) }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(transform) }

    fun setModel(id: ProviderId, model: String) = update {
        when (id) {
            ProviderId.OPENAI -> it.copy(openAiModel = model)
            ProviderId.GEMINI -> it.copy(geminiModel = model)
            ProviderId.CUSTOM -> it.copy(customModel = model)
        }
    }

    fun fetchModels(id: ProviderId) = viewModelScope.launch {
        _working.value = true
        try {
            val list = llm.listModels(id)
            _models.value = _models.value + (id to list)
            _status.value = true to "Found ${list.size} model(s)"
        } catch (e: Exception) {
            _status.value = false to ErrorMessages.friendly(e)
        } finally {
            _working.value = false
        }
    }

    fun test(id: ProviderId) = viewModelScope.launch {
        _working.value = true
        try {
            val reply = llm.testConnection(id)
            _status.value = true to "Connected ✓ Model replied: “$reply”"
        } catch (e: Exception) {
            _status.value = false to ErrorMessages.friendly(e)
        } finally {
            _working.value = false
        }
    }
}

@Composable
fun ModelsScreen(onBack: () -> Unit, vm: ModelsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    @Suppress("UNUSED_VARIABLE") val keyVersion by vm.keyVersion.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(status) { status?.let { snackbar.showSnackbar(it.second) } }
    NovaScaffold(title = "AI models & API keys", onBack = onBack, snackbar = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).imePadding(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Active provider", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderId.entries.forEach { p -> FilterChip(s.provider == p, { vm.update { it.copy(provider = p) } }, { Text(p.label.substringBefore(" (")) }) }
                }
            }
            status?.let { (ok, text) ->
                item {
                    GlassCard(contentPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = if (ok) NovaColors.Success else NovaColors.Danger)
                            Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            items(ProviderId.entries.toList(), key = { it.name }) { p ->
                ProviderCard(p, s, vm, models[p].orEmpty(), working, active = s.provider == p)
            }
            item {
                GlassCard {
                    Text("Temperature: ${"%.1f".format(s.temperature)}", style = MaterialTheme.typography.titleSmall)
                    Text("Lower = focused and consistent, higher = creative.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(s.temperature, { v -> vm.update { it.copy(temperature = v) } }, valueRange = 0f..1.5f)
                }
            }
            item {
                var brave by remember { mutableStateOf("") }
                GlassCard {
                    Text("Web search (Brave Search API)", style = MaterialTheme.typography.titleSmall)
                    Text(if (vm.hasBrave()) "Key saved ✓" else "Optional. Free key at api.search.brave.com — enables the web_search tool.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(brave, { brave = it }, label = { Text("Brave API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Row {
                        TextButton(onClick = { vm.saveBrave(brave); brave = "" }, enabled = brave.isNotBlank()) { Text("Save") }
                        if (vm.hasBrave()) TextButton(onClick = vm::clearBrave) { Text("Remove") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(p: ProviderId, s: AppSettings, vm: ModelsViewModel, fetched: List<String>, working: Boolean, active: Boolean) {
    var key by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val model = s.modelFor(p)
    GlassCard(highlight = active) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (active) Pill("Active", NovaColors.Success)
        }
        val masked = vm.maskedKey(p)
        Text(
            when {
                masked != null -> "Key: $masked (encrypted)"
                p.keyRequired -> "No API key yet"
                else -> "API key optional for local servers"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            key, { key = it.filter { c -> !c.isWhitespace() } },
            label = { Text("${p.label.substringBefore(" (")} API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (key.isNotBlank()) { vm.saveKey(p, key); key = "" } }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { vm.saveKey(p, key); key = "" }, enabled = key.isNotBlank()) { Text("Save key") }
            if (vm.hasKey(p)) OutlinedButton(onClick = { vm.clearKey(p) }) { Text("Remove key") }
        }
        if (p != ProviderId.GEMINI) {
            OutlinedTextField(
                s.baseUrlFor(p),
                { v -> vm.update { if (p == ProviderId.OPENAI) it.copy(openAiBaseUrl = v) else it.copy(customBaseUrl = v) } },
                label = { Text("Base URL") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            if (p == ProviderId.CUSTOM) Text("Any OpenAI-compatible endpoint: OpenRouter, Groq, Together, Mistral, DeepSeek, LM Studio, Ollama… Use HTTPS (plain HTTP only works for localhost).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            OutlinedTextField(model, { vm.setModel(p, it) }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                fetched.take(80).forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { vm.setModel(p, m); menu = false }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { vm.fetchModels(p); menu = true }, enabled = !working) { Text("Fetch models") }
            Button(onClick = { vm.test(p) }, enabled = !working) { Text("Test") }
            if (!active) TextButton(onClick = { vm.update { it.copy(provider = p) } }) { Text("Use this") }
            if (working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

// ───────────────────────────── Permissions ─────────────────────────────

private data class PermissionItem(val title: String, val why: String, val granted: Boolean, val optional: Boolean, val action: () -> Unit, val actionLabel: String)

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val requester = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val permissionItems = remember(refresh) { buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(PermissionItem("Notifications", "Reminders, automation results and tap-to-open actions.", granted(Manifest.permission.POST_NOTIFICATIONS), false, { requester.launch(Manifest.permission.POST_NOTIFICATIONS) }, "Allow"))
        }
        add(PermissionItem("Microphone", "Voice input. Push-to-talk listens only while the mic button is active. Hands-free mode listens only while you turn it on, with a permanent notification showing the mic is live.", granted(Manifest.permission.RECORD_AUDIO), false, { requester.launch(Manifest.permission.RECORD_AUDIO) }, "Allow"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(AlarmManager::class.java)
            add(PermissionItem("Alarms & reminders (exact timing)", "Delivers reminders exactly on time. Without it Android may delay them by a few minutes.", am.canScheduleExactAlarms(), true, { open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }, "Open settings"))
        }
        add(PermissionItem("Contacts", "Optional. Lets NOVA find 'Mom' or 'Rahul' by name when you ask it to call or message them. Names are not uploaded.", granted(Manifest.permission.READ_CONTACTS), true, { requester.launch(Manifest.permission.READ_CONTACTS) }, "Allow"))
        add(PermissionItem("Phone calls", "Optional. Lets NOVA place a call directly after you confirm. Without it, the dialer opens with the number filled in.", granted(Manifest.permission.CALL_PHONE), true, { requester.launch(Manifest.permission.CALL_PHONE) }, "Allow"))
        add(PermissionItem("Send SMS", "Optional. Lets NOVA send a text after you confirm. Without it, your SMS app opens with the message filled in. Android does not tell NOVA whether it was delivered.", granted(Manifest.permission.SEND_SMS), true, { requester.launch(Manifest.permission.SEND_SMS) }, "Allow"))
        add(PermissionItem("Display over other apps", "Optional. Android only lets NOVA open apps for you while another app is on screen if this is allowed. Without it, NOVA posts a tap-to-open notification.", Settings.canDrawOverlays(context), true, { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }, "Open settings"))
        add(PermissionItem("Battery: don't restrict NOVA", "Needed so your phone doesn't stop hands-free listening and the morning greeting in the background. On OnePlus also set Battery → NOVA → Allow background activity.", context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName), true, { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, "Open settings"))
        add(PermissionItem("Notification access", "Optional. Lets NOVA read or clear notifications when you ask, and run notification-triggered automations. Content stays on the device unless you ask NOVA to summarise it.", NovaNotificationListener.isEnabled(context), true, { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, "Open settings"))
        add(PermissionItem("Accessibility service", "Optional. Only for system navigation you ask for (back, home, recents, lock, screenshot). NOVA cannot read your screen with it.", NovaAccessibilityService.isEnabled(context), true, { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, "Open settings"))
    } }

    NovaScaffold(title = "Permissions", subtitle = "Everything NOVA can access, and why", onBack = onBack) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(permissionItems, key = { it.title }) { item ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.granted) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = if (item.granted) NovaColors.Success else if (item.optional) MaterialTheme.colorScheme.onSurfaceVariant else NovaColors.Warning)
                        Text(item.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp).weight(1f))
                        Pill(if (item.granted) "Granted" else if (item.optional) "Optional" else "Needed", if (item.granted) NovaColors.Success else NovaColors.Warning)
                    }
                    Text(item.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                    TextButton(onClick = item.action) { Text(if (item.granted) "Manage" else item.actionLabel) }
                }
            }
            item {
                GlassCard {
                    Text("Not requested on purpose", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "NOVA does not ask for call logs, location, camera or all-files access, and never reads your SMS inbox. Contacts, calling and SMS are optional and used only when you ask. Files are opened only through the system file picker, one at a time, when you choose them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Text("Open NOVA's system app settings") }
                }
            }
        }
    }
}

// ───────────────────────────── Activity log ─────────────────────────────

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LogsViewModel @Inject constructor(private val repo: ActivityLogRepository) : ViewModel() {
    val filter = MutableStateFlow<LogCategory?>(null)
    val logs = filter.flatMapLatest { repo.observe(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun clear() = viewModelScope.launch { repo.clear() }
}

@Composable
fun LogsScreen(onBack: () -> Unit, vm: LogsViewModel = hiltViewModel()) {
    val logs by vm.logs.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    NovaScaffold(title = "Activity log", subtitle = "Everything NOVA did on your behalf", onBack = onBack, actions = { TextButton(onClick = vm::clear) { Text("Clear") } }) { padding ->
        Column(Modifier.padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(filter == null, { vm.filter.value = null }, { Text("All") })
                LogCategory.entries.take(4).forEach { c -> FilterChip(filter == c, { vm.filter.value = c }, { Text(c.label) }) }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LogCategory.entries.drop(4).forEach { c -> FilterChip(filter == c, { vm.filter.value = c }, { Text(c.label) }) }
            }
            LogList(logs)
        }
    }
}

@Composable
fun LogList(logs: List<ActivityLogEntity>) {
    var expanded by remember { mutableStateOf<Long?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (logs.isEmpty()) item { Text("Nothing logged yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(logs, key = { it.id }) { l ->
            GlassCard(onClick = { expanded = if (expanded == l.id) null else l.id }, contentPadding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (l.success) NovaColors.Success else NovaColors.Danger))
                    Text(l.title, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded == l.id) 5 else 1, overflow = TextOverflow.Ellipsis)
                    Text(l.category.lowercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(DateParsing.format(l.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (expanded == l.id && l.detail.isNotBlank()) Text(l.detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

// ───────────────────────────── Agents ─────────────────────────────

@HiltViewModel
class AgentsViewModel @Inject constructor(registry: ToolRegistry, logs: ActivityLogRepository) : ViewModel() {
    val toolsByAgent = AgentRole.entries.associateWith { role -> registry.builtIns().filter { AgentRole.defaultFor(it) == role }.map { it.title } }
    val activity = logs.observeAgentActivity().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@Composable
fun AgentsScreen(onBack: () -> Unit, vm: AgentsViewModel = hiltViewModel()) {
    val activity by vm.activity.collectAsStateWithLifecycle()
    var showActivity by remember { mutableStateOf(false) }
    NovaScaffold(title = "Agents", subtitle = "Specialists coordinated by the orchestrator", onBack = onBack, actions = {
        TextButton(onClick = { showActivity = !showActivity }) { Icon(Icons.Filled.History, null); Text(if (showActivity) " Agents" else " Activity") }
    }) { padding ->
        if (showActivity) {
            Box(Modifier.padding(padding)) { LogList(activity) }
        } else {
            LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    GlassCard(highlight = true) {
                        Text("How it works", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "1. The planner reads your request and writes a step-by-step plan.\n2. Each step is assigned to a specialist agent; an agent can only use tools in its own scope.\n3. Steps that change things wait for your approval.\n4. Tools run, results are checked, invalid arguments are repaired once, and the report is based only on real results.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                items(AgentRole.entries.toList(), key = { it.id }) { role ->
                    GlassCard {
                        Text(role.label, style = MaterialTheme.typography.titleMedium)
                        Text(role.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Scope: " + role.categories.joinToString { it.label }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                        val tools = vm.toolsByAgent[role].orEmpty()
                        if (tools.isNotEmpty()) Text("Primary tools: " + tools.joinToString(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
