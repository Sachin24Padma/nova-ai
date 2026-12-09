package com.nova.ai.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.nova.ai.data.ChatRepository
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.TaskDao
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.security.SecureKeyStore
import com.nova.ai.ui.components.GlassCard
import com.nova.ai.ui.components.GradientIcon
import com.nova.ai.ui.components.NovaOrb
import com.nova.ai.ui.components.RichMessageText
import com.nova.ai.ui.components.SectionTitle
import com.nova.ai.ui.components.StatusDot
import com.nova.ai.ui.navigation.Routes
import com.nova.ai.util.DateParsing
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    settingsRepo: SettingsRepository,
    keys: SecureKeyStore,
    taskDao: TaskDao,
    reminderDao: ReminderDao,
    chat: ChatRepository,
    private val llm: LlmService,
) : ViewModel() {

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val configured = combine(settingsRepo.settings, keys.version) { s, _ ->
        !s.provider.keyRequired || keys.has(s.provider.keyName)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val online = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        fun current() = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        trySend(current())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(current()) }
        }
        cm.registerDefaultNetworkCallback(callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val openTasks = taskDao.observeAll().map { list -> list.filter { !it.done } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reminders = reminderDao.observePending().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentChats = chat.observeConversations("").map { it.take(3) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _briefing = MutableStateFlow<String?>(null)
    val briefing = _briefing.asStateFlow()
    private var briefingJob: Job? = null

    /** Daily planner summary generated from local tasks and reminders (needs internet for the AI). */
    fun generateBriefing() {
        if (briefingJob?.isActive == true) return
        briefingJob = viewModelScope.launch {
            val tasks = openTasks.value.take(30).joinToString("\n") { t -> "- ${t.title} (priority ${t.priority}${t.dueAt?.let { ", due ${DateParsing.format(it)}" } ?: ""})" }
            val rem = reminders.value.take(10).joinToString("\n") { "- ${DateParsing.format(it.triggerAt)}: ${it.text}" }
            _briefing.value = ""
            try {
                val sb = StringBuilder()
                llm.stream(
                    LlmRequest(
                        system = "You are NOVA. Create a short, motivating daily plan for today from the user's tasks and reminders: top 3 priorities, a suggested time-blocked schedule, and one tip. Under 150 words. Use the user's language (default English).",
                        messages = listOf(ChatMessage(Role.USER, "Today is ${LocalDate.now()}.\nOpen tasks:\n${tasks.ifBlank { "(none)" }}\nReminders:\n${rem.ifBlank { "(none)" }}")),
                    ),
                ).collect { sb.append(it); _briefing.value = sb.toString() }
            } catch (e: Exception) {
                _briefing.value = "⚠ ${ErrorMessages.friendly(e)}"
            }
        }
    }
}

private data class QuickAction(val label: String, val icon: ImageVector, val route: String)

@Composable
fun HomeScreen(onNavigate: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val configured by vm.configured.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val tasks by vm.openTasks.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val chats by vm.recentChats.collectAsStateWithLifecycle()
    val briefing by vm.briefing.collectAsStateWithLifecycle()

    val actions = listOf(
        QuickAction("Chat", Icons.AutoMirrored.Filled.Chat, Routes.chat()),
        QuickAction("Voice", Icons.Filled.Mic, Routes.VOICE),
        QuickAction("Automations", Icons.Filled.AutoMode, Routes.AUTOMATIONS),
        QuickAction("Tools", Icons.Filled.Build, Routes.TOOLS),
        QuickAction("Tasks", Icons.Filled.TaskAlt, Routes.TASKS),
        QuickAction("Notes", Icons.Filled.EditNote, Routes.NOTES),
        QuickAction("Documents", Icons.Filled.Description, Routes.DOCUMENTS),
        QuickAction("Memory", Icons.Filled.Psychology, Routes.MEMORY),
        QuickAction("Agents", Icons.Filled.Groups, Routes.AGENTS),
        QuickAction("Activity log", Icons.Filled.History, Routes.LOGS),
        QuickAction("Permissions", Icons.Filled.Security, Routes.PERMISSIONS),
        QuickAction("AI models", Icons.Filled.Memory, Routes.MODELS),
    )
    val hour = LocalTime.now().hour
    val greeting = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val todayEnd = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val dueToday = tasks.filter { it.dueAt != null && it.dueAt < todayEnd }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 100.dp),
        modifier = Modifier.statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("NOVA AI", style = MaterialTheme.typography.displaySmall)
                }
                IconButton(onClick = { onNavigate(Routes.SETTINGS) }) { Icon(Icons.Filled.Settings, "Settings") }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            GlassCard(highlight = true, onClick = { onNavigate(Routes.chat()) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NovaOrb(size = 72.dp)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text("Ask me anything", style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(configured && online)
                            Text(
                                when {
                                    !configured -> "Add an API key to enable cloud AI"
                                    !online -> "Offline — local tools & notes still work"
                                    else -> "${settings.provider.label} · ${settings.modelFor(settings.provider)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (!configured) {
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { onNavigate(Routes.MODELS) }) { Text("Set up AI model") }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            GlassCard {
                Text("Today", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${tasks.size} open task(s) · ${dueToday.size} due today · ${reminders.size} upcoming reminder(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                tasks.take(3).forEach { Text("• ${it.title}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                reminders.firstOrNull()?.let { Text("⏰ ${DateParsing.format(it.triggerAt)} — ${it.text}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                briefing?.let {
                    Spacer(Modifier.height(10.dp))
                    RichMessageText(it.ifEmpty { "Planning your day…" })
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::generateBriefing, enabled = configured && online) { Text("Plan my day") }
                    OutlinedButton(onClick = { onNavigate(Routes.TASKS) }) { Text("Open tasks") }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Quick actions") }
        items(actions) { a ->
            GlassCard(onClick = { onNavigate(a.route) }, contentPadding = 14.dp) {
                GradientIcon(a.icon, size = 40.dp, iconSize = 20.dp)
                Spacer(Modifier.height(10.dp))
                Text(a.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (chats.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Recent conversations") }
            items(chats, span = { GridItemSpan(maxLineSpan) }) { c ->
                GlassCard(onClick = { onNavigate(Routes.chat(c.id)) }, contentPadding = 14.dp) {
                    Text(c.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateParsing.format(c.updatedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(8.dp)) }
    }
}
