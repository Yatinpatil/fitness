package com.fittrack.ui.coach

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.fittrack.ui.components.BigButton
import com.fittrack.ui.components.IconBubble
import com.fittrack.ui.components.Pill
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.domain.Units
import com.fittrack.domain.coach.ActivityProposal
import com.fittrack.domain.coach.Checked
import com.fittrack.domain.coach.MealProposal
import com.fittrack.domain.coach.MoveProposal
import com.fittrack.domain.coach.Proposal
import com.fittrack.domain.coach.ProposalStatus
import com.fittrack.domain.coach.RawProposal
import com.fittrack.domain.coach.TargetsProposal
import com.fittrack.domain.coach.WaterProposal
import com.fittrack.domain.coach.WeightProposal
import com.fittrack.domain.coach.WorkoutProposal
import com.fittrack.domain.model.MealType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.nutrition.NutritionMath
import kotlin.math.roundToInt
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Muted
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.train.dateLabel
import com.fittrack.ui.train.kindIcon
import com.fittrack.ui.train.prescription
import java.time.LocalDate

/** A validated suggestion with its confirm buttons. Rejected ones are shown, greyed, with the reason. */
@Composable
fun ProposalCard(
    checked: Checked,
    status: ProposalStatus,
    exercises: Map<String, ExerciseEntity>,
    unit: UnitSystem,
    onApply: (startNow: Boolean) -> Unit,
    onReview: (ActivityProposal) -> Unit,
    onDismiss: () -> Unit,
) {
    when (checked) {
        is Checked.Rejected -> AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Muted("The app held back a suggestion: ${checked.reason}", style = MaterialTheme.typography.bodySmall)
            }
        }
        is Checked.Ok -> AppCard {
            val p = checked.proposal
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon(p), MaterialTheme.colorScheme.primary, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title(p, unit), style = MaterialTheme.typography.titleSmall)
                    subtitle(p, unit)?.let { Muted(it, style = MaterialTheme.typography.bodySmall) }
                }
                Spacer(Modifier.width(8.dp))
                Pill(kind(p))
            }
            if (p is WorkoutProposal) {
                Spacer(Modifier.height(10.dp))
                p.items.forEachIndexed { n, item ->
                    val e = exercises[item.exerciseId]
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                            Text("${n + 1}", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e?.name ?: item.exerciseId, style = MaterialTheme.typography.bodyMedium)
                            Muted("${prescription(item.sets, item.repMin, item.repMax, item.durationSec, e?.logType, e?.unilateral == true)} · rest ${Units.shortDuration(item.restSec)}",
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            if (p is MealProposal) {
                Spacer(Modifier.height(8.dp))
                p.items.forEach { item ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium)
                            Muted(NutritionMath.quantityLabel(item.quantity, item.unit), style = MaterialTheme.typography.labelSmall)
                        }
                        Text("${item.kcal.roundToInt()} kcal", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Muted("App estimate; you can adjust amounts after logging.", style = MaterialTheme.typography.labelSmall)
            }
            if (p.why.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Muted(p.why, style = MaterialTheme.typography.bodySmall)
            }
            checked.notes.forEach { n ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.Info, null, Modifier.size(16.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(6.dp))
                    Muted(n, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            when (status) {
                ProposalStatus.APPLIED -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Done", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                ProposalStatus.DISMISSED -> Muted("Not applied", style = MaterialTheme.typography.labelMedium)
                ProposalStatus.PENDING -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (p) {
                        is WorkoutProposal -> BigButton("Add to plan", { onApply(false) })
                        is ActivityProposal -> BigButton("Review & save", { onReview(p) })
                        is WaterProposal, is WeightProposal -> BigButton("Log it", { onApply(false) })
                        is MoveProposal -> BigButton("Move it", { onApply(false) })
                        is TargetsProposal -> BigButton("Update targets", { onApply(false) })
                        is MealProposal -> BigButton("Log meal", { onApply(false) })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        if (p is WorkoutProposal && p.date == LocalDate.now()) TextButton(onClick = { onApply(true) }) { Text("Start now") }
                        TextButton(onClick = onDismiss) { Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

private fun kind(p: Proposal): String = when (p) {
    is WorkoutProposal -> "Workout"
    is ActivityProposal -> "Activity"
    is WaterProposal -> "Water"
    is WeightProposal -> "Weight"
    is MoveProposal -> "Schedule"
    is TargetsProposal -> "Targets"
    is MealProposal -> "Meal"
}

/** An applied or declined suggestion, described from what the coach proposed. */
@Composable
fun SettledProposal(raw: RawProposal?, status: ProposalStatus, unit: UnitSystem) {
    val label = when (raw?.kind) {
        "workout" -> raw.title ?: "Workout"
        "log_activity" -> "Log ${raw.activity?.lowercase()?.replace('_', ' ') ?: "activity"} · ${raw.durationMin ?: 0} min"
        "log_water" -> "Log ${raw.amountMl ?: 0} ml of water"
        "log_weight" -> "Log weight ${raw.weight ?: 0.0} ${raw.unit ?: Units.weightUnit(unit)}"
        "move_workout" -> "Move session to " + (raw.newDate?.let { runCatching { dateLabel(LocalDate.parse(it)) }.getOrDefault(it) } ?: "another day")
        "set_targets" -> "Update daily targets"
        "log_meal" -> "Log " + (raw.mealType?.let { t -> runCatching { MealType.valueOf(t).label.lowercase() }.getOrNull() } ?: "meal")
        else -> "Suggestion"
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (status == ProposalStatus.APPLIED) {
                Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            } else {
                Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Muted(if (status == ProposalStatus.APPLIED) "Done" else "Not applied", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun icon(p: Proposal): ImageVector = when (p) {
    is WorkoutProposal -> kindIcon(p.kind)
    is ActivityProposal -> Icons.AutoMirrored.Filled.DirectionsWalk
    is WaterProposal -> Icons.Filled.WaterDrop
    is WeightProposal -> Icons.Filled.MonitorWeight
    is MoveProposal -> Icons.Filled.Event
    is TargetsProposal -> Icons.Filled.Flag
    is MealProposal -> Icons.Filled.Restaurant
}

private fun title(p: Proposal, unit: UnitSystem): String = when (p) {
    is WorkoutProposal -> p.title
    is ActivityProposal -> "Log ${p.type.label.lowercase()} · ${p.minutes} min"
    is WaterProposal -> "Log ${Units.grouped(p.ml)} ml of water"
    is WeightProposal -> "Log weight ${Units.formatWeight(p.kg, unit)}"
    is MoveProposal -> "Move ${p.title}"
    is TargetsProposal -> "Update daily targets"
    is MealProposal -> "Log ${p.title.lowercase()} · ${p.items.size} item${if (p.items.size == 1) "" else "s"}"
}

private fun subtitle(p: Proposal, unit: UnitSystem): String? = when (p) {
    is WorkoutProposal -> "${dateLabel(p.date)} · ~${p.estimatedMinutes} min · ${p.kind.label.lowercase()} · ${p.items.size} exercises"
    is ActivityProposal -> listOfNotNull(
        dateLabel(p.date) + (p.start?.let { " at ${formatTime(it)}" } ?: ""),
        p.distanceKm?.let { Units.formatDistance(it * 1000.0, unit) },
        p.note.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    is WaterProposal -> dateLabel(p.date)
    is WeightProposal -> dateLabel(p.date)
    is MoveProposal -> "${dateLabel(p.from)} → ${dateLabel(p.to)}"
    is TargetsProposal -> listOfNotNull(
        p.stepGoal?.let { "${Units.grouped(it)} steps" },
        p.activeMinutesGoal?.let { "$it active min" },
        p.waterGoalMl?.let { "${Units.grouped(it)} ml water" },
        p.proteinGoalG?.let { "$it g protein" },
    ).joinToString(" · ")
    is MealProposal -> "${dateLabel(p.date)} at ${formatTime(p.time)} · ≈ ${NutritionMath.totalOfDrafts(p.items).short()}" +
        (p.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
}
