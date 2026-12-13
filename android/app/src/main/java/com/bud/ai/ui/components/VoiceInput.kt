package com.bud.ai.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Voice input through the device's speech recogniser (no microphone permission needed by BUD).
 * Returns a function that starts listening.
 */
@Composable
fun rememberVoiceInput(
    onListening: () -> Unit,
    onResult: (String) -> Unit,
    onCancelled: () -> Unit,
    onUnavailable: () -> Unit,
): () -> Unit {
    val listening by rememberUpdatedState(onListening)
    val unavailable by rememberUpdatedState(onUnavailable)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) onResult(text) else onCancelled()
    }
    return remember(launcher) {
        {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to BUD")
            try {
                launcher.launch(intent)
                listening()
            } catch (e: ActivityNotFoundException) {
                unavailable()
            }
        }
    }
}
