package com.bud.ai.ui.assistant

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bud.ai.AppContainer
import com.bud.ai.assistant.AssistantEngine
import com.bud.ai.assistant.ChatMessage
import com.bud.ai.assistant.EngineEvent
import com.bud.ai.assistant.LocalCommandEngine
import com.bud.ai.assistant.OrbState
import com.bud.ai.assistant.Sender
import com.bud.ai.assistant.SpeechController
import com.bud.ai.assistant.TaskProgress
import com.bud.ai.data.preferences.AssistantSettings
import com.bud.ai.data.preferences.AssistantSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssistantUiState(
    val orbState: OrbState = OrbState.IDLE,
    val statusText: String = OrbState.IDLE.statusLabel,
    val messages: List<ChatMessage> = emptyList(),
    /** Task currently being executed, if any. */
    val activeTask: TaskProgress? = null,
    /** Most recent finished task, for the home screen status card. */
    val lastTask: TaskProgress? = null,
    val isBusy: Boolean = false,
    val speakingMessageId: Long? = null,
    val settings: AssistantSettings = AssistantSettings(),
    val ttsAvailable: Boolean = false,
) {
    val lastBudMessage: ChatMessage? get() = messages.lastOrNull { it.sender == Sender.BUD }
}

/**
 * Owns the conversation and the assistant's execution state. The orb state shown anywhere in
 * the app is derived from here: engine phases, voice listening and text-to-speech playback.
 */
class AssistantViewModel(
    private val engine: AssistantEngine,
    private val speech: SpeechController,
    settingsRepository: AssistantSettingsRepository,
) : ViewModel() {

    private val core = MutableStateFlow(AssistantUiState())
    private val settings = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AssistantSettings())

    val uiState: StateFlow<AssistantUiState> = combine(
        core,
        speech.speakingId,
        settings,
        speech.availability,
    ) { s, speakingId, set, availability ->
        val speaking = speakingId != null && s.orbState in setOf(OrbState.IDLE, OrbState.SUCCESS)
        s.copy(
            orbState = if (speaking) OrbState.SPEAKING else s.orbState,
            statusText = if (speaking) OrbState.SPEAKING.statusLabel else s.statusText,
            speakingMessageId = speakingId,
            settings = set,
            ttsAvailable = availability == SpeechController.Availability.READY,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AssistantUiState())

    private var nextId = 1L
    private var runJob: Job? = null
    private var settleJob: Job? = null

    fun submit(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || core.value.isBusy) return
        speech.stop()
        append(ChatMessage(nextId++, Sender.USER, text, now()))
        run(text)
    }

    fun retry(messageId: Long) {
        if (core.value.isBusy) return
        val failed = core.value.messages.firstOrNull { it.id == messageId } ?: return
        val command = failed.retryCommand ?: return
        core.update { s -> s.copy(messages = s.messages.filterNot { it.id == messageId }) }
        run(command)
    }

    fun onListeningStarted() {
        if (core.value.isBusy) return
        speech.stop()
        settleJob?.cancel()
        core.update { it.copy(orbState = OrbState.LISTENING, statusText = OrbState.LISTENING.statusLabel) }
    }

    fun onListeningEnded() {
        core.update {
            if (it.orbState == OrbState.LISTENING) it.copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel) else it
        }
    }

    fun onVoiceResult(text: String) {
        onListeningEnded()
        submit(text)
    }

    fun onVoiceUnavailable() {
        append(
            ChatMessage(
                nextId++, Sender.BUD,
                "Voice input isn't available: no speech recogniser is installed on this device. You can still type commands.",
                now(), isError = true,
            ),
        )
        showError()
    }

    fun toggleSpeak(messageId: Long) {
        if (uiState.value.speakingMessageId == messageId) {
            speech.stop()
            return
        }
        val message = core.value.messages.firstOrNull { it.id == messageId } ?: return
        speech.speak(messageId, message.text, settings.value.speechRate)
    }

    fun clearConversation() {
        runJob?.cancel()
        settleJob?.cancel()
        speech.stop()
        core.value = AssistantUiState()
    }

    private fun run(command: String) {
        val replyId = nextId++
        settleJob?.cancel()
        runJob = viewModelScope.launch {
            val reply = StringBuilder()
            var task: TaskProgress? = null
            core.update { it.copy(isBusy = true) }
            engine.handle(command).collect { event ->
                when (event) {
                    is EngineEvent.Phase -> core.update { it.copy(orbState = event.state, statusText = event.label) }
                    is EngineEvent.Progress -> {
                        task = TaskProgress(event.label, event.fraction)
                        core.update { it.copy(orbState = OrbState.EXECUTING, activeTask = task) }
                        upsertReply(replyId) { it.copy(task = task) }
                    }
                    is EngineEvent.Chunk -> {
                        reply.append(event.text)
                        upsertReply(replyId) { it.copy(text = reply.toString(), isStreaming = true) }
                    }
                    EngineEvent.Completed -> {
                        val done = task?.copy(fraction = 1f, completed = true)
                        upsertReply(replyId) { it.copy(text = reply.toString(), isStreaming = false, task = done) }
                        core.update {
                            it.copy(
                                isBusy = false, activeTask = null, lastTask = done,
                                orbState = OrbState.SUCCESS, statusText = OrbState.SUCCESS.statusLabel,
                            )
                        }
                        if (settings.value.speakResponses) speech.speak(replyId, reply.toString(), settings.value.speechRate)
                        settleToIdle(OrbState.SUCCESS, holdMs = 1600)
                    }
                    is EngineEvent.Failed -> {
                        upsertReply(replyId) {
                            it.copy(
                                text = event.message, isStreaming = false, isError = true,
                                retryCommand = command, task = task?.copy(completed = false),
                            )
                        }
                        core.update { it.copy(isBusy = false, activeTask = null, lastTask = task?.copy(completed = false)) }
                        showError()
                    }
                }
            }
        }
    }

    private fun showError() {
        core.update { it.copy(orbState = OrbState.ERROR, statusText = OrbState.ERROR.statusLabel) }
        settleToIdle(OrbState.ERROR, holdMs = 3500)
    }

    /** Returns the orb to IDLE after [from] has been shown (and any speech has finished). */
    private fun settleToIdle(from: OrbState, holdMs: Long) {
        settleJob?.cancel()
        settleJob = viewModelScope.launch {
            speech.speakingId.first { it == null }
            delay(holdMs)
            core.update {
                if (it.orbState == from && !it.isBusy) it.copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel) else it
            }
        }
    }

    private fun append(message: ChatMessage) = core.update { it.copy(messages = it.messages + message) }

    private fun upsertReply(id: Long, transform: (ChatMessage) -> ChatMessage) = core.update { s ->
        val exists = s.messages.any { it.id == id }
        val messages = if (exists) {
            s.messages.map { if (it.id == id) transform(it) else it }
        } else {
            s.messages + transform(ChatMessage(id, Sender.BUD, "", now()))
        }
        s.copy(messages = messages)
    }

    private fun now() = System.currentTimeMillis()

    override fun onCleared() {
        speech.shutdown()
    }

    companion object {
        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer {
                AssistantViewModel(
                    engine = LocalCommandEngine(container.deviceActions),
                    speech = SpeechController(context.applicationContext),
                    settingsRepository = container.settingsRepository,
                )
            }
        }
    }
}
