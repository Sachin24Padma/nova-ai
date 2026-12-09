package com.nova.ai.voice

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nova.ai.MainActivity
import com.nova.ai.R
import com.nova.ai.agent.AgentOrchestrator
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.PlanState
import com.nova.ai.agent.PlanStatus
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.Role
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.ChatRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.device.IntentLauncher
import com.nova.ai.device.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Public switch for hands-free mode. Always started from a visible screen (Android requires it). */
object HandsFree {
    private val _state = MutableStateFlow(HandsFreeState.OFF)
    val state: StateFlow<HandsFreeState> = _state.asStateFlow()
    internal fun set(s: HandsFreeState) { _state.value = s }

    fun hasMic(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(context: Context): Boolean {
        if (!hasMic(context)) return false
        ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java).setAction(ListenService.ACTION_START))
        return true
    }

    fun stop(context: Context) {
        context.startService(Intent(context, ListenService::class.java).setAction(ListenService.ACTION_STOP))
    }
}

enum class HandsFreeState { OFF, STANDBY, AWAKE }

/**
 * Hands-free "Hey Nova" mode. A visible foreground service with a persistent "microphone on"
 * notification. STANDBY only reacts to the wake word; AWAKE keeps listening for commands until
 * you say "sleep" (back to standby) or "stop listening" (fully off). Sensitive actions are
 * read out and need a spoken yes before they run.
 */
@AndroidEntryPoint
class ListenService : Service() {

    @Inject lateinit var orchestrator: AgentOrchestrator
    @Inject lateinit var chat: ChatRepository
    @Inject lateinit var tts: TtsController
    @Inject lateinit var settingsRepo: SettingsRepository
    @Inject lateinit var llm: LlmService
    @Inject lateinit var logs: ActivityLogRepository
    @Inject lateinit var launcher: IntentLauncher

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null
    private var speech: SpeechController? = null
    private var heard: CompletableDeferred<String?>? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var awake = false
    private var pendingPlan: Pair<Long, PlanState>? = null
    private var unclearCount = 0
    private var offlineFails = 0
    private var restarts = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (!HandsFree.hasMic(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive == true) return START_NOT_STICKY
        startForegroundCompat(notification("Standby — say “Nova” to wake me"))
        HandsFree.set(HandsFreeState.STANDBY)
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nova:handsfree").apply { acquire(8 * 60 * 60 * 1000L) }
        speech = SpeechController(
            this,
            onPartial = {},
            onFinal = { heard?.complete(it) },
            onError = { heard?.complete(null) },
            onListening = {},
            onLevel = {},
        )
        loop = scope.launch { runLoop() }
        scope.launch { logs.log(LogCategory.SECURITY, "Hands-free microphone turned ON") }
        return START_NOT_STICKY
    }

    private suspend fun runLoop() {
        var silent = 0
        while (scope.isActive) {
            val text = listenOnce()
            if (text == null) {
                silent++
                // Offline pack missing / recogniser stuck: after a few empty rounds use the online recogniser and rebuild it.
                if (!awake && silent % 4 == 0) offlineFails++
                if (silent % 8 == 0) rebuildRecognizer()
                delay(if (silent < 6) 500L else 3000L)
                continue
            }
            silent = 0
            offlineFails = 0
            try {
                handle(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = ErrorMessages.friendly(e)
                logs.log(LogCategory.ERROR, "Hands-free error", msg, false)
                speak(msg)
            }
        }
    }

    private suspend fun listenOnce(): String? {
        val d = CompletableDeferred<String?>()
        heard = d
        val s = settingsRepo.current()
        speech?.start(s.voiceLanguage, preferOffline = !awake && offlineFails < 2)
        val text = withTimeoutOrNull(20_000) { d.await() }
        if (text == null) speech?.cancel()
        heard = null
        return text?.takeIf { it.isNotBlank() }
    }

    private fun rebuildRecognizer() {
        restarts++
        speech?.destroy()
        speech = SpeechController(
            this,
            onPartial = {},
            onFinal = { heard?.complete(it) },
            onError = { heard?.complete(null) },
            onListening = {},
            onLevel = {},
        )
    }

    private suspend fun speak(text: String) {
        updateNotification(if (awake) "Speaking…" else "Standby — say “Nova” to wake me")
        tts.speakAndWait(text)
        updateNotification(if (awake) "Awake — listening. Say “sleep” to rest" else "Standby — say “Nova” to wake me")
    }

    private suspend fun handle(raw: String) {
        val text = raw.trim()
        if (VoicePhrases.isOff(text) && (awake || VoicePhrases.containsWake(text))) {
            speak("Theek hai, microphone band kar raha hoon. Bye!")
            shutdown()
            return
        }
        if (!awake) {
            if (!VoicePhrases.containsWake(text)) return
            awake = true
            HandsFree.set(HandsFreeState.AWAKE)
            logs.log(LogCategory.AGENT, "Woken by voice", "Hands-free mode: awake")
            val rest = VoicePhrases.stripWake(text)
            if (rest.isBlank()) {
                speak("Haan boliye, main sun raha hoon.")
                return
            }
            command(rest)
            return
        }
        if (VoicePhrases.isSleep(text)) {
            awake = false
            pendingPlan = null
            HandsFree.set(HandsFreeState.STANDBY)
            speak("Theek hai, so raha hoon. Jab zarurat ho bas Nova bolna.")
            return
        }
        pendingPlan?.let { (id, state) ->
            when (VoicePhrases.confirmation(text)) {
                true -> { pendingPlan = null; unclearCount = 0; runPlan(id, state); return }
                false -> {
                    pendingPlan = null; unclearCount = 0
                    val rejected = state.copy(status = PlanStatus.REJECTED)
                    chat.updatePlan(id, rejected.summary, rejected.encode())
                    logs.log(LogCategory.SECURITY, "Plan rejected by voice", state.summary)
                    speak("Theek hai, maine kuch nahi kiya.")
                    return
                }
                null -> {
                    if (++unclearCount >= 2) {
                        pendingPlan = null; unclearCount = 0
                        speak("Samajh nahi aaya, isliye maine kuch nahi kiya.")
                    } else {
                        speak("Sirf haan ya nahi bolo — kar doon?")
                    }
                    return
                }
            }
        }
        command(VoicePhrases.stripWake(text).ifBlank { text })
    }

    private suspend fun command(text: String) {
        // Spoken navigation ("open settings") opens the screen if Android allows it from the background.
        VoiceCommands.match(text)?.let { route ->
            val intent = Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            val r = launcher.launch(intent, "open the $route screen", ExecContext(background = true, source = "voice assistant", attended = true))
            speak(if (r.success) "Ho gaya." else r.output)
            return
        }
        val cid = chat.voiceConversation()
        chat.addMessage(cid, Role.USER, text)
        val s = settingsRepo.current()
        val history = chat.history(cid, s.historyWindow)
        if (!s.agentMode) {
            answer(cid, orchestrator.chatRequest(history))
            return
        }
        val plan = orchestrator.plan(history)
        if (plan == null || plan.steps.isEmpty()) {
            answer(cid, orchestrator.chatRequest(history))
            return
        }
        val state = orchestrator.prepare(plan)
        val messageId = chat.addMessage(cid, Role.ASSISTANT, state.summary, ChatRepository.KIND_PLAN, state.encode())
        if (state.requiresApproval) {
            pendingPlan = messageId to state
            unclearCount = 0
            logs.log(LogCategory.SECURITY, "Approval requested by voice", state.summary)
            speak("${state.summary}. Kar doon? Haan ya nahi bolo.")
        } else {
            runPlan(messageId, state)
        }
    }

    private suspend fun runPlan(messageId: Long, state: PlanState) {
        logs.log(LogCategory.SECURITY, "Plan approved by voice", state.summary)
        val message = chat.getMessage(messageId) ?: return
        val final = orchestrator.execute(state, ExecContext(background = true, source = "voice assistant", attended = true)) { st ->
            chat.updatePlan(messageId, st.summary, st.encode())
        }
        val history = chat.history(message.conversationId, settingsRepo.current().historyWindow)
        answer(message.conversationId, orchestrator.reportRequest(history, final))
    }

    private suspend fun answer(cid: Long, request: LlmRequest) {
        val sb = StringBuilder()
        llm.stream(request).collect { sb.append(it) }
        val reply = sb.toString().trim()
        if (reply.isNotEmpty()) {
            chat.addMessage(cid, Role.ASSISTANT, reply)
            speak(reply)
        }
    }

    private fun shutdown() {
        loop?.cancel()
        speech?.destroy()
        speech = null
        tts.stop()
        awake = false
        pendingPlan = null
        HandsFree.set(HandsFreeState.OFF)
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        loop?.cancel()
        speech?.destroy()
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        HandsFree.set(HandsFreeState.OFF)
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun updateNotification(text: String) {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, notification(text))
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val off = PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, NotificationHelper.CH_LISTENING)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle("NOVA — microphone is ON")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Turn off", off)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_START = "com.nova.ai.HANDSFREE_START"
        const val ACTION_STOP = "com.nova.ai.HANDSFREE_STOP"
        private const val NOTIF_ID = 4101
    }
}
