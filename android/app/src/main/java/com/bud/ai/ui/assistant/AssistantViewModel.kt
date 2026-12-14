package com.bud.ai.ui.assistant

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bud.ai.AppContainer
import com.bud.ai.assistant.ActionCard
import com.bud.ai.assistant.ActionStatus
import com.bud.ai.assistant.AssistantEngine
import com.bud.ai.assistant.ChatMessage
import com.bud.ai.assistant.EngineEvent
import com.bud.ai.assistant.OrbState
import com.bud.ai.assistant.PendingAction
import com.bud.ai.assistant.ToolEngine
import com.bud.ai.assistant.understanding.RoutedUnderstanding
import com.bud.ai.assistant.understanding.RulePlanner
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
import kotlinx.coroutines.flow.Flow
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

    /** The message whose card is waiting for the user, if any. */
    val pendingMessage: ChatMessage? get() = messages.lastOrNull { it.card?.status == ActionStatus.PENDING }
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
        val speaking = speakingId != null && speakingId > 0 &&
            s.orbState in setOf(OrbState.IDLE, OrbState.SUCCESS, OrbState.WAITING_CONFIRMATION)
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

        // An answer to a waiting card ("yes", "no", "the second one")?
        core.value.pendingMessage?.let { pending ->
            val action = pending.card!!.action
            val lower = text.lowercase()
            when {
                NO.containsMatchIn(lower) -> return declineAction(pending.id, fromVoice)
                action is PendingAction.Confirm && YES.containsMatchIn(lower) -> return confirmAction(pending.id, fromVoice)
                action is PendingAction.Choose -> matchChoice(lower, action)?.let { return chooseOption(pending.id, it, fromVoice) }
            }
            // The user moved on: the waiting request is cancelled, never run later.
            resolveCard(pending.id, ActionStatus.EXPIRED)
        }
        run(engine.handle(text), retryCommand = text, fromVoice = fromVoice)
    }

    fun retry(messageId: Long) {
        if (core.value.isBusy) return
        val failed = core.value.messages.firstOrNull { it.id == messageId } ?: return
        val command = failed.retryCommand ?: return
        core.update { s -> s.copy(messages = s.messages.filterNot { it.id == messageId }) }
        run(engine.handle(command), retryCommand = command, fromVoice = false)
    }

    // ---------------------------------------------------------------- action cards

    /** The user approved a confirmation card. The executor runs the held request once. */
    fun confirmAction(messageId: Long, fromVoice: Boolean = false) {
        if (core.value.isBusy) return
        val action = pendingAction(messageId) as? PendingAction.Confirm ?: return
        resolveCard(messageId, ActionStatus.ACCEPTED, note = "Confirmed")
        run(engine.confirm(action.token), retryCommand = null, fromVoice = fromVoice)
    }

    fun declineAction(messageId: Long, fromVoice: Boolean = false) {
        pendingAction(messageId) ?: return
        resolveCard(messageId, ActionStatus.DECLINED, note = "Cancelled")
        reply("Okay, I've cancelled that. Nothing was done.", fromVoice)
    }

    fun chooseOption(messageId: Long, index: Int, fromVoice: Boolean = false) {
        if (core.value.isBusy) return
        val action = pendingAction(messageId) as? PendingAction.Choose ?: return
        val option = action.options.getOrNull(index) ?: return
        resolveCard(messageId, ActionStatus.ACCEPTED, note = option.label)
        run(engine.runTool(option.call), retryCommand = null, fromVoice = fromVoice)
    }

    /** Result of the Android permission dialog opened from a permission card. */
    fun onPermissionResult(messageId: Long, granted: Boolean) {
        val action = pendingAction(messageId) as? PendingAction.Permission ?: return
        if (granted) {
            resolveCard(messageId, ActionStatus.ACCEPTED, note = "${action.label} allowed")
            run(engine.runTool(action.call), retryCommand = null, fromVoice = false)
        } else {
            resolveCard(messageId, ActionStatus.DECLINED, note = "${action.label} not allowed")
            reply(
                "Okay. Without ${action.label.lowercase()} access I can still use a phone number, for example: call 98765 43210.",
                fromVoice = false,
            )
        }
    }

    private fun pendingAction(messageId: Long): PendingAction? =
        core.value.messages.firstOrNull { it.id == messageId }?.card?.takeIf { it.status == ActionStatus.PENDING }?.action

    private fun resolveCard(messageId: Long, status: ActionStatus, note: String? = null) {
        var resolved: PendingAction? = null
        core.update { s ->
            s.copy(
                messages = s.messages.map { m ->
                    val card = m.card
                    if (m.id == messageId && card != null && card.status == ActionStatus.PENDING) {
                        resolved = card.action
                        m.copy(card = card.copy(status = status, note = note ?: if (status == ActionStatus.EXPIRED) "Cancelled" else null))
                    } else {
                        m
                    }
                },
            )
        }
        // Anything other than approval drops the held request in the executor.
        val action = resolved
        if (status != ActionStatus.ACCEPTED && action is PendingAction.Confirm) engine.decline(action.token)
        if (status != ActionStatus.ACCEPTED) {
            core.update { if (it.orbState == OrbState.WAITING_CONFIRMATION) it.copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel) else it }
        }
    }

    private fun matchChoice(text: String, action: PendingAction.Choose): Int? {
        val ordinals = listOf("first|1st|one|1", "second|2nd|two|2", "third|3rd|three|3", "fourth|4th|four|4", "fifth|5th|five|5", "sixth|6th|six|6")
        ordinals.forEachIndexed { i, words ->
            if (i < action.options.size && Regex("""\b($words)\b""").containsMatchIn(text)) return i
        }
        val byText = action.options.withIndex().filter { (_, o) ->
            val label = o.label.lowercase()
            val detail = o.detail?.lowercase().orEmpty()
            text.contains(label) || (text.length >= 3 && (label.contains(text) || detail.contains(text)))
        }
        return byText.singleOrNull()?.index
    }

    /** A short BUD reply that doesn't go through the engine. */
    private fun reply(text: String, fromVoice: Boolean) {
        val id = nextId++
        append(ChatMessage(id, Sender.BUD, text, now()))
        if (settings.value.speakMode.shouldSpeak(fromVoice)) speechOut.speak(id, text, speechStyle())
    }

    // ---------------------------------------------------------------- push-to-talk

    /** Starts in-app listening. The caller must already hold the microphone permission. */
    // ---------------------------------------------------------------- entry points (Phase 9)

    private val _listenRequests = MutableStateFlow(0)
    /** Counts "start listening" requests from the assistant gesture, the app shortcut and the Quick Settings tile. */
    val listenRequests: StateFlow<Int> = _listenRequests.asStateFlow()
    private var handledListen = 0

    fun requestListen() = _listenRequests.update { it + 1 }

    /** True once per request, so the screen that is showing starts listening exactly once. */
    fun takeListenRequest(n: Int): Boolean {
        if (n <= handledListen) return false
        handledListen = n
        return true
    }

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
        core.update { if (it.orbState == OrbState.LISTENING) it.resting() else it }
    }

    private fun endListening(confidence: Float? = null) {
        _micLevel.value = 0f
        core.update { it.copy(voice = VoiceUiState(onDevice = it.voice.onDevice, lastConfidence = confidence)) }
    }

    private fun onRecognitionFailed(error: RecognitionError) {
        if (error == RecognitionError.NO_MATCH || error == RecognitionError.SPEECH_TIMEOUT) {
            // Not a failure of BUD: show a gentle hint, no chat message.
            core.update { it.resting().copy(statusText = error.message) }
            settleJob?.cancel()
            settleJob = viewModelScope.launch {
                delay(3500)
                core.update { if (!it.isBusy && it.orbState in setOf(OrbState.IDLE, OrbState.WAITING_CONFIRMATION)) it.resting() else it }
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
        core.update { if (it.orbState == OrbState.LISTENING) it.resting() else it }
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

    /**
     * Emergency stop: cancels the running request or plan, listening and speech, and drops any request that
     * is waiting for confirmation, so nothing more can happen until the user asks again.
     */
    fun emergencyStop() {
        runJob?.cancel()
        listenJob?.cancel()
        settleJob?.cancel()
        speechOut.stop()
        _micLevel.value = 0f
        core.value.pendingMessage?.let { resolveCard(it.id, ActionStatus.EXPIRED, note = "Stopped") }
        core.update { s ->
            s.copy(
                isBusy = false, activeTask = null, voice = VoiceUiState(onDevice = s.voice.onDevice),
                orbState = OrbState.IDLE, statusText = "Stopped", lastTask = TaskProgress("Emergency stop", null),
                messages = s.messages.map { if (it.isStreaming) it.copy(isStreaming = false) else it },
            )
        }
        reply("Stopped. Nothing else will run.", fromVoice = false)
    }

    fun clearConversation() {
        core.value.messages.forEach { m ->
            val action = m.card?.action
            if (m.card?.status == ActionStatus.PENDING && action is PendingAction.Confirm) engine.decline(action.token)
        }
        runJob?.cancel()
        settleJob?.cancel()
        listenJob?.cancel()
        speechOut.stop()
        core.value = AssistantUiState()
    }

    // ---------------------------------------------------------------- pipeline

    private fun run(source: Flow<EngineEvent>, retryCommand: String?, fromVoice: Boolean) {
        val replyId = nextId++
        settleJob?.cancel()
        runJob = viewModelScope.launch {
            val reply = StringBuilder()
            var task: TaskProgress? = null
            core.update { it.copy(isBusy = true, lastTask = null) }
            source.collect { event ->
                when (event) {
                    is EngineEvent.Phase -> core.update { it.copy(orbState = event.state, statusText = event.label) }
                    is EngineEvent.Source -> upsertReply(replyId) {
                        it.copy(via = if (event.note == null) event.label else "${event.label} · ${event.note}", isStreaming = true)
                    }
                    is EngineEvent.Progress -> {
                        task = TaskProgress(event.label, event.fraction)
                        core.update { it.copy(orbState = OrbState.EXECUTING, activeTask = task) }
                        upsertReply(replyId) { it.copy(task = task) }
                    }
                    is EngineEvent.Chunk -> {
                        reply.append(event.text)
                        upsertReply(replyId) { it.copy(text = reply.toString(), isStreaming = true) }
                    }
                    is EngineEvent.Completed -> {
                        val done = task?.copy(fraction = 1f, completed = true)
                        upsertReply(replyId) { it.copy(text = reply.toString(), isStreaming = false, task = done, outcome = event.outcome) }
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
                                retryCommand = if (event.retryable) retryCommand else null, task = task?.copy(completed = false),
                            )
                        }
                        core.update { it.copy(isBusy = false, activeTask = null, lastTask = task?.copy(completed = false)) }
                        // A voice user may not be looking at the screen: say what went wrong.
                        if (settings.value.speakMode.shouldSpeak(fromVoice)) speechOut.speak(replyId, event.message, speechStyle())
                        showError()
                    }
                    is EngineEvent.AwaitingUser -> {
                        upsertReply(replyId) { it.copy(text = event.text, isStreaming = false, task = null, card = ActionCard(event.action)) }
                        val status = when (event.action) {
                            is PendingAction.Confirm -> "Waiting for your confirmation"
                            is PendingAction.Choose -> "Waiting for your choice"
                            is PendingAction.Permission -> "Waiting for permission"
                        }
                        core.update {
                            it.copy(isBusy = false, activeTask = null, orbState = OrbState.WAITING_CONFIRMATION, statusText = status)
                        }
                        if (settings.value.speakMode.shouldSpeak(fromVoice)) {
                            val spoken = if (event.action is PendingAction.Confirm) "${event.text} Say yes or no." else event.text
                            speechOut.speak(replyId, spoken, speechStyle())
                        }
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
            core.update { if (it.orbState == from && !it.isBusy) it.resting() else it }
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
        // Whole-utterance answers only, so "send a message to …" is a new request, not a "yes".
        private val YES = Regex("""^(?:yes|yeah|yep|yup|sure|ok|okay|confirm|go ahead|do it|send it|please do|correct)(?:[\s,]+(?:please|go ahead|do it|send it|confirm|thanks))*[.!]?$""")
        private val NO = Regex("""^(?:no|nope|cancel|stop|don't|do not|never ?mind|forget it)(?:[\s,]+(?:thanks|thank you|cancel|it|that|please))*[.!]?$""")

        /** IDLE, or WAITING_CONFIRMATION while a card still needs the user. */
        private fun AssistantUiState.resting(): AssistantUiState =
            if (pendingMessage != null) copy(orbState = OrbState.WAITING_CONFIRMATION, statusText = OrbState.WAITING_CONFIRMATION.statusLabel)
            else copy(orbState = OrbState.IDLE, statusText = OrbState.IDLE.statusLabel)

        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer {
                AssistantViewModel(
                    engine = ToolEngine(RoutedUnderstanding(RulePlanner(), container::serverPlanner), container.tools),
                    speechIn = SpeechInput(context.applicationContext),
                    speechOut = SpeechOutput(context.applicationContext),
                    settingsRepository = container.settingsRepository,
                )
            }
        }
    }
}
