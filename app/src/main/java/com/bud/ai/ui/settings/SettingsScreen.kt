package com.bud.ai.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bud.ai.AppContainer
import com.bud.ai.BuildConfig
import com.bud.ai.data.preferences.ThemeMode
import com.bud.ai.ui.assistant.AssistantViewModel
import com.bud.ai.ui.components.BUD_TAGLINE
import com.bud.ai.ui.components.BudBrand
import com.bud.ai.ui.components.BudTopBar
import com.bud.ai.ui.components.ComingLaterTag
import com.bud.ai.ui.components.GlassPanel
import com.bud.ai.ui.components.VerticalSpace
import com.bud.ai.ui.theme.BudTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable

@Composable
fun SettingsScreen(
    container: AppContainer,
    assistant: AssistantViewModel,
    onBack: () -> Unit,
    onOpenThemeStudio: () -> Unit,
) {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container, context))
    val theme by vm.theme.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val assistantState by assistant.uiState.collectAsStateWithLifecycle()
    val palette = BudTheme.palette
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        BudTopBar(title = "Settings", onBack = onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsSection(Icons.Rounded.Tune, "Appearance") {
                    Text("Theme", style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                    VerticalSpace(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = theme.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = { Text(mode.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    labelColor = palette.textSecondary,
                                    selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                                    selectedLabelColor = palette.textPrimary,
                                ),
                            )
                        }
                    }
                    Divider()
                    SwitchRow("Animations", "Orb motion, twinkling stars and transitions", theme.animationsEnabled, vm::setAnimations)
                }
            }
            item {
                SettingsSection(Icons.Rounded.Palette, "Theme Studio") {
                    NavRow("Open Theme Studio", "Wallpaper, accent colour, text size, orb style, stars", onOpenThemeStudio)
                }
            }
            item {
                SettingsSection(Icons.Rounded.Memory, "AI configuration") {
                    InfoRow("Active engine", "On-device command engine")
                    Text(
                        "Runs entirely on this phone. It understands device commands: time, date, battery, storage, " +
                            "flashlight, camera, Wi-Fi and Bluetooth settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                    Divider()
                    ComingLaterRow("AI language model", "Open-ended conversation and reasoning")
                    ComingLaterRow("Model & API selection", "Choose on-device or cloud models")
                }
            }
            item {
                SettingsSection(Icons.Rounded.RecordVoiceOver, "Voice") {
                    SwitchRow(
                        "Speak responses",
                        if (assistantState.ttsAvailable) "Read BUD's replies aloud" else "No text-to-speech engine is ready on this device",
                        settings.speakResponses,
                        vm::setSpeakResponses,
                        enabled = assistantState.ttsAvailable,
                    )
                    SpeechRateRow(settings.speechRate, enabled = assistantState.ttsAvailable, onChange = vm::setSpeechRate)
                    Divider()
                    InfoRow("Voice input", if (vm.capabilities.speechRecognizer) "System speech recogniser" else "Not available on this device")
                    ComingLaterRow("Wake word", "Hands-free \"Hey BUD\"")
                }
            }
            item {
                SettingsSection(Icons.Rounded.Security, "Permissions") {
                    Text(
                        "BUD currently requests no runtime permissions. Voice input uses your phone's speech recogniser, " +
                            "and the flashlight uses the torch API without camera access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                    VerticalSpace(10.dp)
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text("Open Android app settings") }
                }
            }
            item {
                SettingsSection(Icons.Rounded.Lock, "Privacy") {
                    Text(
                        "Commands are processed on this device. Conversations are kept in memory only and are cleared when BUD " +
                            "is closed. Theme and settings choices are stored locally. Nothing is sent to a server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                    VerticalSpace(10.dp)
                    OutlinedButton(onClick = { confirmClear = true }, enabled = assistantState.messages.isNotEmpty()) {
                        Text("Clear conversation now")
                    }
                }
            }
            item {
                SettingsSection(Icons.Rounded.Devices, "Device integrations") {
                    InfoRow("Flashlight", if (vm.capabilities.flashlight) "Available" else "Not available")
                    InfoRow("Battery & storage status", "Available")
                    InfoRow("Camera, Wi-Fi & Bluetooth shortcuts", "Available")
                    Divider()
                    ComingLaterRow("Calls & messages", "Place calls and send texts by voice")
                    ComingLaterRow("App control", "Open and operate other apps")
                }
            }
            item {
                SettingsSection(Icons.Rounded.Forum, "Conversation") {
                    SwitchRow("Show timestamps", "Display the time on each message", settings.showTimestamps, vm::setShowTimestamps)
                    ComingLaterRow("Save history", "Keep conversations across restarts")
                }
            }
            item {
                SettingsSection(Icons.Rounded.Info, "About BUD AI") {
                    BudBrand(logoSize = 40.dp, showTagline = false)
                    VerticalSpace(8.dp)
                    Text(BUD_TAGLINE, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                    VerticalSpace(8.dp)
                    InfoRow("Version", BuildConfig.VERSION_NAME)
                    InfoRow("Build", "Stage 1 — interface & design system")
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear conversation?") },
            text = { Text("This removes all messages from this session.") },
            confirmButton = {
                TextButton(onClick = {
                    assistant.clearConversation()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettingsSection(icon: ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = BudTheme.palette
    GlassPanel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(palette.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = palette.accentText, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
        }
        VerticalSpace(12.dp)
        content()
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = 10.dp), color = BudTheme.palette.outline)

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val palette = BudTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) palette.textPrimary else palette.textMuted)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun SpeechRateRow(rate: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val palette = BudTheme.palette
    var local by remember { mutableFloatStateOf(rate) }
    LaunchedEffect(rate) { local = rate }
    Column(Modifier.padding(top = 4.dp)) {
        Row {
            Text("Speech rate", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (enabled) palette.textPrimary else palette.textMuted)
            Text("%.1f×".format(local), style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = 0.5f..2f,
            steps = 14,
            enabled = enabled,
        )
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = BudTheme.palette
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.textMuted)
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    val palette = BudTheme.palette
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
    }
}

/** A planned feature. Shown disabled, never as a working control. */
@Composable
private fun ComingLaterRow(title: String, subtitle: String) {
    val palette = BudTheme.palette
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = palette.textMuted)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
        }
        Spacer(Modifier.width(12.dp))
        ComingLaterTag()
    }
}
