package com.bud.ai.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bud.ai.data.server.ServerState
import com.bud.ai.ui.theme.BudTheme

/** Result of the last pairing / connection test, shown under the controls. */
sealed interface ServerCheck {
    data object Idle : ServerCheck
    data object Checking : ServerCheck
    data class Ok(val message: String) : ServerCheck
    data class Problem(val message: String) : ServerCheck
}

/** "BUD server" controls: pair with a code, test, switch on/off, forget. Every control does real work. */
@Composable
fun ColumnScope.ServerSettings(
    state: ServerState,
    check: ServerCheck,
    onPair: (String) -> Unit,
    onTest: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onForget: () -> Unit,
) {
    val palette = BudTheme.palette
    val config = state.config
    Text("BUD server", style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
    Text(
        "Your own computer can run the BUD model. When paired, the text of each request (never audio) goes only to " +
            "that server over an encrypted connection that trusts exactly its certificate. If it can't be reached, " +
            "the phone understands the request itself.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
    )
    Spacer(Modifier.height(8.dp))
    if (config == null) {
        var code by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text("Pairing code") },
            placeholder = { Text("bud1:https://…") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "On the server, run  python -m budserver setup  and enter the code it prints.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onPair(code) }, enabled = code.isNotBlank() && check != ServerCheck.Checking) { Text("Pair") }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Paired with ${config.display}",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = state.enabled, onCheckedChange = onEnabled)
        }
        Text(
            if (state.enabled) "Requests go to the server first" else "Switched off: everything is understood on the phone",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTest, enabled = check != ServerCheck.Checking) { Text("Test connection") }
            TextButton(onClick = onForget) { Text("Forget server", color = palette.error) }
        }
    }
    when (check) {
        ServerCheck.Idle -> Unit
        ServerCheck.Checking -> Text("Checking…", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        is ServerCheck.Ok -> Text(check.message, style = MaterialTheme.typography.bodySmall, color = palette.success)
        is ServerCheck.Problem -> Text(check.message, style = MaterialTheme.typography.bodySmall, color = palette.error)
    }
}
