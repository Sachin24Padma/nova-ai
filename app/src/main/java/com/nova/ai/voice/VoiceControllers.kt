package com.nova.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.nova.ai.util.LanguageDetector
import com.nova.ai.util.SpeechText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Push-to-talk speech recognition. The microphone is only used between start() and the
 * end of the utterance, and the UI shows a live listening indicator the whole time.
 * Must be created and used on the main thread.
 */
class SpeechController(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    onError: (String) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onLevel: (Float) -> Unit,
) : RecognitionListener {

    // Separate name: a property called onError would clash with RecognitionListener.onError(Int).
    private val reportError: (String) -> Unit = onError
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageTag: String, preferOffline: Boolean = false) {
        if (!isAvailable()) {
            reportError("Speech recognition isn't available. Install or enable the Google app / Speech Recognition & Synthesis.")
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        onListening(true)
        r.startListening(intent)
    }

    fun stop() {
        recognizer?.stopListening()
    }

    fun cancel() {
        recognizer?.cancel()
        onListening(false)
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
    }

    override fun onResults(results: Bundle?) {
        onListening(false)
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        if (text.isBlank()) reportError("I didn't catch that — try again.") else onFinal(text)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
    }

    override fun onError(error: Int) {
        onListening(false)
        reportError(
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything — tap the mic and speak."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed. Grant it in Permissions."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs a network connection for this language (or download the offline language pack)."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The recogniser is busy — try again in a moment."
                SpeechRecognizer.ERROR_AUDIO -> "Microphone error."
                else -> "Speech recognition error ($error)."
            },
        )
    }

    override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}

/** Text-to-speech with automatic Hindi/English voice selection by script. */
@Singleton
class TtsController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepo: com.nova.ai.data.settings.SettingsRepository,
) : TextToSpeech.OnInitListener {

    @Volatile private var preferredVoice = ""
    @Volatile private var rate = 1.0f
    @Volatile private var pitch = 1.1f
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    init {
        scope.launch { settingsRepo.settings.collect { preferredVoice = it.ttsVoice; rate = it.ttsRate; pitch = it.ttsPitch } }
    }


    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    @Volatile private var waiter: CompletableDeferred<Unit>? = null
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private fun ensure() {
        if (tts != null) return
        tts = TextToSpeech(context, this).also {
            it.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { _speaking.value = true }
                override fun onDone(utteranceId: String?) { _speaking.value = false; waiter?.complete(Unit) }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { _speaking.value = false; waiter?.complete(Unit) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { _speaking.value = false; waiter?.complete(Unit) }
            })
        }
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) pending?.let { speakNow(it) }
        pending = null
    }

    fun speak(text: String) {
        val clean = SpeechText.clean(text)
        if (clean.isBlank()) return
        ensure()
        if (!ready) {
            pending = clean
            return
        }
        speakNow(clean)
    }

    /** Speaks and suspends until the speech has finished (or 90 s passed), so callers can listen afterwards. */
    suspend fun speakAndWait(text: String) {
        if (SpeechText.clean(text).isBlank()) return
        val done = CompletableDeferred<Unit>()
        waiter?.complete(Unit)
        waiter = done
        speak(text)
        withTimeoutOrNull(90_000) { done.await() }
    }

    private fun speakNow(text: String) {
        val engine = tts ?: return
        val locale = if (LanguageDetector.isDevanagari(text)) Locale("hi", "IN") else Locale("en", "IN")
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) engine.setLanguage(Locale.getDefault())
        runCatching {
            val infos = engine.voices.orEmpty().map {
                VoiceInfo(it.name, it.locale.toLanguageTag(), it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED), it.quality)
            }
            VoicePicker.pick(infos, locale.toLanguageTag(), preferredVoice)?.let { name ->
                engine.voices.firstOrNull { it.name == name }?.let { engine.voice = it }
            }
        }
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        engine.speak(text.take(3900), TextToSpeech.QUEUE_FLUSH, null, "nova-${System.currentTimeMillis()}")
    }

    /** Voices installed for Hindi/English, for the voice picker in Settings. */
    fun installedVoices(): List<VoiceInfo> {
        ensure()
        return runCatching {
            tts?.voices.orEmpty()
                .filter { it.locale.language in setOf("hi", "en") }
                .map { VoiceInfo(it.name, it.locale.toLanguageTag(), it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED), it.quality) }
                .filter { !it.needsDownload }
                .sortedWith(compareBy({ it.localeTag }, { !VoicePicker.isLikelyFemale(it) }, { it.name }))
        }.getOrDefault(emptyList())
    }

    fun stop() {
        tts?.stop()
        _speaking.value = false
    }
}

/** Voice-controlled navigation: maps spoken commands (English/Hindi) to app routes. */
object VoiceCommands {
    private val routes = listOf(
        listOf("settings", "सेटिंग") to "settings",
        listOf("automation", "ऑटोमेशन") to "automations",
        listOf("tools", "टूल") to "tools",
        listOf("notes", "नोट्स", "नोट") to "notes",
        listOf("tasks", "task list", "टास्क", "काम की सूची") to "tasks",
        listOf("documents", "डॉक्यूमेंट") to "documents",
        listOf("permissions", "परमिशन") to "permissions",
        listOf("logs", "activity log", "लॉग") to "logs",
        listOf("memory", "मेमोरी") to "memory",
        listOf("home", "dashboard", "होम") to "home",
        listOf("chat", "चैट") to "chat_new",
    )
    private val verbs = listOf("open", "go to", "show", "navigate to", "खोलो", "खोलें", "दिखाओ", "पर जाओ")

    /** Returns a route only for explicit "open X screen" style commands. */
    fun match(transcript: String): String? {
        val t = transcript.lowercase().trim()
        if (t.length > 40 || verbs.none { t.contains(it) }) return null
        return routes.firstOrNull { (words, _) -> words.any { t.contains(it) } }?.second
    }
}
