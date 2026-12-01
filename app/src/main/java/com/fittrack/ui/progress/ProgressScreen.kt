package com.fittrack.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.fittrack.ui.components.IconBubble
import com.fittrack.ui.components.LinePoint
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.SegmentedPills
import com.fittrack.ui.components.StatTile
import com.fittrack.ui.components.TrendChart
import com.fittrack.ui.components.heroBrush
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.theme.LocalChartColors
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
import kotlin.math.abs
import kotlin.math.roundToInt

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
private val periods = listOf(4, 12, 52)

private enum class Metric(val label: String, val icon: ImageVector) {
    WORKOUTS("Workouts", Icons.Filled.FitnessCenter),
    ACTIVE("Active", Icons.Filled.Timer),
    STEPS("Steps", Icons.AutoMirrored.Filled.DirectionsWalk),
    VOLUME("Volume", Icons.AutoMirrored.Filled.TrendingUp),
    WEIGHT("Weight", Icons.Filled.MonitorWeight),
}

/** One line in the key-insights card. */
private data class Insight(val icon: ImageVector, val tint: Color, val text: String)

@Composable
fun ProgressScreen(
    onReview: (String) -> Unit, onMetrics: () -> Unit, onExercise: (String) -> Unit,
    onMonth: (String) -> Unit, onGoals: () -> Unit, onSleep: () -> Unit,
) {
    val vm = appViewModel { ProgressViewModel(it) }
    val d by vm.state.collectAsState()
    var metric by rememberSaveable { mutableIntStateOf(0) }
    val chart = LocalChartColors.current
    val cs = MaterialTheme.colorScheme
    val p = d.profile
    val u = p?.unitSystem ?: UnitSystem.METRIC
    val zone = ZoneId.systemDefault()
    val weekStarts = (0 until d.weeks).map { d.start.plusWeeks(it.toLong()) }
    fun weekOf(date: LocalDate) = weekStarts.lastOrNull { !date.isBefore(it) }

    // Everything the charts and insights need, computed once per state.
    val workoutCounts = weekStarts.map { ws -> d.sessions.count { weekOf(it.date) == ws } }
    val activeByDay = ActivityMath.activeMinutesByDate(d.sessions, d.activities, zone)
    val activePerWeek = weekStarts.map { ws -> activeByDay.filterKeys { weekOf(it) == ws }.values.sum() }
    val resolvedSteps = ActivityMath.resolvedSteps(d.steps)
    val stepsAvg = weekStarts.map { ws -> resolvedSteps.filterKeys { weekOf(it) == ws }.values.map { it.steps }.average().takeIf { !it.isNaN() } ?: 0.0 }
    val volumePerWeek = weekStarts.map { ws -> ActivityMath.volumeKg(d.history.filter { weekOf(it.startedAt.atZone(zone).toLocalDate()) == ws }) }
    val weights = d.weights.filter { !it.date.isBefore(d.start) }.sortedBy { it.measuredAt }
    val weightTrend = if (weights.size >= 2) movingAverage(weights, 7) else emptyList()
    val records = RecordsCalculator.bests(d.history).flatMap { it.value }
        .filter { it.type == RecordType.HEAVIEST || it.type == RecordType.MOST_REPS || it.type == RecordType.LONGEST_TIME }
        .sortedByDescending { it.achievedAt }

    AppScaffold(title = "Progress", actions = {
        androidx.compose.material3.IconButton(onClick = onMetrics) { Icon(Icons.Filled.Straighten, "Measurements") }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SegmentedPills(listOf("4 weeks", "12 weeks", "1 year"), periods.indexOf(d.weeks).coerceAtLeast(0), { vm.weeks.value = periods[it] })
            }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric.entries.forEachIndexed { i, m -> MetricPill(m, i == metric) { metric = i } }
                }
            }
            // The one chart, switched by the pills above.
            item {
                val m = Metric.entries[metric]
                AppCard(brush = heroBrush()) {
                    when (m) {
                        Metric.WORKOUTS -> {
                            val plan = p?.workoutDays?.size ?: 0
                            Headline(d.sessions.size.toString(), "workouts", "Avg ${Units.num(d.sessions.size / d.weeks.toDouble(), 1)} a week" +
                                if (plan > 0) " · plan $plan" else "")
                            val pts = weekStarts.mapIndexed { i, ws ->
                                ChartPoint(ws.format(shortFmt), workoutCounts[i].toFloat(), "${workoutCounts[i]} workout${if (workoutCounts[i] == 1) "" else "s"}")
                            }
                            BarChart(pts, goal = plan.takeIf { it > 0 }?.toFloat(), goalLabel = "Planned")
                            ChartTableToggle(pts.map { it.label to it.detail })
                        }
                        Metric.ACTIVE -> {
                            val avg = activePerWeek.average().roundToInt()
                            Headline(Units.grouped(avg), "min / week", "Workouts and logged activities, overlaps counted once")
                            val pts = weekStarts.mapIndexed { i, ws -> ChartPoint(ws.format(shortFmt), activePerWeek[i].toFloat(), "${activePerWeek[i]} active min") }
                            BarChart(pts, goal = p?.activeMinutesGoal?.times(7)?.toFloat(), goalLabel = "Daily goal × 7", color = chart.violet)
                            ChartTableToggle(pts.map { it.label to it.detail })
                        }
                        Metric.STEPS -> {
                            if (resolvedSteps.isEmpty()) {
                                Headline("–", "steps / day", "No step data yet. Connect Health Connect or enter steps on the Activity tab.")
                            } else {
                                val avg = resolvedSteps.values.map { it.steps }.average().roundToInt()
                                Headline(Units.grouped(avg), "steps / day", "Average of days with data" + (p?.stepGoal?.let { " · goal ${Units.grouped(it)}" } ?: ""))
                                val pts = weekStarts.mapIndexed { i, ws -> ChartPoint(ws.format(shortFmt), stepsAvg[i].toFloat(), "${Units.grouped(stepsAvg[i].toInt())} steps/day") }
                                BarChart(pts, goal = p?.stepGoal?.toFloat(), yFormat = { Units.grouped(it.toInt()) })
                                ChartTableToggle(pts.map { it.label to it.detail })
                            }
                        }
                        Metric.VOLUME -> {
                            val total = volumePerWeek.sum()
                            if (total <= 0) {
                                Headline("–", "volume", "Load × reps for weighted sets. Log a weighted workout to see it.")
                            } else {
                                Headline(Units.formatWeight(total, u), "lifted", "Load × reps for weighted sets. A rough guide, not a fitness score.")
                                val pts = weekStarts.mapIndexed { i, ws ->
                                    ChartPoint(ws.format(shortFmt), Units.kgToDisplay(volumePerWeek[i], u).toFloat(), Units.formatWeight(volumePerWeek[i], u))
                                }
                                BarChart(pts, yFormat = { Units.grouped(it.toInt()) }, color = chart.blue)
                                ChartTableToggle(pts.map { it.label to it.detail })
                            }
                        }
                        Metric.WEIGHT -> {
                            if (weights.size < 2) {
                                Headline(weights.lastOrNull()?.let { Units.formatWeight(it.value, u) } ?: "–", "",
                                    if (weights.isEmpty()) "No weigh-ins in this period." else "Add another weigh-in to see a trend.")
                                Spacer(Modifier.height(8.dp))
                                FilledTonalButton(onClick = onMetrics, shape = CircleShape) { Text("Add a weigh-in") }
                            } else {
                                val first = weightTrend.first().second
                                val last = weightTrend.last().second
                                val delta = Units.kgToDisplay(last, u) - Units.kgToDisplay(first, u)
                                Headline(Units.formatWeight(weights.last().value, u), "latest",
                                    "7-day average ${if (delta >= 0) "+" else "−"}${Units.num(abs(delta))} ${Units.weightUnit(u)} over the period")
                                val raw = weights.map { LinePoint(it.date.toEpochDay().toFloat(), Units.kgToDisplay(it.value, u).toFloat(),
                                    "${dateLabel(it.date)}: ${Units.formatWeight(it.value, u)}") }
                                val trend = weightTrend.map { (date, kg) ->
                                    LinePoint(date.toEpochDay().toFloat(), Units.kgToDisplay(kg, u).toFloat(), "${dateLabel(date)}: 7-day avg ${Units.formatWeight(kg, u)}")
                                }
                                TrendChart(raw, trend)
                                Muted("Weight alone says nothing about body composition.", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            // Key insights: plain sentences, each with what it's about.
            item {
                val insights = buildList {
                    val plan = p?.workoutDays?.size ?: 0
                    if (plan > 0) {
                        val met = workoutCounts.count { it >= plan }
                        add(Insight(Icons.Filled.FitnessCenter, cs.primary, "Met your plan of $plan workouts in $met of ${d.weeks} weeks"))
                    }
                    activePerWeek.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { best ->
                        add(Insight(Icons.Filled.Timer, chart.violet, "Most active week: ${weekStarts[best.index].format(shortFmt)}, ${best.value} min"))
                    }
                    p?.stepGoal?.let { goal ->
                        if (resolvedSteps.isNotEmpty()) {
                            val hit = resolvedSteps.values.count { it.steps >= goal }
                            add(Insight(Icons.AutoMirrored.Filled.DirectionsWalk, chart.green, "Step goal reached on $hit of ${resolvedSteps.size} days with data"))
                        }
                    }
                    val newRecords = records.count { !it.achievedAt.atZone(zone).toLocalDate().isBefore(d.start) }
                    if (newRecords > 0) add(Insight(Icons.Filled.EmojiEvents, chart.amber, "$newRecords personal record${if (newRecords == 1) "" else "s"} in this period"))
                    if (weightTrend.size >= 2) {
                        val delta = Units.kgToDisplay(weightTrend.last().second, u) - Units.kgToDisplay(weightTrend.first().second, u)
                        add(Insight(Icons.Filled.MonitorWeight, chart.blue,
                            "Weight trend ${if (delta >= 0) "+" else "−"}${Units.num(abs(delta))} ${Units.weightUnit(u)}"))
                    }
                }
                SectionTitle("Key insights")
                AppCard(contentPadding = PaddingValues(16.dp)) {
                    if (insights.isEmpty()) Muted("Log a few workouts and days to see patterns here.", style = MaterialTheme.typography.bodySmall)
                    insights.forEachIndexed { i, ins ->
                        if (i > 0) Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(ins.icon, ins.tint, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(ins.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            // Reviews
            item {
                SectionTitle("Reviews")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewCard(Icons.Filled.Insights, "Weekly", "Summary, suggestions and next week's plan",
                        cs.primary, { onReview("current") }, { onReview("last") }, "This week", "Last", Modifier.weight(1f))
                    ReviewCard(Icons.Filled.Event, "Monthly", "Trends across the month",
                        chart.violet, { onMonth("current") }, { onMonth("last") }, "This month", "Last", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(Icons.Filled.Flag, "Goals", "Targets & dates", cs.primary, Modifier.weight(1f), onGoals)
                    StatTile(Icons.Filled.Bedtime, "Sleep", "Nights & trend", chart.violet, Modifier.weight(1f), onSleep)
                    StatTile(Icons.Filled.Straighten, "Body", "Measurements", chart.amber, Modifier.weight(1f), onMetrics)
                }
            }
            // Achievements: the latest personal records as badges.
            item {
                SectionTitle("Achievements")
                if (records.isEmpty()) {
                    Muted("Records appear after a few logged workouts.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        records.take(12).forEach { r ->
                            val ex = d.exercises[r.exerciseId]
                            Badge(ex?.name ?: r.exerciseId, recordText(r, ex, u), dateLabel(r.achievedAt.atZone(zone).toLocalDate()), chart.amber) {
                                onExercise(r.exerciseId)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Headline(value: String, unit: String, sub: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = MaterialTheme.typography.displaySmall)
        if (unit.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Muted(unit, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
    Muted(sub, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun MetricPill(m: Metric, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(CircleShape).background(if (on) cs.primary else cs.surfaceContainerHigh).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(m.icon, null, tint = if (on) cs.onPrimary else cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(m.label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimary else cs.onSurface)
    }
}

@Composable
private fun ReviewCard(
    icon: ImageVector, title: String, sub: String, tint: Color,
    onCurrent: () -> Unit, onLast: () -> Unit, currentLabel: String, lastLabel: String, modifier: Modifier,
) {
    AppCard(modifier, contentPadding = PaddingValues(14.dp)) {
        IconBubble(icon, tint, size = 38.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Muted(sub, style = MaterialTheme.typography.labelSmall, modifier = Modifier.height(32.dp))
        Spacer(Modifier.height(8.dp))
        Button(onClick = onCurrent, shape = CircleShape, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text(currentLabel, maxLines = 1)
        }
        FilledTonalButton(onClick = onLast, shape = CircleShape, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Text(lastLabel, maxLines = 1)
        }
    }
}

@Composable
private fun Badge(title: String, value: String, date: String, tint: Color, onClick: () -> Unit) {
    AppCard(Modifier.width(140.dp), onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.EmojiEvents, null, tint = tint, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.height(40.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Muted(date, style = MaterialTheme.typography.labelSmall)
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
