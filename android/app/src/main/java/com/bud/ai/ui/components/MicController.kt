package com.bud.ai.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.bud.ai.ui.assistant.AssistantViewModel

/** Push-to-talk actions shared by every screen with a microphone. */
class MicController(
    /** Mic button: stop if listening, otherwise interrupt any speech and start listening. */
    val onMic: () -> Unit,
    /** Orb tap: stop speaking if BUD is talking, otherwise behave like the mic button. */
    val onOrbTap: () -> Unit,
)

fun Context.hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun rememberMicController(viewModel: AssistantViewModel): MicController {
    val context = LocalContext.current
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }

    // Fallback for phones without an in-app recogniser: the Stage 1 system pop-up.
    val popup = rememberVoiceInput(
        onListening = viewModel::onPopupListeningStarted,
        onResult = viewModel::onPopupResult,
        onCancelled = viewModel::onPopupListeningEnded,
        onUnavailable = viewModel::onVoiceUnavailable,
    )

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.startListening()
        } else {
            val activity = context.findActivity()
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (canAskAgain) viewModel.onMicrophonePermissionDenied() else showSettingsDialog = true
        }
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Microphone access is off") },
            text = {
                Text(
                    "BUD needs the microphone to hear you. It only listens while you're using push-to-talk and " +
                        "never stores audio. Turn on Microphone in BUD's app permissions.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSettingsDialog = false
                    context.openAppSettings()
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Not now") } },
        )
    }

    return remember(viewModel, popup) {
        val listen = {
            val state = viewModel.uiState.value
            when {
                state.voice.listening -> viewModel.stopListening()
                state.isBusy -> Unit
                !viewModel.recognitionAvailability().any -> popup()
                context.hasMicPermission() -> {
                    viewModel.stopSpeaking()
                    viewModel.startListening()
                }
                else -> {
                    viewModel.stopSpeaking()
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
        MicController(
            onMic = listen,
            onOrbTap = {
                val state = viewModel.uiState.value
                val speaking = state.speakingMessageId != null && !state.voice.listening
                if (speaking) viewModel.stopSpeaking() else listen()
            },
        )
    }
}
