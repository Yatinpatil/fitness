package com.fittrack.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.review.MonthData
import com.fittrack.domain.review.MonthlyReview
import com.fittrack.domain.review.MonthlyReviewCalculator
import com.fittrack.domain.sleep.SleepMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.BarChart
import com.fittrack.ui.components.ChartPoint
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class MonthState(val month: YearMonth = YearMonth.now(), val review: MonthlyReview? = null, val unit: UnitSystem = UnitSystem.METRIC)

class MonthlyReviewViewModel(private val c: AppContainer, initial: YearMonth) : ViewModel() {
    val state = MutableStateFlow(MonthState(initial))
    init { load(initial) }

    fun shift(by: Long) {
        val m = state.value.month.plusMonths(by)
        if (m.isAfter(YearMonth.now())) return
        load(m)
    }

    private fun load(m: YearMonth) = viewModelScope.launch {
        state.value = state.value.copy(month = m, review = null)
        val p = c.profiles.require()
        val first = m.atDay(1)
        val today = LocalDate.now()
        val last = minOf(m.atEndOfMonth(), today)
        val data = MonthData(
            month = m, today = today, profile = p, weekStart = { d -> c.plans.weekStart(d, p) },
            planned = c.plans.getRange(first, last),
            sessions = c.workouts.completedInRangeOnce(first, last),
            activities = c.activity.activitiesOnce(first, last),
            steps = c.activity.stepsOnce(first, last),
            checkIns = c.activity.checkInsOnce(first, last),
            sleep = c.activity.sleepOnce(first, last),
            weights = c.activity.metricsOnce(MetricType.WEIGHT, first, last),
            habits = c.activity.habitsOnce(),
            habitLogs = c.activity.habitLogsOnce(first, last),
            history = c.workouts.allHistoryOnce(),
            meals = if (c.settings.get().nutritionEnabled) c.nutrition.mealsOnce(first, last) else emptyList(),
        )
        state.value = MonthState(m, MonthlyReviewCalculator.calculate(data), p.unitSystem)
    }
}

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")
private val dayFmt = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun MonthlyReviewScreen(month: String, onBack: () -> Unit, onAskCoach: (String) -> Unit) {
    val initial = when (month) {
        "current" -> YearMonth.now()
        "last" -> YearMonth.now().minusMonths(1)
        else -> runCatching { YearMonth.parse(month) }.getOrDefault(YearMonth.now())
    }
    val vm = appViewModel(key = "month-$month") { MonthlyReviewViewModel(it, initial) }
    val s by vm.state.collectAsState()
    val u = s.unit
    AppScaffold("Monthly review", onBack = onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(s.month.format(monthFmt), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.shift(1) }, enabled = s.month.isBefore(YearMonth.now())) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }
            val r = s.review
            if (r == null) {
                item { Muted("Calculating…") }
                return@LazyColumn
            }
            item {
                AppCard {
                    Text("Training", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    StatRow(listOf(
                        "workouts" to "${r.totalWorkouts}",
                        "planned done" to if (r.plannedDue > 0) "${r.completedPlanned}/${r.plannedDue}" else "–",
                        "workout time" to Units.minutesLabel(r.workoutMinutes),
                    ))
                    if (r.prs.isNotEmpty()) Muted("${r.prs.size} personal record${if (r.prs.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (r.weeks.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Workouts by week", style = MaterialTheme.typography.titleMedium)
                        BarChart(r.weeks.map { w ->
                            ChartPoint(w.start.format(dayFmt), w.workouts.toFloat(),
                                "${w.workouts} workout${if (w.workouts == 1) "" else "s"}, ${w.activeMinutes} active min")
                        })
                    }
                }
            }
            item {
                AppCard {
                    Text("Activity", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    StatRow(listOf(
                        "active days" to "${r.activeDays}/${r.days}",
                        "active min" to Units.grouped(r.activeMinutes),
                        "avg steps" to (r.avgSteps?.let { Units.grouped(it) } ?: "–"),
                    ))
                    if (r.stepDaysTracked > 0) Muted("Step goal reached on ${r.stepGoalDays} of ${r.stepDaysTracked} tracked days", style = MaterialTheme.typography.bodySmall)
                    if (r.habitScheduled > 0) Muted("Habits: ${r.habitDone} of ${r.habitScheduled} done", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                AppCard {
                    Text("Body & recovery", style = MaterialTheme.typography.titleMedium)
                    val ws = r.weightStartKg
                    val we = r.weightEndKg
                    when {
                        ws != null && we != null -> Muted("Average weight: ${Units.formatWeight(ws, u)} in the first week → ${Units.formatWeight(we, u)} in the last",
                            style = MaterialTheme.typography.bodySmall)
                        ws != null -> Muted("Weight around ${Units.formatWeight(ws, u)}", style = MaterialTheme.typography.bodySmall)
                        else -> Muted("No weigh-ins this month.", style = MaterialTheme.typography.bodySmall)
                    }
                    fun plural(n: Int, w: String) = "$n $w" + if (n == 1) "" else "s"
                    r.avgSleepHours?.let { Muted("Sleep averaged ${SleepMath.label((it * 60).toInt())} over ${plural(r.sleepNights, "night")}", style = MaterialTheme.typography.bodySmall) }
                    r.food?.takeIf { it.daysCounted > 0 }?.let { f ->
                        Muted("Food logged on ${plural(f.daysLogged, "day")} · about ${f.avgKcal?.let { Units.grouped(it) }} kcal and ${f.avgProteinG} g protein a day (estimates)",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (r.observations.isNotEmpty()) {
                item { SectionTitle("What stood out") }
                item { AppCard { r.observations.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) } } }
            }
            item {
                OutlinedButton(
                    onClick = {
                        onAskCoach(
                            "Look at my month (${s.month.format(monthFmt)}): ${r.totalWorkouts} workouts, ${r.activeMinutes} active minutes, " +
                                "active on ${r.activeDays} of ${r.days} days" + (r.avgSteps?.let { ", about $it steps a day" } ?: "") + ". " +
                                r.observations.joinToString(" ") + " What went well, and what should I focus on next month?",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("Ask the coach about this month") }
            }
        }
    }
}
