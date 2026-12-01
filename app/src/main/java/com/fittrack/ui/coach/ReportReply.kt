package com.fittrack.ui.coach

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fittrack.BuildConfig
import com.fittrack.data.coach.ReplyReporter
import com.fittrack.data.db.CoachMessageEntity
import com.fittrack.ui.components.Muted
import kotlinx.coroutines.launch

private val reasons = listOf("Harmful or unsafe advice", "Offensive or inappropriate", "Wrong or made up", "Something else")

/** Report a coach reply. [onDone] gets a short message for a snackbar. */
@Composable
fun ReportReplyDialog(m: CoachMessageEntity, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(reasons.first()) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val details = "app ${BuildConfig.VERSION_NAME} · model ${m.model ?: "?"} · prompt ${m.promptVersion ?: "?"} · ${m.createdAt}"

    fun emailDraft() {
        val body = "Reason: $reason\n\nNote: ${note.ifBlank { "-" }}\n\nReply:\n${m.text.take(4000)}\n\n$details"
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(ReplyReporter.email))
            .putExtra(Intent.EXTRA_SUBJECT, "FitNiti coach reply report: $reason")
            .putExtra(Intent.EXTRA_TEXT, body)
        try {
            context.startActivity(intent)
            onDone("Your email app has the report ready to send.")
        } catch (e: ActivityNotFoundException) {
            onDone("No email app found. Please write to ${ReplyReporter.email}.")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report this reply") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                reasons.forEach { r ->
                    Row(Modifier.fillMaxWidth().clickable { reason = r }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Text(r, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(note, { note = it }, label = { Text("What was wrong? (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
                Spacer(Modifier.height(6.dp))
                Muted(
                    "Sends this reply, the reason and your note to FitNiti's developer" +
                        (if (ReplyReporter.inApp) "" else " by email") + ", to improve the coach's instructions. Nothing else from the app is included.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(enabled = !sending, onClick = {
                if (!ReplyReporter.inApp) { emailDraft(); onDismiss(); return@Button }
                sending = true
                scope.launch {
                    val ok = ReplyReporter.send(reason, m.text, details, note)
                    sending = false
                    if (ok) onDone("Report sent. Thank you.") else emailDraft()
                    onDismiss()
                }
            }) { Text(if (sending) "Sending…" else "Send report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
