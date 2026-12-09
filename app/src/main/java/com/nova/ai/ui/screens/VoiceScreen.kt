package com.nova.ai.ui.screens

import android.Manifest
import androidx.compose.material3.TextButton
import android.provider.Settings
import android.net.Uri
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.ai.ai.Role
import com.nova.ai.ui.components.NovaOrb
import com.nova.ai.ui.components.NovaScaffold
import com.nova.ai.ui.components.RichMessageText
import com.nova.ai.ui.theme.LocalNovaAccent
import com.nova.ai.ui.theme.NovaColors
import com.nova.ai.voice.HandsFree
import com.nova.ai.voice.HandsFreeState
import com.nova.ai.voice.SpeechController
import com.nova.ai.voice.VoiceCommands

@Composable
fun VoiceScreen(onBack: () -> Unit, onNavigate: (String) -> Unit, vm: ChatViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val accent = LocalNovaAccent.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val speaking by vm.tts.speaking.collectAsStateWithLifecycle()

    val handsFree by HandsFree.state.collectAsStateWithLifecycle()
    var listening by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableFloatStateOf(0f) }
    vm.speakReplies = settings.autoSpeak

    val speech = remember {
        SpeechController(
            context,
            onPartial = { transcript = it },
            onFinal = { text ->
                transcript = text
                val route = VoiceCommands.match(text)
                if (route != null) onNavigate(route) else vm.send(text)
            },
            onError = { hint = it },
            onListening = { listening = it; if (!it) level = 0f },
            onLevel = { level = it },
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            speech.destroy()
            vm.tts.stop()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speech.start(settings.voiceLanguage) else hint = "Microphone permission is required for voice. NOVA only listens while the mic button is active."
    }

    val handsFreePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) HandsFree.start(context) else hint = "Microphone permission is required for hands-free mode."
    }

    fun toggleMic() {
        hint = null
        when {
            listening -> speech.stop()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                vm.tts.stop()
                transcript = ""
                speech.start(settings.voiceLanguage)
            }
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val lastAssistant = messages.lastOrNull { it.role == Role.ASSISTANT && it.plan == null }?.text
    val pendingPlan = messages.lastOrNull()?.plan

    NovaScaffold(title = "Voice assistant", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "en-US" to "English (US)").forEach { (tag, label) ->
                    FilterChip(selected = settings.voiceLanguage == tag, onClick = { setVoiceLanguage(vm, tag) }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Hands-free “Nova” mode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        when (handsFree) {
                            HandsFreeState.OFF -> "Off. Turn on to wake me by saying “Nova”, even from other apps."
                            HandsFreeState.STANDBY -> "Standby — say “Nova” to wake me. A notification shows the mic is on."
                            HandsFreeState.AWAKE -> "Awake — say “sleep” to rest, “stop listening” to turn off."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = handsFree != HandsFreeState.OFF,
                    onCheckedChange = { on ->
                        if (!on) HandsFree.stop(context)
                        else if (HandsFree.hasMic(context)) HandsFree.start(context)
                        else handsFreePermission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                )
            }
            if (!Settings.canDrawOverlays(context)) {
                Text(
                    "Dusre apps ke upar se apps kholne ke liye “Display over other apps” allow karna zaroori hai. Iske bina NOVA sirf notification bhejta hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NovaColors.Warning,
                )
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Allow app opening") }
            }
            Spacer(Modifier.height(24.dp))
            NovaOrb(size = 220.dp, active = listening || busy || speaking, level = level)
            Spacer(Modifier.height(12.dp))
            if (listening) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(NovaColors.Danger))
                    Text("  Microphone on — listening", color = NovaColors.Danger, style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text(
                    when {
                        busy -> status ?: "Thinking…"
                        speaking -> "Speaking…"
                        else -> "Tap the mic and speak. Try “Open settings” or “Remind me at 6 pm to study”."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (transcript.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("“$transcript”", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            (hint ?: error)?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = NovaColors.Warning, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(16.dp))
            if (pendingPlan != null && messages.lastOrNull() != null) {
                PlanCard(pendingPlan, busy, onApprove = { vm.approve(messages.last().id) }, onReject = { vm.reject(messages.last().id) })
                Spacer(Modifier.height(12.dp))
            }
            val reply = streaming ?: lastAssistant
            if (reply != null) {
                Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
                    RichMessageText(reply)
                }
            }
            Spacer(Modifier.height(24.dp))
            IconButton(
                onClick = ::toggleMic,
                modifier = Modifier.size(84.dp).clip(CircleShape).background(if (listening) Color(0x33F87171) else Color.Transparent).background(accent.gradient, CircleShape, alpha = if (listening) 0.4f else 1f),
            ) {
                Icon(if (listening) Icons.Filled.Stop else Icons.Filled.Mic, if (listening) "Stop listening" else "Start listening", tint = Color(0xFF0B0B14), modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speak replies aloud", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                Switch(checked = settings.autoSpeak, onCheckedChange = { on -> setAutoSpeak(vm, on) })
            }
            Text(
                "Push-to-talk only: NOVA never listens in the background. Wake-word detection isn't included (see Known limitations).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

private fun setVoiceLanguage(vm: ChatViewModel, tag: String) = vm.updateSettings { it.copy(voiceLanguage = tag) }
private fun setAutoSpeak(vm: ChatViewModel, on: Boolean) = vm.updateSettings { it.copy(autoSpeak = on) }
