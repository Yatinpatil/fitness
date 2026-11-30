package com.fittrack.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.UnitSystem
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.DatePickerDialogField
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.TimePickerDialog
import com.fittrack.ui.profile.FieldLabel
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.train.dateLabel
import java.time.LocalDateTime
import java.time.ZoneId

private val loggable = ActivityType.entries.filter { it != ActivityType.MOVEMENT_BREAK }

@Composable
fun LogActivityDialog(
    unit: UnitSystem,
    initialType: ActivityType = ActivityType.WALK,
    initialMinutes: Int = 30,
    existing: ActivityLogEntity? = null,
    onSave: (ActivityLogEntity) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
) {
    val zone = ZoneId.systemDefault()
    val startInit = existing?.startAt?.atZone(zone)?.toLocalDateTime() ?: LocalDateTime.now().minusMinutes(initialMinutes.toLong())
    var type by remember { mutableStateOf(existing?.type ?: initialType) }
    var minutes by remember { mutableStateOf(((existing?.durationSec ?: (initialMinutes * 60)) / 60).toString()) }
    var distance by remember { mutableStateOf(existing?.distanceM?.let { Units.num(Units.metersToDisplay(it, unit), 2) } ?: "") }
    var date by remember { mutableStateOf(startInit.toLocalDate()) }
    var time by remember { mutableStateOf(startInit.toLocalTime().withSecond(0).withNano(0)) }
    var intensity by remember { mutableStateOf(existing?.intensity ?: Intensity.MODERATE) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: if (existing == null) "Log activity" else "Edit activity") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ChipSelector(loggable, setOf(type), { it.label }, { type = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    NumberField(minutes, { minutes = it }, "Minutes", Modifier.weight(1f), decimal = false)
                    NumberField(distance, { distance = it }, "Distance", Modifier.weight(1f), suffix = Units.distanceUnit(unit))
                }
                FieldLabel("Started")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickDate = true }) { Text(dateLabel(date)) }
                    OutlinedButton(onClick = { pickTime = true }) { Text(formatTime(time)) }
                }
                FieldLabel("Effort")
                ChipSelector(Intensity.entries, setOf(intensity), { it.label }, { intensity = it })
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                enabled = (minutes.toIntOrNull() ?: 0) > 0,
                onClick = {
                    val start = LocalDateTime.of(date, time).atZone(zone).toInstant()
                    onSave(
                        (existing ?: ActivityLogEntity(type = type, date = date, startAt = start, durationSec = 0)).copy(
                            type = type, date = date, startAt = start, durationSec = (minutes.toIntOrNull() ?: 0) * 60,
                            distanceM = distance.toDoubleOrNull()?.let { Units.displayToMeters(it, unit) },
                            intensity = intensity, notes = notes,
                        ),
                    )
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickDate) DatePickerDialogField(date, { date = it }, { pickDate = false })
    if (pickTime) TimePickerDialog(time, { time = it }, { pickTime = false })
}
