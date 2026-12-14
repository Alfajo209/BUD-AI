package com.bud.ai.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bud.ai.assistant.OrbState
import com.bud.ai.ui.assistant.AssistantUiState
import com.bud.ai.ui.assistant.AssistantViewModel
import com.bud.ai.ui.components.AiOrb
import com.bud.ai.ui.components.BUD_TAGLINE
import com.bud.ai.ui.components.BudBrand
import com.bud.ai.ui.components.CommandInputBar
import com.bud.ai.ui.components.GlassPanel
import com.bud.ai.ui.components.StatusPill
import com.bud.ai.ui.components.VerticalSpace
import com.bud.ai.ui.components.ActionCardView
import com.bud.ai.ui.components.rememberActionHandler
import com.bud.ai.ui.components.rememberMicController
import com.bud.ai.ui.assistant.VoiceUiState
import androidx.compose.material3.TextButton
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme

private data class QuickAction(val label: String, val icon: ImageVector, val command: String)

private val quickActions = listOf(
    QuickAction("Flashlight", Icons.Rounded.FlashlightOn, "Toggle the flashlight"),
    QuickAction("Battery", Icons.Rounded.BatteryChargingFull, "Battery status"),
    QuickAction("Wi-Fi", Icons.Rounded.Wifi, "Open Wi-Fi settings"),
    QuickAction("Camera", Icons.Rounded.PhotoCamera, "Open the camera"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: AssistantViewModel,
    onOpenConversation: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCapabilities: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val palette = BudTheme.palette
    val mic = rememberMicController(viewModel)
    val actions = rememberActionHandler(viewModel)
    val listenRequest by viewModel.listenRequests.collectAsStateWithLifecycle()
    LaunchedEffect(listenRequest) {
        if (viewModel.takeListenRequest(listenRequest) && !viewModel.uiState.value.voice.listening) mic.onMic()
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        // 1–2. Branding + settings / conversation shortcuts.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BudBrand(Modifier.weight(1f))
            IconButton(onClick = onOpenCapabilities) {
                Icon(Icons.Rounded.Widgets, contentDescription = "What BUD can do", tint = palette.textPrimary)
            }
            IconButton(onClick = onOpenConversation) {
                Icon(Icons.Rounded.Forum, contentDescription = "Open conversation", tint = palette.textPrimary)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = palette.textPrimary)
            }
        }
        VerticalSpace(10.dp)
        // 3. Assistant status.
        StatusPill(state.orbState, state.statusText, Modifier.align(Alignment.CenterHorizontally))

        // 4. Central orb — sized to whatever space the screen leaves.
        // Orb + status area share the space above the input. The status/card area may use up to 75% and
        // scrolls beyond that; the orb takes whatever is left. The input bar is outside, so it is always visible.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val areaHeight = maxHeight
        Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val orbSize = minOf(maxWidth * 0.86f, maxHeight * 0.95f)
            AiOrb(
                state = state.orbState,
                progress = state.activeTask?.fraction,
                level = { viewModel.micLevel.value },
                modifier = Modifier
                    .size(orbSize)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !state.isBusy || state.speakingMessageId != null,
                        onClickLabel = if (state.speakingMessageId != null) "Stop speaking" else "Speak to BUD",
                        onClick = mic.onOrbTap,
                    ),
            )
        }
        // While typing, the keyboard takes half the screen: drop the extras so the input never leaves the screen.
        val typing = WindowInsets.isImeVisible
        // Cards can be tall (a message preview): this area scrolls instead of pushing the input off screen.
        Column(Modifier.heightIn(max = areaHeight * 0.75f).verticalScroll(rememberScrollState())) {
        if (!typing) {
            Text(
                BUD_TAGLINE,
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
            )
            VerticalSpace(14.dp)
        }

        // 8–9. Task execution status + conversation access.
        val pending = state.pendingMessage
        if (state.voice.listening) {
            LiveTranscriptCard(state.voice, onCancel = viewModel::cancelListening)
        } else if (pending != null) {
            GlassPanel(Modifier.fillMaxWidth(), shape = BudShape.Card, contentPadding = PaddingValues(12.dp)) {
                Text(pending.text, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                VerticalSpace(8.dp)
                ActionCardView(pending.id, pending.card!!, enabled = !state.isBusy, handler = actions)
            }
        } else {
            TaskStatusCard(state, onOpenConversation, onStop = viewModel::emergencyStop)
        }
        VerticalSpace(12.dp)

        // 8. Quick actions.
        if (!typing) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                quickActions.forEach { action ->
                    QuickActionTile(action, enabled = !state.isBusy, modifier = Modifier.weight(1f)) {
                        viewModel.submit(action.command)
                    }
                }
            }
            VerticalSpace(12.dp)
        }
        }
        }
        }

        // 5–6. Microphone + text command input.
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
        )
        VerticalSpace(12.dp)
    }
}

@Composable
private fun TaskStatusCard(state: AssistantUiState, onOpenConversation: () -> Unit, onStop: () -> Unit) {
    val palette = BudTheme.palette
    GlassPanel(
        Modifier.fillMaxWidth().heightIn(min = 76.dp),
        shape = BudShape.Card,
        onClick = onOpenConversation,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val active = state.activeTask
        val last = state.lastBudMessage
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                when {
                    active != null -> {
                        Text("Executing", style = MaterialTheme.typography.labelMedium, color = palette.accentText)
                        Text(active.label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 1)
                        VerticalSpace(8.dp)
                        val fraction = active.fraction
                        if (fraction == null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().clip(BudShape.Pill))
                        } else {
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().clip(BudShape.Pill))
                        }
                    }
                    state.isBusy -> {
                        Text("Working", style = MaterialTheme.typography.labelMedium, color = palette.accentText)
                        Text(state.statusText, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 1)
                    }
                    last != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val task = state.lastTask
                            if (last.isError) {
                                Icon(Icons.Rounded.ErrorOutline, null, tint = palette.error, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                            } else if (task?.completed == true) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = palette.success, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                task?.label ?: "Last reply",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                maxLines = 1,
                            )
                        }
                        Text(
                            last.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    else -> {
                        Text("Start a conversation", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text(
                            "Tap the mic or orb, type a command, or try a quick action.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            if (state.isBusy) {
                TextButton(onClick = onStop) { Text("Stop", color = palette.error) }
            } else {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.textMuted)
            }
        }
    }
}

@Composable
private fun QuickActionTile(action: QuickAction, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = BudTheme.palette
    GlassPanel(
        modifier,
        shape = BudShape.Card,
        onClick = if (enabled) onClick else null,
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 4.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = if (enabled) 0.18f else 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon, contentDescription = null, tint = if (enabled) palette.accentText else palette.textMuted, modifier = Modifier.size(20.dp))
        }
        VerticalSpace(6.dp)
        Text(
            action.label,
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) palette.textPrimary else palette.textMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** Shows what BUD is hearing while push-to-talk is active. */
@Composable
private fun LiveTranscriptCard(voice: VoiceUiState, onCancel: () -> Unit) {
    val palette = BudTheme.palette
    GlassPanel(
        Modifier.fillMaxWidth().heightIn(min = 76.dp),
        shape = BudShape.Card,
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (voice.onDevice) {
                        true -> "Listening · on-device"
                        false -> "Listening"
                        null -> "Starting microphone…"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentText,
                )
                Text(
                    voice.partial.ifEmpty { "Speak now. Tap the mic when you're done." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (voice.partial.isEmpty()) palette.textSecondary else palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
