package com.bud.ai.ui.conversation

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bud.ai.assistant.ChatMessage
import com.bud.ai.assistant.Sender
import com.bud.ai.assistant.TaskProgress
import com.bud.ai.tools.Outcome
import com.bud.ai.ui.components.ActionCardView
import com.bud.ai.ui.components.ActionHandler
import com.bud.ai.ui.components.BudLogo
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun MessageBubble(
    message: ChatMessage,
    showTimestamp: Boolean,
    isSpeaking: Boolean,
    canSpeak: Boolean,
    retryEnabled: Boolean,
    onToggleSpeak: () -> Unit,
    onRetry: () -> Unit,
    actions: ActionHandler? = null,
    actionsEnabled: Boolean = true,
) {
    val palette = BudTheme.palette
    val time = remember(message.timestamp) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.timestamp)) }

    if (message.sender == Sender.USER) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Text(
                message.text,
                Modifier
                    .widthIn(max = 300.dp)
                    .clip(BudShape.UserBubble)
                    .background(palette.userBubble)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onAccent,
            )
            if (showTimestamp) {
                Text(time, Modifier.padding(top = 4.dp, end = 6.dp), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            }
        }
        return
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        BudLogo(Modifier.padding(top = 6.dp), size = 26.dp, glow = false)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = 310.dp)) {
            Column(
                Modifier
                    .clip(BudShape.BudBubble)
                    .background(if (message.isError) palette.error.copy(alpha = 0.12f) else palette.budBubble)
                    .border(1.dp, if (message.isError) palette.error.copy(alpha = 0.5f) else palette.outline, BudShape.BudBubble)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                message.task?.let { TaskRow(it, failed = message.isError) }
                if (message.isError) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = "Error", tint = palette.error, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(message.text, style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                    }
                } else if (message.text.isNotEmpty()) {
                    Text(
                        buildAnnotatedString {
                            append(message.text)
                            if (message.isStreaming) withStyle(SpanStyle(color = palette.accentText)) { append(" ▍") }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textPrimary,
                    )
                }
                val card = message.card
                if (card != null && actions != null) {
                    ActionCardView(message.id, card, actionsEnabled, actions, Modifier.padding(top = 10.dp))
                }
                message.via?.let {
                    Text(it, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (showTimestamp) {
                    Text(time, Modifier.padding(start = 6.dp, end = 4.dp), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                }
                when (message.outcome) {
                    Outcome.VERIFIED -> OutcomeTag("Checked")
                    Outcome.HANDED_OFF -> OutcomeTag("Finish in the opened app")
                    else -> Unit
                }
                if (message.isError && message.retryCommand != null) {
                    TextButton(onClick = onRetry, enabled = retryEnabled) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Retry")
                    }
                }
                if (!message.isError && !message.isStreaming && message.text.isNotEmpty() && canSpeak) {
                    IconButton(onClick = onToggleSpeak, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop speaking" else "Read aloud",
                            tint = if (isSpeaking) palette.accentText else palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeTag(text: String) {
    Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, color = BudTheme.palette.textMuted)
}

@Composable
private fun TaskRow(task: TaskProgress, failed: Boolean) {
    val palette = BudTheme.palette
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                task.completed -> Icon(Icons.Rounded.CheckCircle, null, tint = palette.success, modifier = Modifier.size(14.dp))
                failed -> Icon(Icons.Rounded.ErrorOutline, null, tint = palette.error, modifier = Modifier.size(14.dp))
                else -> Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accentText))
            }
            Spacer(Modifier.width(6.dp))
            Text(task.label, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        }
        if (!task.completed && !failed) {
            Spacer(Modifier.size(6.dp))
            val fraction = task.fraction
            if (fraction == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(BudShape.Pill))
            } else {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().clip(BudShape.Pill))
            }
        }
    }
}

/** Shown while BUD is thinking, before the first reply text arrives. */
@Composable
fun TypingIndicator(label: String) {
    val palette = BudTheme.palette
    val animate = BudTheme.prefs.animationsEnabled
    val transition = if (animate) rememberInfiniteTransition(label = "typing") else null
    val phase = transition?.animateFloat(0f, 3f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "dots")
    Row(verticalAlignment = Alignment.CenterVertically) {
        BudLogo(size = 26.dp, glow = false)
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .clip(BudShape.BudBubble)
                .background(palette.budBubble)
                .border(1.dp, palette.outline, BudShape.BudBubble)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { i ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(7.dp)
                        .graphicsLayer {
                            val p = phase?.value ?: i.toFloat()
                            val d = ((p - i + 3f) % 3f)
                            alpha = if (d < 1f) 1f else 0.35f
                            translationY = if (d < 1f) -3.dp.toPx() * (1f - kotlin.math.abs(d - 0.5f) * 2f) else 0f
                        }
                        .clip(CircleShape)
                        .background(palette.accentText),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
        }
    }
}

/** The user's words as they are recognised, before they are sent. */
@Composable
fun LiveUserBubble(partial: String, onCancel: () -> Unit) {
    val palette = BudTheme.palette
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text(
            partial.ifEmpty { "Listening…" },
            Modifier
                .widthIn(max = 300.dp)
                .clip(BudShape.UserBubble)
                .background(palette.userBubble.copy(alpha = 0.35f))
                .border(1.dp, palette.userBubble, BudShape.UserBubble)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            style = MaterialTheme.typography.bodyLarge.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
            color = palette.textPrimary,
        )
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}
