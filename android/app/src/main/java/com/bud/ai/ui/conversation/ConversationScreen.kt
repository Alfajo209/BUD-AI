package com.bud.ai.ui.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bud.ai.assistant.OrbState
import com.bud.ai.assistant.Sender
import com.bud.ai.ui.assistant.AssistantViewModel
import com.bud.ai.ui.components.AiOrb
import com.bud.ai.ui.components.BUD_TAGLINE
import com.bud.ai.ui.components.BudLogo
import com.bud.ai.ui.components.BudTopBar
import com.bud.ai.ui.components.CommandInputBar
import com.bud.ai.ui.components.VerticalSpace
import com.bud.ai.ui.components.rememberActionHandler
import com.bud.ai.ui.components.rememberMicController
import androidx.compose.foundation.clickable
import com.bud.ai.ui.theme.BudTheme

private val suggestions = listOf("Help", "Open YouTube", "Set a timer for 5 minutes", "Remind me to drink water in 1 hour", "Battery status")

@Composable
fun ConversationScreen(viewModel: AssistantViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val palette = BudTheme.palette
    val listState = rememberLazyListState()
    val mic = rememberMicController(viewModel)
    val actions = rememberActionHandler(viewModel)
    val listenRequest by viewModel.listenRequests.collectAsStateWithLifecycle()
    LaunchedEffect(listenRequest) {
        if (viewModel.takeListenRequest(listenRequest) && !viewModel.uiState.value.voice.listening) mic.onMic()
    }
    val showTyping = state.isBusy && state.messages.lastOrNull()?.sender == Sender.USER
    val showLive = state.voice.listening
    val itemCount = state.messages.size + (if (showTyping) 1 else 0) + (if (showLive) 1 else 0)

    // Keep the newest message (including streamed text) in view.
    LaunchedEffect(itemCount, state.messages.lastOrNull()?.text?.length, state.messages.lastOrNull()?.card, state.voice.partial.length) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        BudTopBar(
            title = "Conversation",
            subtitle = state.statusText,
            onBack = onBack,
            leading = {
                AiOrb(
                    state.orbState,
                    Modifier.size(40.dp).clickable(onClickLabel = "Speak to BUD", onClick = mic.onOrbTap),
                    progress = state.activeTask?.fraction,
                    level = { viewModel.micLevel.value },
                )
            },
            actions = {
                if (state.isBusy || state.pendingMessage != null) {
                    IconButton(onClick = viewModel::emergencyStop) {
                        Icon(androidx.compose.material.icons.Icons.Rounded.StopCircle, contentDescription = "Emergency stop", tint = palette.error)
                    }
                }
                if (state.messages.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear conversation", tint = palette.textSecondary)
                    }
                }
            },
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty() && !showLive) {
                EmptyConversation(onSuggestion = viewModel::submit, enabled = !state.isBusy)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            showTimestamp = state.settings.showTimestamps,
                            isSpeaking = state.speakingMessageId == message.id,
                            canSpeak = state.ttsAvailable,
                            retryEnabled = !state.isBusy,
                            onToggleSpeak = { viewModel.toggleSpeak(message.id) },
                            onRetry = { viewModel.retry(message.id) },
                            actions = actions,
                            actionsEnabled = !state.isBusy,
                        )
                    }
                    if (showTyping) {
                        item(key = "typing") { TypingIndicator(state.statusText) }
                    }
                    if (showLive) {
                        item(key = "live") { LiveUserBubble(state.voice.partial, onCancel = viewModel::cancelListening) }
                    }
                }
            }
        }

        CommandInputBar(
            value = input,
            onValueChange = { input = it },
            onSend = {
                viewModel.submit(input)
                input = ""
            },
            onMic = mic.onMic,
            enabled = !state.isBusy,
            listening = state.orbState == OrbState.LISTENING,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear conversation?") },
            text = { Text("This removes all messages from this session.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearConversation()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyConversation(onSuggestion: (String) -> Unit, enabled: Boolean) {
    val palette = BudTheme.palette
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BudLogo(size = 64.dp)
        VerticalSpace(16.dp)
        Text("How can I help?", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
        VerticalSpace(6.dp)
        Text(BUD_TAGLINE, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary, textAlign = TextAlign.Center)
        VerticalSpace(24.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            suggestions.forEach { s ->
                AssistChip(
                    onClick = { onSuggestion(s) },
                    enabled = enabled,
                    label = { Text(s) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = palette.surface, labelColor = palette.textPrimary),
                    border = AssistChipDefaults.assistChipBorder(enabled = enabled, borderColor = palette.outline),
                )
            }
        }
    }
}
