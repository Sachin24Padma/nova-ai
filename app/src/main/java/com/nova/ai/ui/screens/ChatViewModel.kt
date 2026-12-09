package com.nova.ai.ui.screens

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.ai.agent.AgentOrchestrator
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.PlanState
import com.nova.ai.agent.PlanStatus
import com.nova.ai.ai.ErrorMessages
import com.nova.ai.ai.LlmRequest
import com.nova.ai.ai.LlmService
import com.nova.ai.ai.MissingConfigException
import com.nova.ai.ai.Role
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.ChatRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.db.SavedPromptDao
import com.nova.ai.data.db.SavedPromptEntity
import com.nova.ai.data.settings.AppSettings
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.voice.TtsController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class UiMessage(
    val id: Long,
    val role: Role,
    val text: String,
    val plan: PlanState?,
    val createdAt: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chat: ChatRepository,
    private val orchestrator: AgentOrchestrator,
    private val llm: LlmService,
    private val settingsRepo: SettingsRepository,
    private val logs: ActivityLogRepository,
    private val promptDao: SavedPromptDao,
    val tts: TtsController,
) : ViewModel() {

    private val conversationId = MutableStateFlow<Long?>(null)
    private val _streaming = MutableStateFlow<String?>(null)
    private val _busy = MutableStateFlow(false)
    private val _status = MutableStateFlow<String?>(null)
    private val _error = MutableStateFlow<String?>(null)
    private val _needsSetup = MutableStateFlow(false)

    val streaming: StateFlow<String?> = _streaming.asStateFlow()
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    val status: StateFlow<String?> = _status.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()
    val needsSetup: StateFlow<Boolean> = _needsSetup.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val savedPrompts = promptDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<UiMessage>> = conversationId.flatMapLatest { id ->
        if (id == null) {
            flowOf(emptyList<UiMessage>())
        } else {
            chat.observeMessages(id).map { list ->
                list.map { m ->
                    UiMessage(
                        id = m.id,
                        role = runCatching { Role.valueOf(m.role) }.getOrDefault(Role.ASSISTANT),
                        text = m.content,
                        plan = if (m.kind == ChatRepository.KIND_PLAN) PlanState.decode(m.payload) else null,
                        createdAt = m.createdAt,
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Set by the voice screen so replies are spoken aloud. */
    var speakReplies: Boolean = false

    private var job: Job? = null
    val prefill: String? = savedStateHandle.get<String>("prefill")?.takeIf { it.isNotBlank() }

    init {
        val arg = savedStateHandle.get<Long>("conversationId") ?: NEW
        viewModelScope.launch {
            conversationId.value = when (arg) {
                VOICE -> chat.voiceConversation()
                NEW -> null
                else -> arg
            }
        }
    }

    fun newChat() {
        if (_busy.value) return
        conversationId.value = null
        _error.value = null
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _busy.value) return
        tts.stop()
        job = viewModelScope.launch {
            guarded {
                val cid = conversationId.value ?: chat.createConversation(trimmed.take(48)).also { conversationId.value = it }
                chat.addMessage(cid, Role.USER, trimmed)
                val s = settingsRepo.current()
                val history = chat.history(cid, s.historyWindow)
                if (s.agentMode) {
                    _status.value = "Planning…"
                    val plan = orchestrator.plan(history)
                    if (plan == null || plan.steps.isEmpty()) {
                        streamAnswer(cid, orchestrator.chatRequest(history))
                    } else {
                        val state = orchestrator.prepare(plan)
                        val messageId = chat.addMessage(cid, Role.ASSISTANT, state.summary, ChatRepository.KIND_PLAN, state.encode())
                        if (state.requiresApproval) {
                            logs.log(LogCategory.SECURITY, "Approval requested", state.summary)
                            if (speakReplies) tts.speak("${state.summary}. Please approve or cancel on screen.")
                        } else {
                            executePlan(cid, messageId, state)
                        }
                    }
                } else {
                    streamAnswer(cid, orchestrator.chatRequest(history))
                }
            }
        }
    }

    fun approve(messageId: Long) = decide(messageId, approved = true)

    fun reject(messageId: Long) = decide(messageId, approved = false)

    private fun decide(messageId: Long, approved: Boolean) {
        if (_busy.value) return
        job = viewModelScope.launch {
            guarded {
                val msg = chat.getMessage(messageId) ?: return@guarded
                val state = PlanState.decode(msg.payload) ?: return@guarded
                if (state.status != PlanStatus.AWAITING_APPROVAL) return@guarded
                if (approved) {
                    logs.log(LogCategory.SECURITY, "Plan approved by user", state.summary)
                    executePlan(msg.conversationId, messageId, state)
                } else {
                    val rejected = state.copy(status = PlanStatus.REJECTED)
                    chat.updatePlan(messageId, rejected.summary, rejected.encode())
                    logs.log(LogCategory.SECURITY, "Plan rejected by user", state.summary)
                    chat.addMessage(msg.conversationId, Role.ASSISTANT, "Okay — I didn't run anything.")
                }
            }
        }
    }

    private suspend fun executePlan(cid: Long, messageId: Long, state: PlanState) {
        _status.value = "Running actions…"
        val finalState = orchestrator.execute(state, ExecContext(background = false, source = "chat")) { s ->
            chat.updatePlan(messageId, s.summary, s.encode())
        }
        val history = chat.history(cid, settingsRepo.current().historyWindow)
        streamAnswer(cid, orchestrator.reportRequest(history, finalState))
    }

    private suspend fun streamAnswer(cid: Long, request: LlmRequest) {
        _status.value = null
        val sb = StringBuilder()
        _streaming.value = ""
        try {
            llm.stream(request).collect { delta ->
                sb.append(delta)
                _streaming.value = sb.toString()
            }
        } finally {
            withContext(NonCancellable) {
                if (sb.isNotBlank()) chat.addMessage(cid, Role.ASSISTANT, sb.toString())
                _streaming.value = null
            }
        }
        if (speakReplies && sb.isNotBlank()) tts.speak(sb.toString())
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        _busy.value = true
        _error.value = null
        _needsSetup.value = false
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = ErrorMessages.friendly(e)
            _error.value = message
            _needsSetup.value = e is MissingConfigException
            logs.log(LogCategory.ERROR, "Chat error", message, false)
            if (speakReplies) tts.speak(message)
        } finally {
            _busy.value = false
            _status.value = null
        }
    }

    fun stop() {
        job?.cancel()
        tts.stop()
    }

    fun dismissError() {
        _error.value = null
    }

    fun savePrompt(title: String, prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            promptDao.insert(SavedPromptEntity(title = title.ifBlank { prompt.take(30) }, prompt = prompt, createdAt = System.currentTimeMillis()))
        }
    }

    fun deletePrompt(id: Long) = viewModelScope.launch { promptDao.delete(id) }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { settingsRepo.update(transform) }

    fun setAgentMode(on: Boolean) = viewModelScope.launch { settingsRepo.update { it.copy(agentMode = on) } }

    companion object {
        const val NEW = -1L
        const val VOICE = -2L
    }
}
