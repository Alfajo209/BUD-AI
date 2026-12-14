package com.bud.ai.ui.components

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bud.ai.assistant.ActionCard
import com.bud.ai.assistant.ActionStatus
import com.bud.ai.assistant.PendingAction
import com.bud.ai.ui.assistant.AssistantViewModel
import com.bud.ai.ui.theme.BudColors
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme

/** What the cards can do. Permission requests go through Android's own dialog. */
class ActionHandler(
    val onConfirm: (messageId: Long) -> Unit,
    val onDecline: (messageId: Long) -> Unit,
    val onChoose: (messageId: Long, index: Int) -> Unit,
    val onAllow: (messageId: Long, permission: String) -> Unit,
)

@Composable
fun rememberActionHandler(viewModel: AssistantViewModel): ActionHandler {
    val context = LocalContext.current
    val target = remember { mutableStateOf<Long?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        target.value?.let { viewModel.onPermissionResult(it, granted) }
        target.value = null
    }
    return remember(viewModel, launcher) {
        ActionHandler(
            onConfirm = { viewModel.confirmAction(it) },
            onDecline = { viewModel.declineAction(it) },
            onChoose = { id, i -> viewModel.chooseOption(id, i) },
            onAllow = { id, permission ->
                if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                    viewModel.onPermissionResult(id, true)
                } else {
                    target.value = id
                    launcher.launch(permission)
                }
            },
        )
    }
}

/** A confirmation, choice or permission request. Buttons exist only while the request is pending. */
@Composable
fun ActionCardView(
    messageId: Long,
    card: ActionCard,
    enabled: Boolean,
    handler: ActionHandler,
    modifier: Modifier = Modifier,
) {
    val palette = BudTheme.palette
    val pending = card.status == ActionStatus.PENDING
    // Accept-type buttons ignore taps until the card has stayed in place for a moment, so a tap meant for
    // something else (or a layout shift under the finger) can never approve an action.
    val armed = rememberArmed(card.status)
    val border = if (pending) BudColors.Attention.copy(alpha = 0.7f) else palette.outline
    Column(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { armed.moved(it.positionInRoot().y) }
            .clip(BudShape.Card)
            .background(palette.surfaceElevated.copy(alpha = 0.6f))
            .border(1.dp, border, BudShape.Card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val action = card.action) {
            is PendingAction.Confirm -> {
                Header(Icons.Rounded.Shield, if (pending) "Needs your OK · ${action.title}" else action.title)
                action.details.forEach { (label, value) ->
                    Column {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                        Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    }
                }
                if (pending) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { handler.onDecline(messageId) }) { Text("Cancel") }
                        Button(onClick = { if (armed.isArmed()) handler.onConfirm(messageId) }, enabled = enabled) { Text(action.confirmLabel) }
                    }
                }
            }
            is PendingAction.Choose -> {
                if (pending) {
                    action.options.forEachIndexed { i, option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(BudShape.Card)
                                .clickable(enabled = enabled, onClickLabel = "Choose ${option.label}") { if (armed.isArmed()) handler.onChoose(messageId, i) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(option.label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, fontWeight = FontWeight.Medium)
                                option.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary) }
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = palette.textMuted)
                        }
                    }
                    OutlinedButton(onClick = { handler.onDecline(messageId) }) { Text("Cancel") }
                }
            }
            is PendingAction.Permission -> {
                Header(Icons.Rounded.Contacts, "Permission: ${action.label}")
                if (pending) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { handler.onDecline(messageId) }) { Text("Not now") }
                        Button(
                            onClick = { if (armed.isArmed()) handler.onAllow(messageId, action.permission) },
                            enabled = enabled,
                            colors = ButtonDefaults.buttonColors(),
                        ) { Text("Allow ${action.label.lowercase()}") }
                    }
                }
            }
        }
        if (!pending) Resolution(card)
    }
}

/** Tracks when the card last appeared or moved on screen. */
private class ArmState {
    private var lastY = Float.NaN
    private var since = 0L

    fun moved(y: Float) {
        if (y != lastY) {
            lastY = y
            since = android.os.SystemClock.uptimeMillis()
        }
    }

    fun isArmed(): Boolean = since != 0L && android.os.SystemClock.uptimeMillis() - since >= ARM_DELAY_MS

    companion object {
        const val ARM_DELAY_MS = 600L
    }
}

@Composable
private fun rememberArmed(key: Any): ArmState = remember(key) { ArmState() }

@Composable
private fun Header(icon: ImageVector, text: String) {
    val palette = BudTheme.palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = BudColors.Attention, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
    }
}

@Composable
private fun Resolution(card: ActionCard) {
    val palette = BudTheme.palette
    val accepted = card.status == ActionStatus.ACCEPTED
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (accepted) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
            null,
            tint = if (accepted) palette.success else palette.textMuted,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        val text = card.note ?: when (card.status) {
            ActionStatus.ACCEPTED -> "Done"
            ActionStatus.DECLINED, ActionStatus.EXPIRED -> "Cancelled"
            ActionStatus.PENDING -> ""
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
    }
}
