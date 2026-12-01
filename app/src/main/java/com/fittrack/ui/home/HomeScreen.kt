package com.fittrack.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.fittrack.ui.components.BigButton
import com.fittrack.ui.components.IconBubble
import com.fittrack.ui.components.ProgressRing
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.StatTile
import com.fittrack.ui.components.heroBrush
import com.fittrack.ui.theme.LocalChartColors
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.data.db.PlannedExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.domain.Units
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.activity.Sedentary
import com.fittrack.domain.activity.SedentaryMath
import com.fittrack.domain.nutrition.DayNutrition
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.readiness.Readiness
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.domain.review.ActivityMath
import com.fittrack.ui.activity.LogActivityDialog
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ProgressLine
import com.fittrack.ui.components.Tone
import com.fittrack.ui.components.ValueDialog
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.QuickWorkoutDialog
import com.fittrack.ui.train.dateLabel
import com.fittrack.ui.train.intensityLabel
import com.fittrack.ui.train.kindIcon
import com.fittrack.ui.workout.recordText
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Insight(val key: String, val text: String, val icon: ImageVector)

data class HomeState(
    val loaded: Boolean = false,
    val profile: ProfileEntity? = null,
    val settings: AppSettings = AppSettings(),
    val today: List<PlannedWorkoutEntity> = emptyList(),
    val todayExercises: List<PlannedExerciseEntity> = emptyList(),
    val missed: List<PlannedWorkoutEntity> = emptyList(),
    val active: WorkoutSessionEntity? = null,
    val checkIn: CheckInEntity? = null,
    val readiness: Readiness = ReadinessEngine.evaluate(null),
    val steps: DailyStepsEntity? = null,
    val activeMinutes: Int = 0,
    val waterMl: Int = 0,
    val food: DayNutrition? = null,
    val sedentary: Sedentary? = null,
    /** Last night, from the sleep log or the check-in. */
    val sleepMinutes: Int? = null,
    val habits: List<HabitEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val insight: Insight? = null,
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val today = LocalDate.now()
    val messages = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

    private val planFlow = combine(
        c.plans.observeRange(today.minusDays(3), today), c.plans.observeExercisesInRange(today, today), c.workouts.activeSession,
    ) { planned, ex, active -> Triple(planned, ex, active) }

    private data class DayBits(
        val steps: DailyStepsEntity?, val activeMin: Int, val water: Int, val food: DayNutrition, val lastMoved: Instant?,
    )

    private val activityFlow = combine(
        c.activity.steps(today, today), c.workouts.completedInRange(today, today), c.activity.activities(today, today),
        c.activity.water(today), c.nutrition.meals(today, today),
    ) { steps, sessions, acts, water, meals ->
        val lastMoved = (sessions.mapNotNull { it.endedAt } + acts.map { it.startAt.plusSeconds(it.durationSec.toLong()) }).maxOrNull()
        DayBits(
            ActivityMath.resolvedSteps(steps)[today],
            ActivityMath.activeMinutesByDate(sessions, acts)[today] ?: 0,
            water.sumOf { it.amountMl },
            NutritionMath.day(today, meals),
            lastMoved,
        )
    }

    private val habitFlow = combine(c.activity.habits, c.activity.habitLogs(today, today), c.activity.checkIn(today), c.activity.sleep(today, today)) { h, l, ci, sl ->
        lastNight = com.fittrack.domain.sleep.SleepMath.nights(sl)[today]?.durationMin
        Triple(h, l, ci)
    }
    @Volatile private var lastNight: Int? = null

    val state: StateFlow<HomeState> = combine(
        c.profiles.profile, c.settings.settings, planFlow, activityFlow,
        combine(habitFlow, c.workouts.allHistory, c.catalog.exercises) { a, b, e -> Triple(a, b, e) },
    ) { p, s, (planned, ex, active), (steps, activeMin, water, food, lastMoved), (habitTriple, history, exercises) ->
        val (habits, logs, ci) = habitTriple
        val exMap = exercises.associateBy { it.id }
        val todays = planned.filter { it.date == today }
        HomeState(
            loaded = true, profile = p, settings = s,
            today = todays, todayExercises = ex,
            missed = planned.filter { it.date.isBefore(today) && it.status == PlannedStatus.PLANNED && it.sessionId == null },
            active = active, checkIn = ci, readiness = ReadinessEngine.evaluate(ci),
            steps = steps, activeMinutes = activeMin, waterMl = water, food = food,
            sedentary = sedentary(steps, lastMoved, s),
            sleepMinutes = lastNight ?: ci?.sleepHours?.let { (it * 60).toInt() },
            habits = habits.filter { today.dayOfWeek.value in it.days }, habitLogs = logs,
            insight = insight(p, history, exMap, steps, todays, s.dismissedInsightKey),
            exercises = exMap,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    init {
        viewModelScope.launch {
            runCatching { c.plans.ensureCurrentWeek() }
            val s = c.settings.get()
            val stale = s.lastHealthSyncEpochMs?.let { System.currentTimeMillis() - it > 15 * 60_000 } ?: true
            if (s.healthConnectEnabled && stale) runCatching { c.health.sync(7) }
        }
    }

    /** Only during waking hours; sensor data when Health Connect has hourly steps, otherwise the app's own logs. */
    private fun sedentary(steps: DailyStepsEntity?, lastMoved: Instant?, s: AppSettings): Sedentary? {
        val now = LocalTime.now()
        val wake = SedentaryMath.wakeHour(s.quietEnd)
        if (now.hour < wake || (s.quietStart.isAfter(s.quietEnd) && !now.isBefore(s.quietStart))) return null
        SedentaryMath.decode(steps?.hourly)?.let { return SedentaryMath.fromHourly(it, wake, now.hour) }
        val dayStart = today.atTime(wake, 0).atZone(ZoneId.systemDefault()).toInstant()
        return SedentaryMath.fromLogs(lastMoved, dayStart, Instant.now())
    }

    private fun insight(
        p: ProfileEntity?, history: List<SetHistoryRow>, ex: Map<String, ExerciseEntity>, steps: DailyStepsEntity?,
        todays: List<PlannedWorkoutEntity>, dismissed: String?,
    ): Insight? {
        p ?: return null
        val recentSessions = history.filter { it.startedAt.isAfter(Instant.now().minus(Duration.ofDays(3))) }.map { it.sessionId }.distinct()
        val pr = recentSessions.firstNotNullOfOrNull { RecordsCalculator.prsInSession(it, history).firstOrNull() }
        val candidates = buildList {
            if (pr != null) add(Insight("pr-${pr.sessionId}-${pr.exerciseId}",
                "New record: ${ex[pr.exerciseId]?.name ?: "exercise"}: ${recordText(pr, ex[pr.exerciseId], p.unitSystem)}", Icons.Filled.EmojiEvents))
            val lastWorkout = history.maxOfOrNull { it.startedAt }
            if (todays.isEmpty() && (lastWorkout == null || lastWorkout.isBefore(Instant.now().minus(Duration.ofDays(7))))) {
                add(Insight("comeback-$today", "Even 10 minutes counts. A quick session keeps the habit going.", Icons.Filled.Timer))
            }
            if (steps != null && LocalTime.now().hour >= 15 && steps.steps < p.stepGoal / 2) {
                add(Insight("steps-$today", "A brisk 10-minute walk adds roughly 1,000 steps.", Icons.AutoMirrored.Filled.DirectionsWalk))
            }
        }
        return candidates.firstOrNull { it.key != dismissed }
    }

    fun start(id: String, onStarted: (String) -> Unit) = viewModelScope.launch {
        val active = c.workouts.getActive()
        if (active != null) { onStarted(active.id); return@launch }
        val p = c.plans.get(id) ?: return@launch
        onStarted(c.workouts.startFromPlanned(p, c.plans.getExercises(id), c.catalog.map()))
    }

    fun shortOnTime(minutes: Int, onPlanned: (String) -> Unit) = viewModelScope.launch {
        val w = state.value.today.firstOrNull { it.status == PlannedStatus.PLANNED && it.sessionId == null && it.kind != WorkoutKind.CARDIO }
        if (w != null) { c.plans.shorten(w.id, minutes); onPlanned(w.id) }
        else onPlanned(c.plans.createQuick(today, WorkoutKind.FULL_BODY, minutes))
    }

    fun quick(kind: WorkoutKind, minutes: Int, onPlanned: (String) -> Unit) = viewModelScope.launch { onPlanned(c.plans.createQuick(today, kind, minutes)) }
    fun missedToday(w: PlannedWorkoutEntity) = viewModelScope.launch { c.plans.move(w.id, today); messages.emit("Moved to today") }
    fun missedLater(w: PlannedWorkoutEntity) = viewModelScope.launch {
        val d = c.plans.nextFreeDay(today)
        c.plans.move(w.id, d)
        messages.emit("Moved to ${dateLabel(d)}")
    }
    fun skip(w: PlannedWorkoutEntity) = viewModelScope.launch { c.plans.setStatus(w.id, PlannedStatus.SKIPPED) }
    fun addWater(ml: Int) = viewModelScope.launch { c.activity.addWater(ml) }
    fun tapHabit(id: String) = viewModelScope.launch { c.activity.tapHabit(id) }
    fun setSteps(v: Int) = viewModelScope.launch { c.activity.setManualSteps(today, v) }
    fun addWeight(display: Double) = viewModelScope.launch {
        c.activity.addMetric(MetricType.WEIGHT, Units.displayToKg(display, state.value.profile?.unitSystem ?: com.fittrack.domain.model.UnitSystem.METRIC))
        messages.emit("Weight saved")
    }
    fun logActivity(a: com.fittrack.data.db.ActivityLogEntity) = viewModelScope.launch { c.activity.saveActivity(a); messages.emit("Activity saved") }
    fun logCardioFor(w: PlannedWorkoutEntity, a: com.fittrack.data.db.ActivityLogEntity) = viewModelScope.launch {
        c.activity.saveActivity(a); c.plans.markCardioDone(w.id, a.id); messages.emit("Logged. Nice work.")
    }
    fun dismissInsight(key: String) = viewModelScope.launch { c.settings.update { it.copy(dismissedInsightKey = key) } }
}


@Composable
fun HomeScreen(
    onOpenPlanned: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onCheckIn: () -> Unit,
    onHabits: () -> Unit,
    onCoach: (prompt: String?, task: CoachTask) -> Unit,
    onLogMeal: () -> Unit,
    onPhotoMeal: () -> Unit,
    onFood: () -> Unit,
    onActivity: () -> Unit,
    onSleep: () -> Unit,
) {
    var mealChoice by remember { mutableStateOf(false) }
    val vm = appViewModel { HomeViewModel(it) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var shortOpen by remember { mutableStateOf(false) }
    var quickOpen by remember { mutableStateOf(false) }
    var activityOpen by remember { mutableStateOf<PlannedWorkoutEntity?>(null) }
    var activityFree by remember { mutableStateOf(false) }
    var weightOpen by remember { mutableStateOf(false) }
    var stepsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }
    val p = s.profile
    val today = LocalDate.now()
    val chart = LocalChartColors.current

    Scaffold(snackbarHost = { SnackbarHost(snack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        if (!s.loaded || p == null) return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                val hour = LocalTime.now().hour
                val greet = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Muted(greet + (p.displayName?.let { ", $it" } ?: "") + "!", style = MaterialTheme.typography.bodyLarge)
                        Text("Let's stay on track 💪", style = MaterialTheme.typography.headlineSmall)
                        Muted(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), style = MaterialTheme.typography.labelMedium)
                    }
                    FilledIconButton(
                        onClick = { onCoach(null, CoachTask.ANSWER) }, modifier = Modifier.size(52.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                    ) { Icon(Icons.Filled.AutoAwesome, "Ask the coach") }
                }
            }
            s.active?.let { a ->
                item { Banner("Workout in progress: ${a.title}. Tap to resume.", Tone.POSITIVE, Icons.Filled.PlayArrow) { onOpenSession(a.id) } }
            }
            s.missed.firstOrNull()?.let { m ->
                item {
                    AppCard {
                        Text("${dateLabel(m.date)}'s ${m.title} didn't happen. No problem.", style = MaterialTheme.typography.titleSmall)
                        Muted("Pick it back up, or let it go. There's nothing to catch up on.", style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.missedToday(m) }) { Text("Do it today") }
                            TextButton(onClick = { vm.missedLater(m) }) { Text("Next free day") }
                            TextButton(onClick = { vm.skip(m) }) { Text("Let it go") }
                        }
                    }
                }
            }
            item { DailyRingCard(s, p, onOpen = onActivity, onEnterSteps = { stepsOpen = true }, onFood = onFood) }
            // Today's plan
            if (s.today.isEmpty()) {
                item {
                    AppCard(brush = heroBrush()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Muted("Today", style = MaterialTheme.typography.labelLarge)
                                Text("Rest day", style = MaterialTheme.typography.headlineSmall)
                                Muted("Recovery is part of training. A walk or some mobility is a nice option if you feel like moving.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.width(12.dp))
                            GlowIcon(Icons.Filled.SelfImprovement, MaterialTheme.colorScheme.secondary)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { quickOpen = true }) { Text("Quick workout") }
                            OutlinedButton(onClick = { activityFree = true }) { Text("Log activity") }
                        }
                    }
                }
            }
            // The readiness hint goes on the next open strength session only, not on every card.
            val hintFor = s.today.firstOrNull { it.status == PlannedStatus.PLANNED && it.sessionId == null && it.kind != WorkoutKind.CARDIO }?.id
            s.today.forEach { w ->
                item(key = w.id) {
                    TodayCard(w, s, showReadinessHint = w.id == hintFor, onOpen = onOpenPlanned, onStart = { vm.start(w.id, onOpenSession) },
                        onShort = { shortOpen = true }, onLogCardio = { activityOpen = w })
                }
            }
            item { SectionTitle("Your wellness at a glance") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val r = s.readiness
                    StatTile(
                        Icons.Filled.Favorite,
                        when (r.level) { ReadinessLevel.GOOD -> "Good"; ReadinessLevel.OK -> "Okay"; ReadinessLevel.LOW -> "Easy day"; ReadinessLevel.UNKNOWN -> "Check in" },
                        "Readiness",
                        if (r.level == ReadinessLevel.LOW) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        Modifier.weight(1f), onClick = onCheckIn,
                    )
                    StatTile(Icons.Filled.Bedtime, s.sleepMinutes?.let { com.fittrack.domain.sleep.SleepMath.label(it).replace(" min", "m") } ?: "–", "Sleep",
                        MaterialTheme.colorScheme.secondary, Modifier.weight(1f), onClick = onSleep)
                    StatTile(Icons.Filled.WaterDrop, if (s.waterMl >= 1000) "${Units.num(s.waterMl / 1000.0)} L" else "${s.waterMl} ml",
                        p.waterGoalMl?.let { "Water / ${Units.num(it / 1000.0)} L" } ?: "Water", chart.blue, Modifier.weight(1f), onClick = onActivity)
                }
            }
            s.readiness.takeIf { it.level != ReadinessLevel.UNKNOWN }?.let { r ->
                item { Muted("Check-in: ${r.recommendation}", style = MaterialTheme.typography.bodySmall) }
            }
            // Quick add
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    QuickAction(Icons.AutoMirrored.Filled.DirectionsWalk, "Activity", chart.green) { activityFree = true }
                    QuickAction(Icons.Filled.MonitorWeight, "Weight", chart.violet) { weightOpen = true }
                    QuickAction(Icons.Filled.WaterDrop, "+250 ml", chart.blue) { vm.addWater(250) }
                    if (s.settings.nutritionEnabled) QuickAction(Icons.Filled.Restaurant, "Meal", chart.amber) { mealChoice = true }
                    QuickAction(Icons.Filled.Bedtime, "Check-in", chart.violet) { onCheckIn() }
                    QuickAction(Icons.Filled.AutoAwesome, "Coach", MaterialTheme.colorScheme.primary) { onCoach(null, CoachTask.ANSWER) }
                }
            }
            if (s.habits.isNotEmpty()) {
                item {
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Habits today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = onHabits) { Text("Manage") }
                        }
                        ChipSelector(s.habits, s.habits.filter { h -> (s.habitLogs.firstOrNull { it.habitId == h.id }?.count ?: 0) >= h.targetPerDay }.toSet(),
                            { h -> val count = s.habitLogs.firstOrNull { it.habitId == h.id }?.count ?: 0
                                if (h.targetPerDay > 1) "${h.name} $count/${h.targetPerDay}" else h.name },
                            { h -> vm.tapHabit(h.id) })
                    }
                }
            }
            s.insight?.let { ins ->
                item {
                    AppCard(brush = heroBrush()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(ins.icon, MaterialTheme.colorScheme.tertiary, size = 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(ins.text, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.dismissInsight(ins.key) }) { Icon(Icons.Filled.Close, contentDescription = "Dismiss") }
                        }
                        TextButton(onClick = { onCoach("The app showed me this insight: \"${ins.text}\". What's behind it, and what should I do about it?", CoachTask.EXPLAIN) }) {
                            Text("Ask the coach about this")
                        }
                    }
                }
            }
        }
    }

    if (mealChoice) {
        AlertDialog(
            onDismissRequest = { mealChoice = false },
            title = { Text("Log a meal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Snap a photo", { mealChoice = false; onPhotoMeal() }, icon = Icons.Filled.PhotoCamera)
                    BigButton("Pick foods yourself", { mealChoice = false; onLogMeal() }, secondary = true)
                    Muted("Photo estimates use the AI coach and are rough; you check the amounts before saving.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { TextButton(onClick = { mealChoice = false }) { Text("Cancel") } },
        )
    }
    if (shortOpen) {
        AlertDialog(
            onDismissRequest = { shortOpen = false },
            title = { Text("Short on time?") },
            text = {
                Column {
                    Muted("Today's session is trimmed to fit: main lifts kept, accessories cut. You can restore it later.")
                    Spacer(Modifier.height(8.dp))
                    ChipSelector(listOf(10, 15, 20, 30), emptySet(), { "$it min" }, { m -> shortOpen = false; vm.shortOnTime(m, onOpenPlanned) })
                }
            },
            confirmButton = { TextButton(onClick = { shortOpen = false }) { Text("Cancel") } },
        )
    }
    if (quickOpen) QuickWorkoutDialog(minOf(20, p?.sessionMinutes ?: 20), onCreate = { k, m -> vm.quick(k, m, onOpenPlanned) }, onDismiss = { quickOpen = false })
    if (activityFree && p != null) LogActivityDialog(p.unitSystem, onSave = vm::logActivity, onDismiss = { activityFree = false })
    activityOpen?.let { w ->
        if (p != null) LogActivityDialog(p.unitSystem, w.activityType ?: com.fittrack.domain.model.ActivityType.WALK, w.targetMinutes,
            onSave = { vm.logCardioFor(w, it) }, onDismiss = { activityOpen = null })
    }
    if (weightOpen && p != null) ValueDialog("Log weight", "Weight", suffix = Units.weightUnit(p.unitSystem),
        help = "Weigh at a similar time each day; the weekly trend matters more than any single reading.",
        onSave = vm::addWeight, onDismiss = { weightOpen = false })
    if (stepsOpen) ValueDialog("Steps today", "Steps", initial = s.steps?.takeIf { it.source == DataSource.MANUAL }?.steps?.toString() ?: "",
        decimal = false, onSave = { vm.setSteps(it.toInt()) }, onDismiss = { stepsOpen = false })
}

/** The day at a glance: one goal ring (steps and active minutes together) with the numbers beside it. */
@Composable
private fun DailyRingCard(s: HomeState, p: ProfileEntity, onOpen: () -> Unit, onEnterSteps: () -> Unit, onFood: () -> Unit) {
    val chart = LocalChartColors.current
    val steps = s.steps?.steps ?: 0
    val fSteps = (steps / p.stepGoal.coerceAtLeast(1).toFloat()).coerceAtMost(1f)
    val fActive = (s.activeMinutes / p.activeMinutesGoal.coerceAtLeast(1).toFloat()).coerceAtMost(1f)
    val pct = ((fSteps + fActive) / 2f * 100).roundToInt()
    AppCard(onClick = onOpen, brush = heroBrush()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                pct / 100f, size = 150.dp, stroke = 14.dp,
                modifier = Modifier.semantics {
                    contentDescription = "Daily goal $pct percent: ${Units.grouped(steps)} of ${Units.grouped(p.stepGoal)} steps, " +
                        "${s.activeMinutes} of ${p.activeMinutesGoal} active minutes"
                },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$pct%", style = MaterialTheme.typography.displaySmall)
                    Muted("Daily goal", style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricLine(Icons.AutoMirrored.Filled.DirectionsWalk, chart.green, Units.grouped(steps), "of ${Units.grouped(p.stepGoal)} steps")
                MetricLine(Icons.Filled.Timer, chart.amber, "${s.activeMinutes} min", "of ${p.activeMinutesGoal} active")
                val food = s.food
                if (s.settings.nutritionEnabled && food != null && food.itemCount > 0) {
                    MetricLine(Icons.Filled.LocalFireDepartment, chart.violet, Units.grouped(food.totals.kcal.roundToInt()), "kcal eaten", onFood)
                } else {
                    MetricLine(Icons.Filled.WaterDrop, chart.blue, "${Units.grouped(s.waterMl)} ml", "water")
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val stepCounter = com.fittrack.ui.navigation.appContainer().phoneSteps
        val hasStepSensor = remember { stepCounter.hasSensor() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(
                when (s.steps?.source) {
                    DataSource.HEALTH_CONNECT -> "Steps from Health Connect" + (s.settings.lastHealthSyncEpochMs?.let {
                        " · updated " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                    } ?: "")
                    DataSource.PHONE -> "Steps counted by this phone"
                    DataSource.MANUAL -> "Steps entered by you"
                    else -> if (hasStepSensor) "Turn on step counting in Profile → Steps, or enter steps yourself"
                    else "Connect Health Connect in Profile, or enter steps yourself"
                },
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f),
            )
            if (s.steps?.source != DataSource.HEALTH_CONNECT && s.steps?.source != DataSource.PHONE) TextButton(onClick = onEnterSteps) { Text("Enter steps") }
        }
        val food = s.food
        if (s.settings.nutritionEnabled && food != null) {
            p.proteinGoalG?.let { goal ->
                Spacer(Modifier.height(6.dp))
                ProgressLine("Protein", (food.totals.proteinG / goal).toFloat(), "${Units.num(food.totals.proteinG, 0)} / $goal g",
                    modifier = Modifier.clickable(onClick = onFood), color = chart.violet)
            }
        }
        p.waterGoalMl?.let { goal ->
            Spacer(Modifier.height(8.dp))
            ProgressLine("Water", s.waterMl / goal.toFloat(), "${Units.grouped(s.waterMl)} / ${Units.grouped(goal)} ml", color = chart.blue)
        }
        s.sedentary?.let { sed ->
            SedentaryMath.describe(sed)?.let { line ->
                Muted(line + if (sed.fromSensor) " (Health Connect steps)" else " (from what you've logged)",
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun MetricLine(icon: ImageVector, tint: Color, value: String, label: String, onClick: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Muted(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** A big icon on a soft glow, standing in for the photos in hero cards. */
@Composable
private fun GlowIcon(icon: ImageVector, tint: Color, size: androidx.compose.ui.unit.Dp = 92.dp) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.35f), tint.copy(alpha = 0.06f)))),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.48f)) }
}

@Composable
private fun TodayCard(
    w: PlannedWorkoutEntity, s: HomeState, showReadinessHint: Boolean,
    onOpen: (String) -> Unit, onStart: () -> Unit, onShort: () -> Unit, onLogCardio: () -> Unit,
) {
    val items = s.todayExercises.filter { it.plannedWorkoutId == w.id && !it.dropped }
    AppCard(onClick = { onOpen(w.id) }, brush = heroBrush()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Muted("Today's workout", style = MaterialTheme.typography.labelLarge)
                Text(w.title, style = MaterialTheme.typography.headlineSmall)
                Muted("~${w.estimatedMinutes} min · ${intensityLabel(w.intensity)}" + if (items.isNotEmpty()) " · ${items.size} exercises" else "",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(12.dp))
            GlowIcon(kindIcon(w.kind), MaterialTheme.colorScheme.primary)
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(items.joinToString(" · ") { s.exercises[it.exerciseId]?.name ?: it.exerciseId }, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(14.dp))
        when (w.status) {
            PlannedStatus.COMPLETED -> Banner("Done for today. Nice work.", Tone.POSITIVE, Icons.Filled.CheckCircle)
            PlannedStatus.SKIPPED -> Muted("Skipped. That's fine.")
            PlannedStatus.PLANNED -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (w.kind == WorkoutKind.CARDIO) {
                    Button(onClick = onLogCardio, modifier = Modifier.height(48.dp)) { Text("Log it") }
                } else {
                    Button(onClick = onStart, modifier = Modifier.height(48.dp)) {
                        Text(if (w.sessionId != null) "Resume" else "Start workout"); Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    }
                    if (w.sessionId == null) TextButton(onClick = onShort) { Text("Short on time") }
                }
            }
        }
        if (s.readiness.level == ReadinessLevel.LOW && showReadinessHint) {
            Spacer(Modifier.height(10.dp))
            Banner("Check-in suggests an easier day. Shorten it, swap for a walk, or rest. Your call.", Tone.WARNING, Icons.Filled.Lightbulb)
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = label, tint = tint) }
        Spacer(Modifier.height(6.dp))
        Muted(label, style = MaterialTheme.typography.labelSmall)
    }
}
