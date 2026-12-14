package com.bud.ai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bud.ai.assistant.OrbState
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme
import androidx.compose.ui.graphics.Color

/** Translucent panel that keeps text readable over the cosmic background. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = BudShape.Panel,
    onClick: (() -> Unit)? = null,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = BudTheme.palette
    Column(
        modifier
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.outline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun BudTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = BudTheme.palette
    Row(
        modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
        }
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = palette.textPrimary, maxLines = 1)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

/** Small pill showing the assistant's live status. */
@Composable
fun StatusPill(state: OrbState, text: String, modifier: Modifier = Modifier) {
    val palette = BudTheme.palette
    val dot = when (state) {
        OrbState.ERROR -> palette.error
        OrbState.SUCCESS -> palette.success
        OrbState.WAITING_CONFIRMATION -> com.bud.ai.ui.theme.BudColors.Attention
        OrbState.IDLE -> palette.textMuted
        else -> palette.accentText
    }
    Row(
        modifier
            .clip(BudShape.Pill)
            .background(palette.surface)
            .border(1.dp, palette.outline, BudShape.Pill)
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Marks a setting that is not functional yet. */
@Composable
fun ComingLaterTag(modifier: Modifier = Modifier) {
    val palette = BudTheme.palette
    Text(
        "Coming later",
        modifier
            .clip(BudShape.Pill)
            .background(palette.textMuted.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
    )
}

@Composable
fun MicButton(listening: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val palette = BudTheme.palette
    val animate = BudTheme.prefs.animationsEnabled && listening
    val pulse = if (animate) {
        rememberInfiniteTransition(label = "mic").animateFloat(
            1f, 1.35f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "micPulse",
        )
    } else {
        null
    }
    Box(modifier.size(58.dp), contentAlignment = Alignment.Center) {
        if (listening) {
            Box(
                Modifier
                    .size(58.dp)
                    .graphicsLayer {
                        val p = pulse?.value ?: 1.2f
                        scaleX = p
                        scaleY = p
                        alpha = (1.35f - p) / 0.35f * 0.6f
                    }
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = 0.5f)),
            )
        }
        Box(
            Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(lerp(palette.accent, Color.White, 0.18f), palette.accent)),
                    alpha = if (enabled) 1f else 0.4f,
                )
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = if (listening) "Stop listening" else "Speak to BUD" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(26.dp))
        }
    }
}

/** Text command field + send + microphone. */
@Composable
fun CommandInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    listening: Boolean = false,
) {
    val palette = BudTheme.palette
    val canSend = enabled && value.isNotBlank()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Close the keyboard on send so BUD's reply (and any confirmation card) appears in its final
    // position instead of jumping when the keyboard closes later.
    val send = {
        focusManager.clearFocus()
        onSend()
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 54.dp)
                .clip(BudShape.Pill)
                .background(palette.surface)
                .border(1.dp, palette.outline, BudShape.Pill)
                .padding(start = 20.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                if (value.isEmpty()) {
                    Text(
                        if (enabled) "Ask BUD or type a command" else "BUD is working…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textMuted,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Command input" },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                    cursorBrush = SolidColor(palette.accentText),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) send() }),
                )
            }
            AnimatedVisibility(value.isNotBlank(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                IconButton(onClick = send, enabled = canSend) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send",
                        tint = if (canSend) palette.accentText else palette.textMuted,
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        MicButton(listening = listening, onClick = onMic, enabled = enabled)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = 4.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = BudTheme.palette.textMuted,
    )
}

@Composable
fun VerticalSpace(height: androidx.compose.ui.unit.Dp) = Spacer(Modifier.height(height))
