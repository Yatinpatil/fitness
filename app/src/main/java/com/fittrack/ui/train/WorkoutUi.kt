package com.fittrack.ui.train

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.GeneratedWorkout
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Tag
import java.time.LocalDate
import java.time.format.DateTimeFormatter

fun prescription(sets: Int, repMin: Int, repMax: Int, durationSec: Int?, logType: LogType?, unilateral: Boolean = false): String {
    val each = if (unilateral) " each side" else ""
    return when (logType) {
        LogType.TIME, LogType.WEIGHT_TIME -> "$sets × ${Units.shortDuration(durationSec ?: 30)}$each"
        LogType.DISTANCE_TIME -> "${Units.shortDuration(durationSec ?: 600)}"
        else -> if (repMin == repMax || repMin == 0) "$sets × $repMax$each" else "$sets × $repMin–$repMax$each"
    }
}

fun kindIcon(kind: WorkoutKind): ImageVector = when (kind) {
    WorkoutKind.CARDIO -> Icons.AutoMirrored.Filled.DirectionsWalk
    WorkoutKind.MOBILITY -> Icons.Filled.SelfImprovement
    WorkoutKind.CIRCUIT -> Icons.Filled.Bolt
    else -> Icons.Filled.FitnessCenter
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")

fun dateLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(dayFmt)
}

fun intensityLabel(i: Intensity) = when (i) {
    Intensity.EASY -> "Easy"
    Intensity.MODERATE -> "Moderate"
    Intensity.HARD -> "Hard"
}

@Composable
fun PlanPreviewList(plan: List<GeneratedWorkout>, exercises: Map<String, ExerciseEntity>, unit: UnitSystem) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        plan.forEach { g ->
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(kindIcon(g.kind), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.title, style = MaterialTheme.typography.titleMedium)
                        Muted("${dateLabel(g.date)} · ~${g.estimatedMinutes} min · ${intensityLabel(g.intensity)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (g.items.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Muted(g.items.joinToString(" · ") { exercises[it.exerciseId]?.name ?: it.exerciseId }, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (plan.isEmpty()) Muted("No workout days selected.")
    }
}

@Composable
fun PlannedCard(
    w: PlannedWorkoutEntity,
    exerciseCount: Int,
    today: LocalDate,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val missed = w.status == PlannedStatus.PLANNED && w.date.isBefore(today)
    AppCard(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (w.status == PlannedStatus.COMPLETED) Icons.Filled.CheckCircle else kindIcon(w.kind),
                contentDescription = if (w.status == PlannedStatus.COMPLETED) "Done" else null,
                tint = if (w.status == PlannedStatus.SKIPPED) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.title, style = MaterialTheme.typography.titleMedium)
                val detail = buildList {
                    add("~${w.estimatedMinutes} min")
                    if (exerciseCount > 0) add("$exerciseCount exercises")
                    add(intensityLabel(w.intensity))
                }.joinToString(" · ")
                Muted(detail, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    when {
                        w.status == PlannedStatus.COMPLETED -> Tag("Done", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        w.status == PlannedStatus.SKIPPED -> Tag("Skipped", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                        missed -> Tag("Not done", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                        w.sessionId != null -> Tag("In progress")
                    }
                    if (w.shortenedTo != null) Tag("Shortened to ${w.shortenedTo} min")
                    if (w.date != w.originalDate) Tag("Moved")
                }
            }
            trailing()
        }
    }
}

/** Bottom sheet listing exercises to swap in (already filtered for equipment and restrictions). */
@Composable
fun ExerciseChoiceSheet(title: String, options: List<ExerciseEntity>, onPick: (ExerciseEntity) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (options.isEmpty()) {
            Muted("No alternatives fit your equipment and restrictions.", modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.navigationBarsPadding()) {
            items(options, key = { it.id }) { e ->
                Column(
                    Modifier.fillMaxWidth().clickable { onPick(e); onDismiss() }.padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text(e.name, style = MaterialTheme.typography.bodyLarge)
                    Muted(exerciseSubtitle(e), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

fun exerciseSubtitle(e: ExerciseEntity): String = buildList {
    add(e.primaryMuscle.label)
    add(if (e.equipment.isEmpty()) "Bodyweight" else e.equipment.joinToString { it.label })
    add(e.difficulty.label)
}.joinToString(" · ")
