package com.fittrack.ui.activity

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Timer
import com.fittrack.ui.components.BarChart
import com.fittrack.ui.components.ChartPoint
import com.fittrack.ui.components.StatTile
import com.fittrack.ui.components.heroBrush
import com.fittrack.ui.theme.LocalChartColors
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.ReminderEventEntity
import com.fittrack.data.db.WaterLogEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.WaterContainer
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.ReminderAction
import com.fittrack.domain.model.ReminderType
import com.fittrack.domain.nutrition.DayNutrition
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.planner.MovementBreaks
import com.fittrack.domain.sleep.SleepMath
import com.fittrack.domain.sleep.SleepSummary
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.domain.review.ActivityMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.LabeledValue
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ProgressLine
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.Tone
import com.fittrack.ui.components.ValueDialog
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class ActivityState(
    val profile: ProfileEntity? = null,
    val settings: AppSettings = AppSettings(),
    val steps: List<DailyStepsEntity> = emptyList(),
    val activities: List<ActivityLogEntity> = emptyList(),
    val activeMinutesToday: Int = 0,
    val water: List<WaterLogEntity> = emptyList(),
    val habits: List<HabitEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val events: List<ReminderEventEntity> = emptyList(),
    val checkIn: CheckInEntity? = null,
    val food: DayNutrition? = null,
    val sleep: SleepSummary? = null,
)

class ActivityViewModel(private val c: AppContainer) : ViewModel() {
    private val today = LocalDate.now()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private val startOfDay = today.atStartOfDay(ZoneId.systemDefault()).toInstant()

    val state: StateFlow<ActivityState> = combine(
        combine(c.profiles.profile, c.settings.settings) { p, s -> p to s },
        combine(c.activity.steps(today.minusDays(6), today), c.activity.activities(today.minusDays(13), today), c.workouts.completedInRange(today, today)) { st, a, w ->
            Triple(st, a, ActivityMath.activeMinutesByDate(w, a.filter { it.date == today })[today] ?: 0)
        },
        combine(c.activity.water(today), c.nutrition.meals(today, today)) { w, m -> w to NutritionMath.day(today, m) },
        combine(c.activity.habits, c.activity.habitLogs(today, today)) { h, l -> h to l },
        combine(c.activity.reminderEventsSince(startOfDay), c.activity.checkIn(today), c.activity.sleep(today.minusDays(13), today)) { e, ci, sl ->
            Triple(e, ci, SleepMath.summary(sl, today))
        },
    ) { (p, s), (st, acts, mins), (water, food), (h, l), (ev, ci, sleep) ->
        ActivityState(p, s, st, acts, mins, water, h.filter { today.dayOfWeek.value in it.days }, l, ev, ci, food, sleep)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActivityState())

    fun setSteps(v: Int?) = viewModelScope.launch { c.activity.setManualSteps(today, v) }
    fun save(a: ActivityLogEntity) = viewModelScope.launch { c.activity.saveActivity(a) }
    fun delete(id: String) = viewModelScope.launch { c.activity.deleteActivity(id) }
    fun addWater(ml: Int) = viewModelScope.launch { c.activity.addWater(ml) }
    fun setContainers(list: List<WaterContainer>) = viewModelScope.launch { c.settings.update { it.copy(waterContainers = list) } }
    fun deleteWater(id: String) = viewModelScope.launch { c.activity.deleteWater(id) }
    fun tapHabit(id: String) = viewModelScope.launch { c.activity.tapHabit(id) }
    fun breakDone(title: String) = viewModelScope.launch { c.activity.logMovementBreak(2, title); messages.emit("Break logged. Nice.") }
    fun lengthenInterval() = viewModelScope.launch {
        c.settings.update { it.copy(movementIntervalMin = (it.movementIntervalMin + 30).coerceAtMost(180)) }
        c.reminders.rescheduleAll()
        messages.emit("Reminders now every ${c.settings.get().movementIntervalMin} min")
    }
    fun sync() = viewModelScope.launch {
        val r = c.health.sync(14)
        messages.emit(r.error ?: "Synced ${r.days} days, ${r.activities} activities")
    }
}

@Composable
fun ActivityScreen(
    onCheckIn: () -> Unit, onHabits: () -> Unit, onReminders: () -> Unit, onDescribe: () -> Unit,
    onFood: () -> Unit, onLogMeal: () -> Unit, onPhotoMeal: () -> Unit, onSleep: () -> Unit,
) {
    val vm = appViewModel { ActivityViewModel(it) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var logOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ActivityLogEntity?>(null) }
    var stepsOpen by remember { mutableStateOf(false) }
    var waterOpen by remember { mutableStateOf(false) }
    var containersOpen by remember { mutableStateOf(false) }
    var breakSeed by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }
    val p = s.profile ?: return
    val today = LocalDate.now()
    val resolved = ActivityMath.resolvedSteps(s.steps)[today]
    val container = com.fittrack.ui.navigation.appContainer()
    val phoneSensor = remember { container.phoneSteps.hasSensor() }
    val enablePhoneSteps = rememberPhoneStepsEnabler { msg ->
        scope.launch { snack.showSnackbar(msg ?: "Counting steps with this phone. A quiet notification shows today's count.") }
    }

    AppScaffold(
        title = "Activity",
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { logOpen = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Log activity") })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard(brush = heroBrush()) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(resolved?.steps?.let { Units.grouped(it) } ?: "0", style = MaterialTheme.typography.displayMedium)
                            Muted("Steps today", style = MaterialTheme.typography.labelLarge)
                        }
                        Text("/ ${Units.grouped(p.stepGoal)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        if (s.settings.healthConnectEnabled) IconButton(onClick = vm::sync) { Icon(Icons.Filled.Refresh, "Sync Health Connect") }
                    }
                    Spacer(Modifier.height(10.dp))
                    ProgressLine("Step goal", (resolved?.steps ?: 0) / p.stepGoal.coerceAtLeast(1).toFloat(),
                        "${((resolved?.steps ?: 0) * 100 / p.stepGoal.coerceAtLeast(1)).coerceAtMost(999)}%")
                    Spacer(Modifier.height(16.dp))
                    val byDay = ActivityMath.resolvedSteps(s.steps)
                    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
                    BarChart(
                        days.map { d ->
                            val st = byDay[d]?.steps
                            ChartPoint(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                                (st ?: 0).toFloat(), if (st == null) "no steps logged" else "${Units.grouped(st)} steps")
                        },
                        goal = p.stepGoal.toFloat(), goalLabel = "Goal", height = 150.dp,
                        yFormat = { Units.grouped(it.toInt()) },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Muted(
                            when (resolved?.source) {
                                DataSource.HEALTH_CONNECT -> "Today from Health Connect"
                                DataSource.PHONE -> "Today counted by this phone"
                                DataSource.MANUAL -> "Today entered by you"
                                else -> "No steps logged today"
                            }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { stepsOpen = true }) {
                            Text(if (s.steps.any { it.date == today && it.source == DataSource.MANUAL }) "Edit manual" else "Enter manually")
                        }
                    }
                    if (!s.settings.phoneStepsEnabled && phoneSensor) {
                        com.fittrack.ui.components.BigButton("Count steps with this phone", { enablePhoneSteps() },
                            icon = Icons.AutoMirrored.Filled.DirectionsWalk, secondary = true, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val chart = LocalChartColors.current
                    StatTile(Icons.Filled.Place, resolved?.distanceM?.let { Units.formatDistance(it, p.unitSystem) } ?: "–", "Distance", chart.blue, Modifier.weight(1f))
                    StatTile(Icons.Filled.Timer, "${s.activeMinutesToday} min", "Active time", chart.amber, Modifier.weight(1f))
                    resolved?.activeKcal?.takeIf { it > 0 }?.let {
                        StatTile(Icons.Filled.LocalFireDepartment, Units.grouped(it.toInt()), "Active kcal*", chart.violet, Modifier.weight(1f))
                    }
                }
                if ((resolved?.activeKcal ?: 0.0) > 0) {
                    Muted("*Your device's estimate via Health Connect.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item { MovementCard(s, breakSeed, onTakeBreak = { breakSeed = (breakSeed + 1).coerceAtLeast(LocalTime.now().minute) },
                onAnother = { breakSeed += 1 }, onDone = { t -> vm.breakDone(t); breakSeed = -1 }, onClose = { breakSeed = -1 },
                onReminders = onReminders, onLengthen = vm::lengthenInterval) }
            item {
                AppCard {
                    val total = s.water.sumOf { it.amountMl }
                    Text("Water", style = MaterialTheme.typography.titleMedium)
                    val goal = p.waterGoalMl
                    if (goal != null) ProgressLine("Today", total / goal.toFloat(), "${Units.grouped(total)} / ${Units.grouped(goal)} ml")
                    else Muted("${Units.grouped(total)} ml today · no target set (that's fine)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        val pad = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        s.settings.waterContainers.forEach { wc ->
                            FilledTonalButton(onClick = { vm.addWater(wc.ml) }, contentPadding = pad) { Text("${wc.name} · ${wc.ml} ml") }
                        }
                        OutlinedButton(onClick = { waterOpen = true }, contentPadding = pad) { Text("Other") }
                        TextButton(onClick = { containersOpen = true }) { Text("Edit") }
                    }
                    if (s.water.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            s.water.forEach { w ->
                                val t = w.at.atZone(ZoneId.systemDefault()).toLocalTime()
                                FilterChip(selected = false, onClick = { vm.deleteWater(w.id) },
                                    label = { Text("${w.amountMl} ml · ${formatTime(t)}") }, trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.padding(0.dp)) })
                            }
                        }
                    }
                }
            }
            if (s.settings.nutritionEnabled) item { FoodCard(s.food, p, onFood, onLogMeal, onPhotoMeal) }
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Habits", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onHabits) { Text("Manage") }
                    }
                    if (s.habits.isEmpty()) Muted("Add small habits like a walk after lunch or taking the stairs.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.habits.forEach { h ->
                            val count = s.habitLogs.firstOrNull { it.habitId == h.id }?.count ?: 0
                            FilterChip(selected = count >= h.targetPerDay, onClick = { vm.tapHabit(h.id) },
                                label = { Text(if (h.targetPerDay > 1) "${h.name} $count/${h.targetPerDay}" else h.name) })
                        }
                    }
                }
            }
            item {
                AppCard(onClick = onSleep) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sleep", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onSleep) { Text(if (s.sleep?.lastNight == null) "Log last night" else "Open") }
                    }
                    val sl = s.sleep
                    val last = sl?.lastNight
                    Muted(
                        listOfNotNull(
                            last?.let { "Last night ${SleepMath.label(it.durationMin)}" } ?: "Last night not logged",
                            sl?.avg7?.let { "7-night average ${SleepMath.label((it * 60).toInt())}" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                val r = ReadinessEngine.evaluate(s.checkIn)
                AppCard(onClick = onCheckIn) {
                    Text("Daily check-in", style = MaterialTheme.typography.titleMedium)
                    if (r.level == ReadinessLevel.UNKNOWN) Muted("Not done today. Optional, takes 30 seconds.")
                    else { Text(r.level.label); Muted(r.recommendation, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item { SectionTitle("Last 2 weeks", action = "Describe it", onAction = onDescribe) }
            if (s.activities.isEmpty()) item { Muted("Walks, runs, rides and anything else you log show up here.") }
            items(s.activities, key = { it.id }) { a ->
                AppCard(onClick = { if (a.source == DataSource.MANUAL || a.source == DataSource.AI) editing = a }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (a.type == com.fittrack.domain.model.ActivityType.MOVEMENT_BREAK) Icons.Filled.SelfImprovement else Icons.AutoMirrored.Filled.DirectionsWalk,
                            null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title ?: a.type.label, style = MaterialTheme.typography.titleSmall)
                            Muted(listOfNotNull(dateLabel(a.date), "${a.durationSec / 60} min", a.distanceM?.let { Units.formatDistance(it, p.unitSystem) })
                                .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                        if (a.source == DataSource.HEALTH_CONNECT) Tag("Health Connect")
                        if (a.source == DataSource.AI) Tag("Coach")
                        IconButton(onClick = { vm.delete(a.id) }) { Icon(Icons.Filled.Close, "Delete activity") }
                    }
                }
            }
        }
    }
    if (logOpen) LogActivityDialog(p.unitSystem, onSave = vm::save, onDismiss = { logOpen = false })
    editing?.let { a -> LogActivityDialog(p.unitSystem, existing = a, onSave = vm::save, onDismiss = { editing = null }) }
    if (stepsOpen) ValueDialog("Steps today", "Steps", s.steps.firstOrNull { it.date == today && it.source == DataSource.MANUAL }?.steps?.toString() ?: "",
        decimal = false, help = "Health Connect data, when available, is shown instead of manual entries.",
        onSave = { vm.setSteps(it.toInt()) }, onDismiss = { stepsOpen = false })
    if (waterOpen) ValueDialog("Add water", "Amount", suffix = "ml", decimal = false, onSave = { vm.addWater(it.toInt()) }, onDismiss = { waterOpen = false })
    if (containersOpen) WaterContainersDialog(s.settings.waterContainers, onSave = vm::setContainers, onDismiss = { containersOpen = false })
}

/** Your own cups and bottles for one-tap water logging (spec §6.10 "custom containers"). */
@Composable
private fun WaterContainersDialog(initial: List<WaterContainer>, onSave: (List<WaterContainer>) -> Unit, onDismiss: () -> Unit) {
    var list by remember { mutableStateOf(initial) }
    var name by remember { mutableStateOf("") }
    var ml by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Water containers") },
        text = {
            Column {
                list.forEachIndexed { i, wc ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${wc.name} · ${wc.ml} ml", modifier = Modifier.weight(1f))
                        IconButton(onClick = { list = list.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Filled.Close, "Remove ${wc.name}") }
                    }
                }
                if (list.size < 6) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1.3f))
                        com.fittrack.ui.components.NumberField(ml, { ml = it }, "ml", Modifier.weight(1f), decimal = false)
                    }
                    TextButton(
                        enabled = name.isNotBlank() && (ml.toIntOrNull() ?: 0) in 20..3000,
                        onClick = { list = list + WaterContainer(name.trim().take(20), ml.toInt()); name = ""; ml = "" },
                    ) { Text("Add") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(list); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FoodCard(day: DayNutrition?, p: ProfileEntity, onOpen: () -> Unit, onLog: () -> Unit, onPhoto: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Food", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onPhoto) { Icon(Icons.Filled.PhotoCamera, "Meal from a photo", tint = MaterialTheme.colorScheme.primary) }
            TextButton(onClick = onLog) { Text("Log meal") }
        }
        when {
            day == null || day.meals == 0 -> Muted("Nothing logged today. Log foods for an estimate, or just how a meal went.",
                style = MaterialTheme.typography.bodySmall)
            day.itemCount == 0 -> Muted("${day.meals} quick log${if (day.meals == 1) "" else "s"} today", style = MaterialTheme.typography.bodySmall)
            else -> {
                Muted("${day.meals} meal${if (day.meals == 1) "" else "s"} · ≈ ${day.totals.short()}", style = MaterialTheme.typography.bodySmall)
                p.proteinGoalG?.let { goal ->
                    Spacer(Modifier.height(6.dp))
                    ProgressLine("Protein", (day.totals.proteinG / goal).toFloat(), "${Units.num(day.totals.proteinG, 0)} / $goal g")
                }
            }
        }
    }
}

@Composable
private fun MovementCard(
    s: ActivityState, seed: Int, onTakeBreak: () -> Unit, onAnother: () -> Unit, onDone: (String) -> Unit, onClose: () -> Unit,
    onReminders: () -> Unit, onLengthen: () -> Unit,
) {
    val set = s.settings
    val ev = s.events.filter { it.type == ReminderType.MOVEMENT_BREAK }
    val done = ev.count { it.action == ReminderAction.DONE }
    val snoozed = ev.count { it.action == ReminderAction.SNOOZED }
    val dismissed = ev.count { it.action == ReminderAction.DISMISSED }
    AppCard {
        Text("Movement breaks", style = MaterialTheme.typography.titleMedium)
        if (set.movementReminders) {
            Muted("Every ${set.movementIntervalMin} min, ${formatTime(set.workStart)}–${formatTime(set.workEnd)} on work days. " +
                "Timing can drift a few minutes on Android.", style = MaterialTheme.typography.bodySmall)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("Reminders are off", modifier = Modifier.weight(1f))
                TextButton(onClick = onReminders) { Text("Set up") }
            }
        }
        Muted("Today: $done done" + (if (snoozed > 0) " · $snoozed snoozed" else "") + (if (dismissed > 0) " · $dismissed dismissed" else ""),
            style = MaterialTheme.typography.labelMedium)
        if (set.movementReminders && dismissed >= 3 && dismissed > done) {
            Banner("Lots of dismissals today. A longer interval might suit you better.", Tone.INFO, onClick = onLengthen)
        }
        Spacer(Modifier.height(8.dp))
        if (seed < 0) {
            FilledTonalButton(onClick = onTakeBreak) { Text("Take a break now") }
        } else {
            val idea = MovementBreaks.pick(s.profile, seed)
            AppCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                Text(idea.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(idea.detail, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onDone(idea.title) }) { Text("Done") }
                    TextButton(onClick = onAnother) { Text("Another idea") }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}
