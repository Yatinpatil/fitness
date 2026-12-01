package com.fittrack.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fittrack.data.coach.LlmProvider
import com.fittrack.ui.components.Muted

/**
 * Asked once per AI provider, before the first message or photo goes to it. The coach sends health and fitness data
 * (some of it may come from Health Connect) to a third party the person picked, so it needs a clear, separate yes.
 */
@Composable
fun CoachConsentDialog(provider: LlmProvider, photo: Boolean, onAgree: () -> Unit, onDismiss: () -> Unit) {
    val who = if (provider == LlmProvider.CUSTOM) "the server you set up" else provider.label
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send your data to $who?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (photo) "To estimate this meal, FitNiti sends the photo, your note and the food list to $who."
                    else "To answer, FitNiti sends $who your message plus a summary of your data: goals, schedule, equipment and " +
                        "restrictions, your plan, recent workouts and activity, steps, sleep, weight, check-ins, goals, water and food log. " +
                        "Some of these readings may come from Health Connect.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Muted(
                    "It goes straight from your phone to $who using your own API key, only when you send something. Your name isn't sent. " +
                        "$who's own privacy terms apply to what it receives. FitNiti's developer never sees it. " +
                        "You can turn the coach off any time in coach settings.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { Button(onClick = { onAgree(); onDismiss() }) { Text("Agree and send") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
