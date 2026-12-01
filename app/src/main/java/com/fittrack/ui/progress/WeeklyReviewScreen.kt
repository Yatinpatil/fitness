package com.fittrack.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.planner.GeneratedWorkout
import com.fittrack.domain.review.SuggestedChange
import com.fittrack.domain.review.WeekData
import com.fittrack.domain.review.WeeklyReview
import com.fittrack.domain.review.WeeklyReviewCalculator
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.PlanPreviewList
import com.fittrack.ui.workout.recordText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ReviewState(
    val loading: Boolean = true,
    val review: WeeklyReview? = null,
    val profile: ProfileEntity? = null,
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val changes: Set<SuggestedChange> = emptySet(),
    val makeDefault: Boolean = false,
    val nextWeekStart: LocalDate? = null,
    val preview: List<GeneratedWorkout> = emptyList(),
    val applied: Boolean = false,
    val missedDay: Int? = null,
)

class WeeklyReviewViewModel(private val c: AppContainer, private val week: String) : ViewModel() {
    val state = MutableStateFlow(ReviewState())

    init { viewModelScope.launch { load() } }

    private suspend fun load() {
        val p = c.profiles.require()
        val today = LocalDate.now()
        val current = c.plans.weekStart(today, p)
        val ws = when (week) {
            "current" -> current
            "last" -> current.minusWeeks(1)
            else -> runCatching { LocalDate.parse(week) }.getOrDefault(current)
        }
        val end = ws.plusDays(6)
        val data = WeekData(
            weekStart = ws, today = today, profile = p,
            planned = c.plans.getRange(ws, end),
            sessions = c.workouts.completedInRangeOnce(ws, end),
            activities = c.activity.activitiesOnce(ws, end),
            steps = c.activity.stepsOnce(ws, end),
            checkIns = c.activity.checkInsOnce(ws, end),
            weights = c.activity.metricsOnce(MetricType.WEIGHT, ws, end),
            prevWeights = c.activity.metricsOnce(MetricType.WEIGHT, ws.minusDays(7), ws.minusDays(1)),
            habits = c.activity.habitsOnce(),
            habitLogs = c.activity.habitLogsOnce(ws, end),
            history = c.workouts.allHistoryOnce(),
            meals = if (c.settings.get().nutritionEnabled) c.nutrition.mealsOnce(ws, end) else emptyList(),
            sleep = c.activity.sleepOnce(ws, end),
        )
        val review = WeeklyReviewCalculator.calculate(data)
        val suggested = review.observations.mapNotNull { it.change }.filter { it != SuggestedChange.KEEP_PLAN && it != SuggestedChange.ADD_WALKS }.toSet()
        val missedDay = data.planned.firstOrNull { it.status == PlannedStatus.PLANNED && it.date.isBefore(today) }?.date?.dayOfWeek?.value
        state.value = state.value.copy(
            loading = false, review = review, profile = p, exercises = c.catalog.map(), changes = suggested,
            nextWeekStart = ws.plusWeeks(1), missedDay = missedDay,
        )
        rebuildPreview()
    }

    private fun adjusted(p: ProfileEntity, changes: Set<SuggestedChange>, missedDay: Int?): ProfileEntity {
        var out = p
        if (SuggestedChange.FEWER_DAYS in changes && p.workoutDays.size > 1) {
            // Drop the weekday that was missed this week if there is one, otherwise the last training day.
            val drop = missedDay?.takeIf { it in p.workoutDays } ?: p.workoutDays.maxOrNull()
            out = out.copy(workoutDays = p.workoutDays - setOfNotNull(drop))
        }
        if (SuggestedChange.SHORTER_SESSIONS in changes) {
            val steps = listOf(10, 15, 20, 30, 45, 60)
            out = out.copy(sessionMinutes = steps.lastOrNull { it < p.sessionMinutes } ?: p.sessionMinutes)
        }
        return out
    }

    private suspend fun rebuildPreview() {
        val s = state.value
        val p = s.profile ?: return
        val ws = s.nextWeekStart ?: return
        val today = LocalDate.now()
        val from = if (ws.isBefore(today)) today else null
        val preview = c.plans.previewWeek(ws, adjusted(p, s.changes, s.missedDay), from)
        state.value = state.value.copy(preview = preview)
    }

    fun toggle(change: SuggestedChange) = viewModelScope.launch {
        val s = state.value
        state.value = s.copy(changes = if (change in s.changes) s.changes - change else s.changes + change)
        rebuildPreview()
    }

    fun toggleDefault() { state.value = state.value.copy(makeDefault = !state.value.makeDefault) }

    fun accept() = viewModelScope.launch {
        val s = state.value
        val ws = s.nextWeekStart ?: return@launch
        val today = LocalDate.now()
        c.plans.applyWeek(ws, s.preview, if (ws.isBefore(today)) today else null)
        if (s.makeDefault && s.profile != null) c.profiles.save(adjusted(s.profile, s.changes, s.missedDay))
        s.review?.let { c.activity.markReviewed(it.weekStart, accepted = true) }
        state.value = s.copy(applied = true)
    }
}

private val fmt = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun WeeklyReviewScreen(week: String, onBack: () -> Unit, onTrain: () -> Unit, onAskCoach: (String) -> Unit) {
    val vm = appViewModel(key = "review-$week") { WeeklyReviewViewModel(it, week) }
    val s by vm.state.collectAsState()
    val r = s.review
    val u = s.profile?.unitSystem ?: com.fittrack.domain.model.UnitSystem.METRIC
    AppScaffold(
        title = r?.let { "Week of ${it.weekStart.format(fmt)}" } ?: "Weekly review",
        onBack = onBack,
        bottomBar = {
            if (r != null && !s.applied) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Dismiss") }
                    Button(onClick = vm::accept, enabled = s.preview.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Use this plan") }
                }
            }
        },
    ) { pad ->
        if (r == null) { Muted("Calculating…", modifier = Modifier.padding(pad).padding(16.dp)); return@AppScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard {
                    Text("Training", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    StatRow(listOf(
                        "planned done" to "${r.completedPlanned}/${r.planned - r.upcoming}",
                        "workouts" to "${r.totalWorkouts}",
                        "workout min" to "${r.workoutMinutes}",
                    ))
                    if (r.upcoming > 0) Muted("${r.upcoming} still to come this week", style = MaterialTheme.typography.bodySmall)
                    if (r.skipped > 0) Muted("${r.skipped} skipped", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                AppCard {
                    Text("Activity", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    StatRow(listOf(
                        "active days" to "${r.activityDays}",
                        "active min" to "${r.activeMinutes}",
                        "avg steps" to (r.avgSteps?.let { Units.grouped(it) } ?: "–"),
                    ))
                    if (r.stepDaysTracked > 0) Muted("Step goal reached on ${r.stepGoalDays} of ${r.stepDaysTracked} days", style = MaterialTheme.typography.bodySmall)
                    if (r.habitScheduled > 0) Muted("Habits: ${r.habitDone} of ${r.habitScheduled} done", style = MaterialTheme.typography.bodySmall)
                    r.weightAvgKg?.let { Muted("Average weight ${Units.formatWeight(it, u)}" +
                        (r.prevWeightAvgKg?.let { prev -> " (last week ${Units.formatWeight(prev, u)})" } ?: ""), style = MaterialTheme.typography.bodySmall) }
                    if (r.checkIns > 0) Muted("Check-ins: ${r.checkIns}" + (r.avgSleepHours?.let { " · avg sleep ${Units.num(it)} h" } ?: "") +
                        (r.avgEnergy?.let { " · energy ${Units.num(it)}/5" } ?: ""), style = MaterialTheme.typography.bodySmall)
                }
            }
            r.food?.let { f ->
                item {
                    AppCard {
                        Text("Food", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        StatRow(listOf(
                            "days logged" to "${f.daysLogged}",
                            "avg kcal" to (f.avgKcal?.let { Units.grouped(it) } ?: "–"),
                            "avg protein" to (f.avgProteinG?.let { "$it g" } ?: "–"),
                        ))
                        if (f.daysCounted in 1 until f.daysLogged) {
                            Muted("Averages use the ${f.daysCounted} days with foods logged.", style = MaterialTheme.typography.bodySmall)
                        }
                        s.profile?.proteinGoalG?.takeIf { f.daysCounted > 0 }?.let { g ->
                            Muted("Protein target ($g g) reached on ${f.proteinGoalDays} of ${f.daysCounted} day${if (f.daysCounted == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        f.avgFruitVeg?.let { Muted("Fruit & veg: ${Units.num(it)} servings a day on average", style = MaterialTheme.typography.bodySmall) }
                        Muted("Estimates from logged meals.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (r.observations.isNotEmpty()) {
                item { SectionTitle("What stood out") }
                r.observations.forEach { o ->
                    item {
                        AppCard {
                            Text(o.title, style = MaterialTheme.typography.titleSmall)
                            Muted(o.body, style = MaterialTheme.typography.bodySmall)
                            o.change?.takeIf { it == SuggestedChange.FEWER_DAYS || it == SuggestedChange.SHORTER_SESSIONS }?.let { ch ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = ch in s.changes, onCheckedChange = { vm.toggle(ch) })
                                    Text("Apply to next week: ${ch.label.lowercase()}")
                                }
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        val stood = r.observations.joinToString(" ") { "${it.title}: ${it.body}" }
                        fun n(count: Int, word: String) = "$count $word" + if (count == 1) "" else "s"
                        onAskCoach(
                            "Look at my week of ${r.weekStart.format(fmt)}. The app's review says: " +
                                "${r.completedPlanned} of ${n(r.planned - r.upcoming, "planned workout")} done, ${n(r.totalWorkouts, "workout")} in total, " +
                                "${r.activeMinutes} active minutes on ${n(r.activityDays, "day")}" +
                                (r.avgSteps?.let { ", about $it steps a day" } ?: "") + ". " +
                                (r.food?.takeIf { it.daysCounted > 0 }?.let { f ->
                                    "Food was logged on ${n(f.daysLogged, "day")}, averaging about ${f.avgKcal} kcal and ${f.avgProteinG} g protein. "
                                } ?: "") +
                                (if (stood.isNotBlank()) "It noted: $stood " else "") +
                                "What stands out to you, and what are up to three changes for next week?",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.AutoAwesome, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ask the coach about this week")
                }
            }
            if (r.prs.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Records this week", style = MaterialTheme.typography.titleSmall)
                        r.prs.take(5).forEach { pr ->
                            val ex = s.exercises[pr.exerciseId]
                            Text("${ex?.name ?: pr.exerciseId}: ${recordText(pr, ex, u)}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item {
                SectionTitle("Next week: ${s.nextWeekStart?.format(fmt) ?: ""}")
                if (s.applied) {
                    Banner("Plan saved. You can still move, shorten or swap anything.", Tone.POSITIVE, Icons.Filled.CheckCircle, onClick = onTrain)
                } else {
                    Muted("Preview only. Nothing changes until you tap “Use this plan”. Completed workouts are never touched.",
                        style = MaterialTheme.typography.bodySmall)
                    if (s.changes.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = s.makeDefault, onCheckedChange = { vm.toggleDefault() })
                            Text("Also make this my usual schedule")
                        }
                    }
                }
            }
            item {
                Column { s.profile?.let { PlanPreviewList(s.preview, s.exercises, it.unitSystem) } }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
