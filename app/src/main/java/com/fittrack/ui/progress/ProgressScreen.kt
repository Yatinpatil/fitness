package com.fittrack.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.planner.PlanGenerator
import com.fittrack.domain.records.RecordType
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.domain.review.ActivityMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.BarChart
import com.fittrack.ui.components.ChartPoint
import com.fittrack.ui.components.ChartTableToggle
import com.fittrack.ui.components.LinePoint
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.TrendChart
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.dateLabel
import com.fittrack.ui.workout.recordText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ProgressData(
    val weeks: Int = 4,
    val profile: ProfileEntity? = null,
    val sessions: List<WorkoutSessionEntity> = emptyList(),
    val activities: List<ActivityLogEntity> = emptyList(),
    val steps: List<DailyStepsEntity> = emptyList(),
    val weights: List<MetricEntryEntity> = emptyList(),
    val history: List<SetHistoryRow> = emptyList(),
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val start: LocalDate = LocalDate.now(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressViewModel(c: AppContainer) : ViewModel() {
    val weeks = MutableStateFlow(4)
    val state = combine(weeks, c.profiles.profile) { w, p -> w to p }.flatMapLatest { (w, p) ->
        val today = LocalDate.now()
        val start = PlanGenerator.weekStartFor(today, p?.weekStartDay ?: 1).minusWeeks((w - 1).toLong())
        combine(
            c.workouts.completedInRange(start, today), c.activity.activities(start, today), c.activity.steps(start, today),
            c.activity.metrics(MetricType.WEIGHT), combine(c.workouts.allHistory, c.catalog.exercises) { h, e -> h to e },
        ) { s, a, st, wt, (h, e) -> ProgressData(w, p, s, a, st, wt, h, e.associateBy { it.id }, start) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProgressData())
}

private val shortFmt = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun ProgressScreen(
    onReview: (String) -> Unit, onMetrics: () -> Unit, onExercise: (String) -> Unit,
    onMonth: (String) -> Unit, onGoals: () -> Unit, onSleep: () -> Unit,
) {
    val vm = appViewModel { ProgressViewModel(it) }
    val d by vm.state.collectAsState()
    val p = d.profile
    val u = p?.unitSystem ?: UnitSystem.METRIC
    val zone = ZoneId.systemDefault()
    val weekStarts = (0 until d.weeks).map { d.start.plusWeeks(it.toLong()) }
    fun weekOf(date: LocalDate) = weekStarts.lastOrNull { !date.isBefore(it) }

    AppScaffold(title = "Progress", actions = {
        androidx.compose.material3.TextButton(onClick = onMetrics) {
            Icon(Icons.Filled.Straighten, contentDescription = null)
            Text("  Measurements")
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Icon(Icons.Filled.Insights, null, tint = MaterialTheme.colorScheme.primary)
                        Text("  Weekly review", style = MaterialTheme.typography.titleMedium)
                    }
                    Muted("A summary of the week with up to three suggestions and next week's plan to accept or tweak.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onReview("current") }) { Text("This week") }
                        OutlinedButton(onClick = { onReview("last") }) { Text("Last week") }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Monthly review", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onMonth("current") }) { Text("This month") }
                        OutlinedButton(onClick = { onMonth("last") }) { Text("Last month") }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = onGoals, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Flag, null); Text("  Goals")
                    }
                    FilledTonalButton(onClick = onSleep, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Bedtime, null); Text("  Sleep")
                    }
                }
            }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(4 to "4 weeks", 12 to "12 weeks", 52 to "1 year").forEachIndexed { i, (w, label) ->
                        SegmentedButton(selected = d.weeks == w, onClick = { vm.weeks.value = w }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
            }
            // Workouts per week
            item {
                val counts = weekStarts.map { ws -> d.sessions.count { weekOf(it.date) == ws } }
                val points = weekStarts.mapIndexed { i, ws ->
                    ChartPoint(ws.format(shortFmt), counts[i].toFloat(), "${counts[i]} workout${if (counts[i] == 1) "" else "s"}")
                }
                AppCard {
                    Text("Workouts per week", style = MaterialTheme.typography.titleMedium)
                    Muted("Total ${d.sessions.size} · planned per week: ${p?.workoutDays?.size ?: 0}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    BarChart(points, goal = p?.workoutDays?.size?.toFloat(), goalLabel = "Planned")
                    ChartTableToggle(points.map { it.label to it.detail })
                }
            }
            // Active minutes
            item {
                val byDay = ActivityMath.activeMinutesByDate(d.sessions, d.activities, zone)
                val perWeek = weekStarts.map { ws -> byDay.filterKeys { weekOf(it) == ws }.values.sum() }
                val points = weekStarts.mapIndexed { i, ws -> ChartPoint(ws.format(shortFmt), perWeek[i].toFloat(), "${perWeek[i]} active min") }
                AppCard {
                    Text("Active minutes per week", style = MaterialTheme.typography.titleMedium)
                    Muted("Workouts and logged activities, overlaps counted once", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    BarChart(points, goal = p?.activeMinutesGoal?.times(7)?.toFloat(), goalLabel = "Daily goal × 7")
                    ChartTableToggle(points.map { it.label to it.detail })
                }
            }
            // Steps
            item {
                val resolved = ActivityMath.resolvedSteps(d.steps)
                val avg = weekStarts.map { ws -> resolved.filterKeys { weekOf(it) == ws }.values.map { it.steps }.average().takeIf { !it.isNaN() } ?: 0.0 }
                val points = weekStarts.mapIndexed { i, ws -> ChartPoint(ws.format(shortFmt), avg[i].toFloat(), "${Units.grouped(avg[i].toInt())} steps/day") }
                AppCard {
                    Text("Average daily steps", style = MaterialTheme.typography.titleMedium)
                    if (resolved.isEmpty()) Muted("No step data yet. Connect Health Connect or enter steps on the Activity tab.")
                    else {
                        Spacer(Modifier.height(8.dp))
                        BarChart(points, goal = p?.stepGoal?.toFloat(), yFormat = { Units.grouped(it.toInt()) })
                        ChartTableToggle(points.map { it.label to it.detail })
                    }
                }
            }
            // Volume
            item {
                val perWeek = weekStarts.map { ws ->
                    ActivityMath.volumeKg(d.history.filter { weekOf(it.startedAt.atZone(zone).toLocalDate()) == ws })
                }
                if (perWeek.any { it > 0 }) {
                    val points = weekStarts.mapIndexed { i, ws ->
                        ChartPoint(ws.format(shortFmt), Units.kgToDisplay(perWeek[i], u).toFloat(), Units.formatWeight(perWeek[i], u))
                    }
                    AppCard {
                        Text("Training volume per week", style = MaterialTheme.typography.titleMedium)
                        Muted("Load × reps for weighted sets. A rough guide, not a fitness score.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        BarChart(points, yFormat = { Units.grouped(it.toInt()) })
                        ChartTableToggle(points.map { it.label to it.detail })
                    }
                }
            }
            // Weight
            item {
                val inRange = d.weights.filter { !it.date.isBefore(d.start) }.sortedBy { it.measuredAt }
                AppCard(onClick = onMetrics) {
                    Text("Weight", style = MaterialTheme.typography.titleMedium)
                    if (inRange.size < 2) {
                        Muted(if (inRange.isEmpty()) "No weigh-ins in this period. Tap to add one." else "Add another weigh-in to see a trend.")
                    } else {
                        val raw = inRange.map { LinePoint(it.date.toEpochDay().toFloat(), Units.kgToDisplay(it.value, u).toFloat(),
                            "${dateLabel(it.date)}: ${Units.formatWeight(it.value, u)}") }
                        val trend = movingAverage(inRange, 7).map { (date, kg) ->
                            LinePoint(date.toEpochDay().toFloat(), Units.kgToDisplay(kg, u).toFloat(), "${dateLabel(date)}: 7-day avg ${Units.formatWeight(kg, u)}")
                        }
                        Spacer(Modifier.height(8.dp))
                        TrendChart(raw, trend)
                        val first = trend.first().y
                        val last = trend.last().y
                        Muted("Trend ${if (last >= first) "+" else "−"}${Units.num(kotlin.math.abs(last - first).toDouble())} ${Units.weightUnit(u)} over the period. " +
                            "Weight alone says nothing about body composition.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            // Records
            item {
                val bests = RecordsCalculator.bests(d.history)
                val recent = bests.flatMap { it.value }
                    .filter { it.type == RecordType.HEAVIEST || it.type == RecordType.MOST_REPS || it.type == RecordType.LONGEST_TIME }
                    .sortedByDescending { it.achievedAt }.take(10)
                SectionTitle("Personal records")
                if (recent.isEmpty()) Muted("Records appear after a few logged workouts.")
                recent.forEach { r ->
                    val ex = d.exercises[r.exerciseId]
                    AppCard(onClick = { onExercise(r.exerciseId) }, contentPadding = PaddingValues(12.dp)) {
                        Text(ex?.name ?: r.exerciseId, style = MaterialTheme.typography.titleSmall)
                        Muted("${recordText(r, ex, u)} · ${dateLabel(r.achievedAt.atZone(zone).toLocalDate())}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

/** Trailing moving average by calendar days (one point per entry date). */
fun movingAverage(entries: List<MetricEntryEntity>, days: Int): List<Pair<LocalDate, Double>> {
    val byDate = entries.groupBy { it.date }.mapValues { e -> e.value.map { it.value }.average() }.toSortedMap()
    return byDate.keys.map { date ->
        val window = byDate.filterKeys { !it.isBefore(date.minusDays(days.toLong() - 1)) && !it.isAfter(date) }.values
        date to window.average()
    }
}
