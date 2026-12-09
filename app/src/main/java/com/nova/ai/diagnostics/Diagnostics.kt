package com.nova.ai.diagnostics

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.ai.LlmService
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.security.SecureKeyStore
import com.nova.ai.voice.HandsFree
import com.nova.ai.voice.TtsController
import com.nova.ai.voice.VoicePicker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Self-check that shows exactly what is (not) working on this phone. Contains no keys, chats or personal data. */
@Singleton
class Diagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val keys: SecureKeyStore,
    private val llm: LlmService,
    private val tts: TtsController,
) {
    private val crashFile get() = File(context.filesDir, "last_crash.txt")

    fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                crashFile.writeText("${java.util.Date()}\nthread=${t.name}\n${e.stackTraceToString().take(6000)}")
            }
            previous?.uncaughtException(t, e)
        }
    }

    fun clearCrash() { crashFile.delete() }

    private fun ok(b: Boolean) = if (b) "OK " else "FIX"
    private fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    suspend fun run(): String {
        val s = settings.current()
        val sb = StringBuilder()
        sb.appendLine("NOVA diagnostics")
        sb.appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine()
        sb.appendLine("— AI —")
        val hasKey = keys.get(s.provider.keyName).orEmpty().isNotBlank()
        sb.appendLine("[${ok(hasKey || !s.provider.keyRequired)}] ${s.provider.label} key saved: $hasKey, model: ${s.modelFor(s.provider)}")
        suspend fun timed(label: String, ms: Long, block: suspend () -> String): Boolean {
            val t0 = System.currentTimeMillis()
            val r = withTimeoutOrNull(ms) { runCatching { block() } }
            val sec = (System.currentTimeMillis() - t0) / 1000.0
            return when {
                r == null -> { sb.appendLine("[FIX] $label: no answer in ${ms / 1000}s"); false }
                r.isSuccess -> { sb.appendLine("[OK ] $label: ${r.getOrNull()} (${"%.1f".format(java.util.Locale.US, sec)}s)"); true }
                else -> { sb.appendLine("[FIX] $label failed: ${ErrorMessages.friendly(r.exceptionOrNull()!!).take(260)}"); false }
            }
        }
        val keyOk = timed("Key + internet (list models)", 20_000) { "${llm.checkKey()} models visible" }
        if (keyOk) {
            val chosenOk = timed("Your model ${s.modelFor(s.provider)}", 45_000) { llm.testModel(s.modelFor(s.provider)) }
            if (!chosenOk) {
                val backup = llm.fallbackModelsFor(s.provider, s.modelFor(s.provider)).firstOrNull()
                if (backup != null) timed("Backup model $backup", 45_000) { llm.testModel(backup) }
            }
        }
        sb.appendLine()
        sb.appendLine("— Voice —")
        sb.appendLine("[${ok(has(Manifest.permission.RECORD_AUDIO))}] Microphone permission")
        sb.appendLine("[${ok(SpeechRecognizer.isRecognitionAvailable(context))}] Speech recogniser installed (Google app / Speech Services)")
        val voices = tts.installedVoices()
        val chosen = VoicePicker.pick(voices, "hi-IN", s.ttsVoice)
        sb.appendLine("[${ok(voices.isNotEmpty())}] Text-to-speech voices: ${voices.size}; Hindi pick: ${chosen ?: "none"}")
        sb.appendLine("Hands-free state: ${HandsFree.state.value}")
        sb.appendLine()
        sb.appendLine("— Opening apps / background —")
        sb.appendLine("[${ok(Settings.canDrawOverlays(context))}] Display over other apps (needed to open apps from the background)")
        val pm = context.getSystemService(PowerManager::class.java)
        sb.appendLine("[${ok(pm.isIgnoringBatteryOptimizations(context.packageName))}] Battery optimisation exempt (needed so the phone doesn't kill hands-free)")
        sb.appendLine("[${ok(Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS))}] Notifications")
        if (Build.VERSION.SDK_INT >= 31) {
            sb.appendLine("[${ok(context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())}] Exact alarms (morning greeting timing)")
        }
        sb.appendLine()
        sb.appendLine("— Calls / messages —")
        sb.appendLine("[${ok(has(Manifest.permission.READ_CONTACTS))}] Contacts")
        sb.appendLine("[${ok(has(Manifest.permission.CALL_PHONE))}] Phone calls")
        sb.appendLine("[${ok(has(Manifest.permission.SEND_SMS))}] Send SMS")
        sb.appendLine()
        sb.appendLine("— Last crash —")
        sb.appendLine(if (crashFile.exists()) crashFile.readText().take(2500) else "none recorded")
        return sb.toString()
    }
}
