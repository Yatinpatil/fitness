package com.fittrack.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Experience
import com.fittrack.domain.model.Goal
import com.fittrack.domain.model.UnitSystem
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.TimePickerDialog
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

fun dayShort(iso: Int): String = DayOfWeek.of(iso).getDisplayName(TextStyle.SHORT, Locale.getDefault())

fun orderedDays(weekStart: Int): List<Int> = (0 until 7).map { ((weekStart - 1 + it) % 7) + 1 }

fun formatTime(t: LocalTime): String = t.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

@Composable
fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
}

@Composable
fun GoalSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    Column {
        FieldLabel("Main goal")
        ChipSelector(Goal.entries, setOf(p.primaryGoal), { it.label }, { g ->
            onChange(p.copy(primaryGoal = g, secondaryGoals = p.secondaryGoals - g))
        })
        FieldLabel("Also care about (optional)")
        ChipSelector(Goal.entries.filter { it != p.primaryGoal }, p.secondaryGoals, { it.label }, { g ->
            onChange(p.copy(secondaryGoals = if (g in p.secondaryGoals) p.secondaryGoals - g else p.secondaryGoals + g))
        })
        FieldLabel("Experience")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Experience.entries.forEachIndexed { i, e ->
                SegmentedButton(
                    selected = p.experience == e, onClick = { onChange(p.copy(experience = e)) },
                    shape = SegmentedButtonDefaults.itemShape(i, Experience.entries.size),
                ) { Text(e.label) }
            }
        }
        Muted(
            when (p.experience) {
                Experience.BEGINNER -> "New to structured training or returning after a long break."
                Experience.INTERMEDIATE -> "Train regularly and know the main lifts."
                Experience.ADVANCED -> "Years of consistent training."
            },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun ScheduleSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    var pickTime by remember { mutableStateOf(false) }
    Column {
        FieldLabel("Workout days")
        ChipSelector(orderedDays(p.weekStartDay), p.workoutDays, { dayShort(it) }, { d ->
            onChange(p.copy(workoutDays = if (d in p.workoutDays) p.workoutDays - d else p.workoutDays + d))
        })
        Muted("${p.workoutDays.size} day${if (p.workoutDays.size == 1) "" else "s"} a week. The planner adds rest between hard sessions.",
            style = MaterialTheme.typography.bodySmall)
        FieldLabel("Usual session length")
        ChipSelector(listOf(10, 15, 20, 30, 45, 60), setOf(p.sessionMinutes), { "$it min" }, { onChange(p.copy(sessionMinutes = it)) })
        FieldLabel("Preferred workout time")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { pickTime = true }) { Text(p.preferredWorkoutTime?.let(::formatTime) ?: "Any time") }
            Spacer(Modifier.width(8.dp))
            if (p.preferredWorkoutTime != null) OutlinedButton(onClick = { onChange(p.copy(preferredWorkoutTime = null)) }) { Text("No fixed time") }
        }
        FieldLabel("Week starts on")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 7, 6).forEach { d ->
                FilterChip(selected = p.weekStartDay == d, onClick = { onChange(p.copy(weekStartDay = d)) }, label = { Text(dayShort(d)) })
            }
        }
    }
    if (pickTime) TimePickerDialog(p.preferredWorkoutTime ?: LocalTime.of(18, 0), { onChange(p.copy(preferredWorkoutTime = it)) }, { pickTime = false })
}

private fun parseWeights(text: String, u: UnitSystem): List<Double> =
    text.split(',', ' ', ';').mapNotNull { it.trim().replace(',', '.').toDoubleOrNull() }.filter { it > 0 }
        .map { Units.displayToKg(it, u) }.distinct().sorted()

private fun weightsText(kg: List<Double>, u: UnitSystem) = kg.joinToString(", ") { Units.formatWeight(it, u, withUnit = false) }

@Composable
fun EquipmentSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    var dbText by remember(p.unitSystem) { mutableStateOf(weightsText(p.dumbbellWeightsKg, p.unitSystem)) }
    var kbText by remember(p.unitSystem) { mutableStateOf(weightsText(p.kettlebellWeightsKg, p.unitSystem)) }
    val gym = Equipment.GYM.all { it in p.equipment }
    Column {
        FieldLabel("What can you use?")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Gym access", modifier = Modifier.weight(1f))
            Switch(checked = gym, onCheckedChange = { onChange(p.copy(equipment = if (it) Equipment.GYM else emptySet())) })
        }
        Spacer(Modifier.height(4.dp))
        ChipSelector(Equipment.entries, p.equipment, { it.label }, { e ->
            onChange(p.copy(equipment = if (e in p.equipment) p.equipment - e else p.equipment + e))
        })
        Muted("Nothing selected = bodyweight only. That's plenty to start.", style = MaterialTheme.typography.bodySmall)
        if (Equipment.DUMBBELLS in p.equipment && !gym) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = dbText,
                onValueChange = { dbText = it; onChange(p.copy(dumbbellWeightsKg = parseWeights(it, p.unitSystem))) },
                label = { Text("Dumbbell weights you own (${Units.weightUnit(p.unitSystem)})") },
                supportingText = { Text("e.g. 5, 7.5, 10. Leave empty for adjustable dumbbells. Used for load suggestions.") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (Equipment.KETTLEBELL in p.equipment && !gym) {
            OutlinedTextField(
                value = kbText,
                onValueChange = { kbText = it; onChange(p.copy(kettlebellWeightsKg = parseWeights(it, p.unitSystem))) },
                label = { Text("Kettlebells you own (${Units.weightUnit(p.unitSystem)})") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun AboutSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    var heightText by remember(p.unitSystem) {
        mutableStateOf(p.heightCm?.let { Units.num(Units.cmToDisplay(it, p.unitSystem)) } ?: "")
    }
    Column {
        FieldLabel("Units")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            UnitSystem.entries.forEachIndexed { i, u ->
                SegmentedButton(selected = p.unitSystem == u, onClick = { onChange(p.copy(unitSystem = u)) },
                    shape = SegmentedButtonDefaults.itemShape(i, UnitSystem.entries.size)) {
                    Text(if (u == UnitSystem.METRIC) "Metric (kg, cm)" else "Imperial (lb, in)")
                }
            }
        }
        OutlinedTextField(
            value = p.displayName ?: "", onValueChange = { onChange(p.copy(displayName = it.ifBlank { null })) },
            label = { Text("Name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            NumberField(p.birthYear?.toString() ?: "", { onChange(p.copy(birthYear = it.toIntOrNull())) }, "Birth year", Modifier.weight(1f), decimal = false)
            NumberField(heightText, {
                heightText = it
                onChange(p.copy(heightCm = it.toDoubleOrNull()?.let { v -> Units.displayToCm(v, p.unitSystem) }))
            }, "Height", Modifier.weight(1f), suffix = Units.lengthUnit(p.unitSystem))
        }
    }
}

@Composable
fun RestrictionsSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    Column {
        FieldLabel("Anything to go easy on?")
        Muted("Exercises that load these areas are never suggested. You can change this any time.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        ChipSelector(BodyRegion.entries, p.avoidRegions, { it.label }, { r ->
            onChange(p.copy(avoidRegions = if (r in p.avoidRegions) p.avoidRegions - r else p.avoidRegions + r))
        })
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Low impact only")
                Muted("No jumping or running-in-place moves", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = p.avoidHighImpact, onCheckedChange = { onChange(p.copy(avoidHighImpact = it)) })
        }
        OutlinedTextField(
            value = p.restrictionNotes, onValueChange = { onChange(p.copy(restrictionNotes = it)) },
            label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 2,
        )
    }
}

@Composable
fun TargetsSection(p: ProfileEntity, onChange: (ProfileEntity) -> Unit) {
    Column {
        FieldLabel("Daily targets (yours to change, not prescriptions)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(p.stepGoal.toString(), { onChange(p.copy(stepGoal = it.toIntOrNull() ?: 0)) }, "Steps", Modifier.weight(1f), decimal = false)
            NumberField(p.activeMinutesGoal.toString(), { onChange(p.copy(activeMinutesGoal = it.toIntOrNull() ?: 0)) }, "Active min",
                Modifier.weight(1f), decimal = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(p.waterGoalMl?.toString() ?: "", { onChange(p.copy(waterGoalMl = it.toIntOrNull()?.takeIf { v -> v > 0 })) },
                "Water (ml, optional)", Modifier.weight(1f), decimal = false)
            NumberField(p.activityDayThresholdMin.toString(), { onChange(p.copy(activityDayThresholdMin = it.toIntOrNull() ?: 20)) },
                "Active day = min", Modifier.weight(1f), decimal = false)
        }
    }
}

const val SAFETY_TEXT = "FitTrack gives general fitness guidance, not medical advice. Start conservatively. " +
    "Stop and seek urgent help for chest pain, fainting, severe shortness of breath, or sudden weakness, numbness or confusion. " +
    "For pain that is severe, persistent or getting worse, see a qualified professional. Your restrictions always win over any suggestion."
