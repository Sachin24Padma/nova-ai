package com.nova.ai.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.ai.agent.AgentRole
import com.nova.ai.agent.PlanState
import com.nova.ai.agent.PlanStatus
import com.nova.ai.agent.StepStatus
import com.nova.ai.ai.Role
import com.nova.ai.ui.components.NovaOrb
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.RichMessageText
import com.nova.ai.ui.components.RiskBadge
import com.nova.ai.ui.theme.LocalNovaAccent
import com.nova.ai.ui.theme.NovaColors
import com.nova.ai.util.LanguageDetector
import com.nova.ai.voice.SpeechController

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenModels: () -> Unit,
    vm: ChatViewModel = hiltViewModel(),
) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val needsSetup by vm.needsSetup.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val prompts by vm.savedPrompts.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var input by rememberSaveable { mutableStateOf(vm.prefill.orEmpty()) }
    var showPrompts by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val speech = remember {
        SpeechController(
            context,
            onPartial = { input = it },
            onFinal = { input = it },
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            onListening = { listening = it },
            onLevel = {},
        )
    }
    DisposableEffect(Unit) { onDispose { speech.destroy() } }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speech.start(settings.voiceLanguage) else Toast.makeText(context, "Microphone permission denied", Toast.LENGTH_SHORT).show()
    }

    val itemCount = messages.size + (if (streaming != null) 1 else 0) + (if (status != null) 1 else 0)
    LaunchedEffect(itemCount, streaming?.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    NovaScaffold(
        title = "NOVA",
        subtitle = "${settings.provider.label} · ${settings.modelFor(settings.provider)}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { vm.newChat(); input = "" }) { Icon(Icons.Filled.Add, "New chat") }
            IconButton(onClick = onOpenHistory) { Icon(Icons.Filled.History, "Chat history") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty() && streaming == null) {
                    item { ChatWelcome(onSuggestion = { vm.send(it) }) }
                }
                items(messages, key = { it.id }) { m ->
                    when {
                        m.plan != null -> PlanCard(m.plan, busy, onApprove = { vm.approve(m.id) }, onReject = { vm.reject(m.id) })
                        m.role == Role.USER -> UserBubble(m.text)
                        else -> AssistantBubble(m.text, onSpeak = { vm.tts.speak(m.text) }, onCopy = { copy(context, m.text) })
                    }
                }
                streaming?.let { text -> item(key = "streaming") { AssistantBubble(text.ifEmpty { "…" } + " ▍", onSpeak = null, onCopy = null) } }
                status?.let { s -> item(key = "status") { ThinkingRow(s) } }
            }

            AnimatedVisibility(error != null) {
                Surface(color = NovaColors.Danger.copy(alpha = 0.12f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Error, null, tint = NovaColors.Danger)
                        Text(error.orEmpty(), Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        if (needsSetup) TextButton(onClick = onOpenModels) { Text("Set up") }
                        IconButton(onClick = vm::dismissError) { Icon(Icons.Filled.Close, "Dismiss") }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.agentMode,
                    onClick = { vm.setAgentMode(!settings.agentMode) },
                    label = { Text(if (settings.agentMode) "Agent mode" else "Chat only") },
                    leadingIcon = { Icon(Icons.Filled.Bolt, null, Modifier.size(16.dp)) },
                )
                FilterChip(selected = false, onClick = { showPrompts = true }, label = { Text("Saved prompts") }, leadingIcon = { Icon(Icons.Filled.Bookmark, null, Modifier.size(16.dp)) })
            }

            ChatInput(
                value = input,
                onValueChange = { input = it },
                busy = busy,
                listening = listening,
                onSend = { vm.send(input); input = "" },
                onStop = vm::stop,
                onMic = {
                    if (listening) {
                        speech.stop()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        speech.start(if (LanguageDetector.isDevanagari(input)) "hi-IN" else settings.voiceLanguage)
                    } else {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
            )
        }
    }

    if (showPrompts) {
        SavedPromptsDialog(
            prompts = prompts.map { Triple(it.id, it.title, it.prompt) },
            currentInput = input,
            onUse = { input = it; showPrompts = false },
            onSave = { title -> vm.savePrompt(title, input) },
            onDelete = { vm.deletePrompt(it) },
            onDismiss = { showPrompts = false },
        )
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("NOVA", text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun ChatWelcome(onSuggestion: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        NovaOrb(size = 120.dp)
        Text("How can I help?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
        Text("Ask anything, or tell me to do something on your phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(16.dp))
        listOf(
            "What's my battery level?",
            "Remind me tomorrow at 7am to call Mom",
            "Every morning at 8, remind me about my daily tasks",
            "मेरे लिए आज का प्लान बनाओ",
            "Turn on the flashlight",
        ).forEach { s ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).combinedClickableCompat { onSuggestion(s) },
            ) { Text(s, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier = this.combinedClickable(onClick = onClick)

@Composable
private fun UserBubble(text: String) {
    val accent = LocalNovaAccent.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                .background(accent.gradient)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) { Text(text, color = Color(0xFF0B0B14), style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun AssistantBubble(text: String, onSpeak: (() -> Unit)?, onCopy: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.widthIn(max = 360.dp),
        ) { Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { RichMessageText(text) } }
        if (onSpeak != null || onCopy != null) {
            Row {
                if (onSpeak != null) IconButton(onClick = onSpeak, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Filled.VolumeUp, "Read aloud", Modifier.size(18.dp)) }
                if (onCopy != null) TextButton(onClick = onCopy) { Text("Copy", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun ThinkingRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        NovaOrb(size = 28.dp, active = true)
        Text(text, Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PlanCard(plan: PlanState, busy: Boolean, onApprove: () -> Unit, onReject: () -> Unit) {
    val accent = LocalNovaAccent.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.gradient),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bolt, null, tint = accent.primary)
                Text("Execution plan", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 6.dp).weight(1f))
                Text(
                    when (plan.status) {
                        PlanStatus.AWAITING_APPROVAL -> "Waiting for you"
                        PlanStatus.RUNNING -> "Running"
                        PlanStatus.COMPLETED -> "Finished"
                        PlanStatus.REJECTED -> "Cancelled"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(plan.summary, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            plan.steps.forEach { step ->
                Row(verticalAlignment = Alignment.Top) {
                    StepIcon(step.status)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(step.toolTitle.ifBlank { step.tool }, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(8.dp))
                            RiskBadge(step.risk)
                        }
                        val agent = AgentRole.byId(step.agent)?.label
                        Text(
                            listOfNotNull(agent, step.reason.takeIf { it.isNotBlank() }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (step.args.isNotEmpty()) {
                            Text(step.args.entries.joinToString { "${it.key}: ${it.value}" }, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (step.output.isNotBlank()) {
                            Text(step.output, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis, color = if (step.status == StepStatus.FAILED) NovaColors.Danger else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            if (plan.status == PlanStatus.AWAITING_APPROVAL) {
                Text("Review these actions. Nothing runs until you approve.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onApprove, enabled = !busy) { Icon(Icons.Filled.Check, null); Text("Approve & run", Modifier.padding(start = 6.dp)) }
                    OutlinedButton(onClick = onReject, enabled = !busy) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun StepIcon(status: StepStatus) {
    val (icon, tint) = when (status) {
        StepStatus.PENDING -> Icons.Filled.HourglassTop to MaterialTheme.colorScheme.onSurfaceVariant
        StepStatus.RUNNING -> null to MaterialTheme.colorScheme.primary
        StepStatus.SUCCESS -> Icons.Filled.CheckCircle to NovaColors.Success
        StepStatus.FAILED -> Icons.Filled.Cancel to NovaColors.Danger
        StepStatus.SKIPPED -> Icons.Filled.RemoveCircleOutline to NovaColors.Warning
    }
    if (icon == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(icon, status.name, tint = tint, modifier = Modifier.size(20.dp))
}

@Composable
private fun ChatInput(
    value: String,
    onValueChange: (String) -> Unit,
    busy: Boolean,
    listening: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMic: () -> Unit,
) {
    val accent = LocalNovaAccent.current
    val micScale by animateFloatAsState(if (listening) 1.15f else 1f, label = "mic")
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text(if (listening) "Listening…" else "Message NOVA") },
            shape = RoundedCornerShape(24.dp),
            maxLines = 6,
        )
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = onMic,
            modifier = Modifier.size(48.dp * micScale).clip(CircleShape).background(if (listening) NovaColors.Danger.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh),
        ) { Icon(Icons.Filled.Mic, if (listening) "Stop listening" else "Voice input", tint = if (listening) NovaColors.Danger else MaterialTheme.colorScheme.onSurface) }
        Spacer(Modifier.width(8.dp))
        if (busy) {
            IconButton(onClick = onStop, modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) { Icon(Icons.Filled.Stop, "Stop") }
        } else {
            IconButton(
                onClick = onSend,
                enabled = value.isNotBlank(),
                modifier = Modifier.size(48.dp).clip(CircleShape).background(accent.gradient),
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color(0xFF0B0B14)) }
        }
    }
}

@Composable
private fun SavedPromptsDialog(
    prompts: List<Triple<Long, String, String>>,
    currentInput: String,
    onUse: (String) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Saved prompts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (prompts.isEmpty()) Text("No saved prompts yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                prompts.forEach { (id, t, p) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onUse(p) }, modifier = Modifier.weight(1f)) { Text(t, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
                        IconButton(onClick = { onDelete(id) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                }
                if (currentInput.isNotBlank()) {
                    HorizontalDivider()
                    OutlinedTextField(title, { title = it }, label = { Text("Title for current message") }, singleLine = true)
                    Button(onClick = { onSave(title); title = "" }) { Text("Save current message") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
