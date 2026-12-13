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
import com.bud.ai.assistant.TaskProgress
import com.bud.ai.data.preferences.AssistantSettings
import com.bud.ai.data.preferences.AssistantSettingsRepository
import com.bud.ai.voice.ListenConfig
import com.bud.ai.voice.RecognitionAvailability
import com.bud.ai.voice.RecognitionError
import com.bud.ai.voice.RecognitionEvent
import com.bud.ai.voice.SpeechInput
import com.bud.ai.voice.SpeechOutput
import com.bud.ai.voice.SpeechStyle
import com.bud.ai.voice.VoiceOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Live push-to-talk state. */
data class VoiceUiState(
    val listening: Boolean = false,
    /** Words recognised so far, shown while the user speaks. */
    val partial: String = "",
    /** True when the phone's on-device recogniser is in use (audio stays on the phone). */
    val onDevice: Boolean? = null,
    /** Confidence of the last final transcript (0..1), when the recogniser reports one. */
    val lastConfidence: Float? = null,
)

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
    val voice: VoiceUiState = VoiceUiState(),
) {
    val lastBudMessage: ChatMessage? get() = messages.lastOrNull { it.sender == Sender.BUD }
}

/**
 * Owns the conversation and the assistant's execution state. The orb state shown anywhere in
 * the app is derived from here: engine phases, voice listening and text-to-speech playback.
 */
class AssistantViewModel(
    private val engine: AssistantEngine,
    private val speechIn: SpeechInput,
    private val speechOut: SpeechOutput,
    settingsRepository: AssistantSettingsRepository,
) : ViewModel() {

    private val core = MutableStateFlow(AssistantUiState())
    private val settings = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AssistantSettings())

    /** Microphone level 0..1. Kept out of [uiState] so it never recomposes screens; the orb reads it while drawing. */
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    val voices: StateFlow<List<VoiceOption>> = speechOut.voices

    val uiState: StateFlow<AssistantUiState> = combine(
        core,
        speechOut.speakingId,
        settings,
        speechOut.availability,
    ) { s, speakingId, set, availability ->
        // Preview utterances from Settings use negative ids and don't drive the orb.
        val speaking = speakingId != null && speakingId > 0 && s.orbState in setOf(OrbState.IDLE, OrbState.SUCCESS)
        s.copy(
            orbState = if (speaking) OrbState.SPEAKING else s.orbState,
            statusText = if (speaking) OrbState.SPEAKING.statusLabel else s.statusText,
            speakingMessageId = speakingId,
            settings = set,
            ttsAvailable = availability == SpeechOutput.Availability.READY,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AssistantUiState())

    private var nextId = 1L
    private var runJob: Job? = null
    private var settleJob: Job? = null
    private var listenJob: Job? = null

    fun recognitionAvailability(): RecognitionAvailability = speechIn.availability()

    // ---------------------------------------------------------------- text & execution

    fun submit(raw: String, fromVoice: Boolean = false) {
        val text = raw.trim()
        if (text.isEmpty() || core.value.isBusy) return
        speechOut.stop()
        append(ChatMessage(nextId++, Sender.USER, text, now()))
        run(text, fromVoice)
    }

    fun retry(messageId: Long) {
        if (core.value.isBusy) return
        val failed = core.value.messages.firstOrNull { it.id == messageId } ?: return
        val command = failed.retryCommand ?: return
        core.update { s -> s.copy(messages = s.messages.filterNot { it.id == messageId }) }
        run(command, fromVoice = false)
    }

    // ---------------------------------------------------------------- push-to-talk

    /** Starts in-app listening. The caller must already hold the microphone permission. */
    fun startListening() {
        if (core.value.isBusy || core.value.voice.listening) return
        speechOut.stop()
        settleJob?.cancel()
        val set = settings.value
        core.update {
            it.copy(
                orbState = OrbState.LISTENING,
                statusText = OrbState.LISTENING.statusLabel,
                voice = VoiceUiState(listening = true),
            )
        }
        listenJob = viewModelScope.launch {
            speechIn.listen(ListenConfig(set.recognitionLanguage.tag, set.preferOnDeviceRecognition)).collect { event ->
                when (event) {
                    is RecognitionEvent.Ready -> core.update {
                        it.copy(voice = it.voice.copy(onDevice = event.onDevice), statusText = "Listening… speak now")
                    }
                    RecognitionEvent.SpeechStarted -> core.update { it.copy(statusText = OrbState.LISTENING.statusLabel) }
                    is RecognitionEvent.Level -> _micLevel.value = event.level
                    is RecognitionEvent.Partial -> core.update { it.copy(voice = it.voice.copy(partial = event.text)) }
                    RecognitionEvent.EndOfSpeech -> core.update { it.copy(statusText = "Recognising…") }
                    is RecognitionEvent.Final -> {
                        endListening(confidence = event.confidence)
                        submit(event.text, fromVoice = true)
                    }
                    is RecognitionEvent.Failed -> {
                        endListening()
                        onRecognitionFailed(event.error)
                    }
                }
            }
        }
    }

    /** Stops recording; the recogniser then delivers its final result for what it heard. */
    fun stopListening() {
        if (core.value.voice.listening) speechIn.stop()
    }

    /** Cancels listening without running anything. */
    fun cancelListening() {
        listenJob?.cancel()
        endListening()
        core.update { if (it.orbState == OrbState.LISTENING) it.copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel) else it }
    }

    private fun endListening(confidence: Float? = null) {
        _micLevel.value = 0f
        core.update { it.copy(voice = VoiceUiState(onDevice = it.voice.onDevice, lastConfidence = confidence)) }
    }

    private fun onRecognitionFailed(error: RecognitionError) {
        if (error == RecognitionError.NO_MATCH || error == RecognitionError.SPEECH_TIMEOUT) {
            // Not a failure of BUD: show a gentle hint, no chat message.
            core.update { it.copy(orbState = OrbState.IDLE, statusText = error.message) }
            settleJob?.cancel()
            settleJob = viewModelScope.launch {
                delay(3500)
                core.update { if (it.orbState == OrbState.IDLE && !it.isBusy) it.copy(statusText = OrbState.IDLE.statusLabel) else it }
            }
            return
        }
        append(ChatMessage(nextId++, Sender.BUD, error.message, now(), isError = true))
        showError()
    }

    // Stage 1 fallback: the system speech pop-up, used when no in-app recogniser exists.
    fun onPopupListeningStarted() {
        if (core.value.isBusy) return
        speechOut.stop()
        settleJob?.cancel()
        core.update { it.copy(orbState = OrbState.LISTENING, statusText = OrbState.LISTENING.statusLabel) }
    }

    fun onPopupListeningEnded() {
        core.update {
            if (it.orbState == OrbState.LISTENING) it.copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel) else it
        }
    }

    fun onPopupResult(text: String) {
        onPopupListeningEnded()
        submit(text, fromVoice = true)
    }

    fun onVoiceUnavailable() = onRecognitionFailed(RecognitionError.NOT_AVAILABLE)

    fun onMicrophonePermissionDenied() = onRecognitionFailed(RecognitionError.PERMISSION)

    // ---------------------------------------------------------------- speech output

    fun toggleSpeak(messageId: Long) {
        if (uiState.value.speakingMessageId == messageId) {
            speechOut.stop()
            return
        }
        val message = core.value.messages.firstOrNull { it.id == messageId } ?: return
        speechOut.speak(messageId, message.text, speechStyle())
    }

    /** Interrupts BUD while it is speaking. */
    fun stopSpeaking() = speechOut.stop()

    /** Plays a sample with the current voice settings (Settings › Voice). */
    fun previewVoice() {
        speechOut.speak(PREVIEW_ID, "Hello, I'm BUD. Your phone. Your intelligence. Your control.", speechStyle())
    }

    private fun speechStyle(): SpeechStyle = settings.value.let { SpeechStyle(it.speechRate, it.speechPitch, it.voiceName) }

    fun clearConversation() {
        runJob?.cancel()
        settleJob?.cancel()
        listenJob?.cancel()
        speechOut.stop()
        core.value = AssistantUiState()
    }

    // ---------------------------------------------------------------- pipeline

    private fun run(command: String, fromVoice: Boolean) {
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
                        if (settings.value.speakMode.shouldSpeak(fromVoice)) speechOut.speak(replyId, reply.toString(), speechStyle())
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
                        // A voice user may not be looking at the screen: say what went wrong.
                        if (settings.value.speakMode.shouldSpeak(fromVoice)) speechOut.speak(replyId, event.message, speechStyle())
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
            speechOut.speakingId.first { it == null }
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
        listenJob?.cancel()
        speechOut.shutdown()
    }

    companion object {
        private const val PREVIEW_ID = -1L

        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer {
                AssistantViewModel(
                    engine = LocalCommandEngine(container.deviceActions),
                    speechIn = SpeechInput(context.applicationContext),
                    speechOut = SpeechOutput(context.applicationContext),
                    settingsRepository = container.settingsRepository,
                )
            }
        }
    }
}
