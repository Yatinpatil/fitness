package com.fittrack.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Single numeric value entry (weight, steps, water…). */
@Composable
fun ValueDialog(
    title: String,
    label: String,
    initial: String = "",
    suffix: String? = null,
    decimal: Boolean = true,
    help: String? = null,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (help != null) Muted(help)
                NumberField(text, { text = it }, label, decimal = decimal, suffix = suffix)
            }
        },
        confirmButton = {
            TextButton(enabled = text.toDoubleOrNull() != null, onClick = { text.toDoubleOrNull()?.let(onSave); onDismiss() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
