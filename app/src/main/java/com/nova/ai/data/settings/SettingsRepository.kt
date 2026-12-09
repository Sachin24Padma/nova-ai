package com.nova.ai.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nova.ai.ai.ProviderId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, DARK, LIGHT }

data class AppSettings(
    val provider: ProviderId = ProviderId.OPENAI,
    val openAiModel: String = ProviderId.OPENAI.defaultModel,
    val openAiBaseUrl: String = ProviderId.OPENAI.defaultBaseUrl,
    val geminiModel: String = ProviderId.GEMINI.defaultModel,
    val customModel: String = ProviderId.CUSTOM.defaultModel,
    val customBaseUrl: String = ProviderId.CUSTOM.defaultBaseUrl,
    val temperature: Float = 0.7f,
    val agentMode: Boolean = true,
    val confirmAllActions: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: Int = 0,
    val dynamicColor: Boolean = false,
    val autoSpeak: Boolean = true,
    val voiceLanguage: String = "en-IN",
    val ttsVoice: String = "",
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.1f,
    val customInstructions: String = "",
    val historyWindow: Int = 20,
    val logRetentionDays: Int = 30,
    val disabledTools: Set<String> = emptySet(),
    val useMemory: Boolean = true,
    val onboardingDone: Boolean = false,
    val friendMode: Boolean = true,
    val userName: String = "",
    val city: String = "",
    val greetingEnabled: Boolean = false,
    val greetingTime: String = "07:00",
) {
    fun modelFor(id: ProviderId): String = when (id) {
        ProviderId.OPENAI -> openAiModel
        ProviderId.GEMINI -> geminiModel
        ProviderId.CUSTOM -> customModel
    }

    fun baseUrlFor(id: ProviderId): String = when (id) {
        ProviderId.OPENAI -> openAiBaseUrl
        ProviderId.GEMINI -> ProviderId.GEMINI.defaultBaseUrl
        ProviderId.CUSTOM -> customBaseUrl
    }
}

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext context: Context) {

    private val store = context.novaDataStore

    val settings: Flow<AppSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs -> prefs.write(transform(prefs.toSettings())) }
    }

    private object K {
        val PROVIDER = stringPreferencesKey("provider")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val OPENAI_BASE = stringPreferencesKey("openai_base")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val CUSTOM_MODEL = stringPreferencesKey("custom_model")
        val CUSTOM_BASE = stringPreferencesKey("custom_base")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val AGENT_MODE = booleanPreferencesKey("agent_mode")
        val CONFIRM_ALL = booleanPreferencesKey("confirm_all")
        val THEME = stringPreferencesKey("theme")
        val ACCENT = intPreferencesKey("accent")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val VOICE_LANG = stringPreferencesKey("voice_lang")
        val TTS_VOICE = stringPreferencesKey("tts_voice")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val INSTRUCTIONS = stringPreferencesKey("custom_instructions")
        val HISTORY = intPreferencesKey("history_window")
        val RETENTION = intPreferencesKey("log_retention")
        val DISABLED_TOOLS = stringSetPreferencesKey("disabled_tools")
        val USE_MEMORY = booleanPreferencesKey("use_memory")
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val FRIEND = booleanPreferencesKey("friend_mode")
        val USER_NAME = stringPreferencesKey("user_name")
        val CITY = stringPreferencesKey("city")
        val GREETING = booleanPreferencesKey("greeting_enabled")
        val GREETING_TIME = stringPreferencesKey("greeting_time")
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            provider = this[K.PROVIDER]?.let { runCatching { ProviderId.valueOf(it) }.getOrNull() } ?: d.provider,
            openAiModel = this[K.OPENAI_MODEL] ?: d.openAiModel,
            openAiBaseUrl = this[K.OPENAI_BASE] ?: d.openAiBaseUrl,
            geminiModel = this[K.GEMINI_MODEL] ?: d.geminiModel,
            customModel = this[K.CUSTOM_MODEL] ?: d.customModel,
            customBaseUrl = this[K.CUSTOM_BASE] ?: d.customBaseUrl,
            temperature = this[K.TEMPERATURE] ?: d.temperature,
            agentMode = this[K.AGENT_MODE] ?: d.agentMode,
            confirmAllActions = this[K.CONFIRM_ALL] ?: d.confirmAllActions,
            themeMode = this[K.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            accent = this[K.ACCENT] ?: d.accent,
            dynamicColor = this[K.DYNAMIC] ?: d.dynamicColor,
            autoSpeak = this[K.AUTO_SPEAK] ?: d.autoSpeak,
            voiceLanguage = this[K.VOICE_LANG] ?: d.voiceLanguage,
            ttsVoice = this[K.TTS_VOICE] ?: d.ttsVoice,
            ttsRate = this[K.TTS_RATE] ?: d.ttsRate,
            ttsPitch = this[K.TTS_PITCH] ?: d.ttsPitch,
            customInstructions = this[K.INSTRUCTIONS] ?: d.customInstructions,
            historyWindow = this[K.HISTORY] ?: d.historyWindow,
            logRetentionDays = this[K.RETENTION] ?: d.logRetentionDays,
            disabledTools = this[K.DISABLED_TOOLS] ?: d.disabledTools,
            useMemory = this[K.USE_MEMORY] ?: d.useMemory,
            onboardingDone = this[K.ONBOARDING] ?: d.onboardingDone,
            friendMode = this[K.FRIEND] ?: d.friendMode,
            userName = this[K.USER_NAME] ?: d.userName,
            city = this[K.CITY] ?: d.city,
            greetingEnabled = this[K.GREETING] ?: d.greetingEnabled,
            greetingTime = this[K.GREETING_TIME] ?: d.greetingTime,
        )
    }

    private fun MutablePreferences.write(s: AppSettings) {
        this[K.PROVIDER] = s.provider.name
        this[K.OPENAI_MODEL] = s.openAiModel
        this[K.OPENAI_BASE] = s.openAiBaseUrl
        this[K.GEMINI_MODEL] = s.geminiModel
        this[K.CUSTOM_MODEL] = s.customModel
        this[K.CUSTOM_BASE] = s.customBaseUrl
        this[K.TEMPERATURE] = s.temperature
        this[K.AGENT_MODE] = s.agentMode
        this[K.CONFIRM_ALL] = s.confirmAllActions
        this[K.THEME] = s.themeMode.name
        this[K.ACCENT] = s.accent
        this[K.DYNAMIC] = s.dynamicColor
        this[K.AUTO_SPEAK] = s.autoSpeak
        this[K.VOICE_LANG] = s.voiceLanguage
        this[K.TTS_VOICE] = s.ttsVoice
        this[K.TTS_RATE] = s.ttsRate
        this[K.TTS_PITCH] = s.ttsPitch
        this[K.INSTRUCTIONS] = s.customInstructions
        this[K.HISTORY] = s.historyWindow
        this[K.RETENTION] = s.logRetentionDays
        this[K.DISABLED_TOOLS] = s.disabledTools
        this[K.USE_MEMORY] = s.useMemory
        this[K.ONBOARDING] = s.onboardingDone
        this[K.FRIEND] = s.friendMode
        this[K.USER_NAME] = s.userName
        this[K.CITY] = s.city
        this[K.GREETING] = s.greetingEnabled
        this[K.GREETING_TIME] = s.greetingTime
    }
}
