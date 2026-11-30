package com.fittrack.ui.train

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.PlannedExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class TrainState(
    val profile: ProfileEntity? = null,
    val weekStart: LocalDate = LocalDate.now(),
    val planned: List<PlannedWorkoutEntity> = emptyList(),
    val plannedExercises: List<PlannedExerciseEntity> = emptyList(),
    val templates: List<TemplateEntity> = emptyList(),
    val templateExercises: List<TemplateExerciseEntity> = emptyList(),
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val active: WorkoutSessionEntity? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TrainViewModel(private val c: AppContainer) : ViewModel() {
    private val weekOffset = MutableStateFlow(0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val state: StateFlow<TrainState> = combine(c.profiles.profile, weekOffset) { p, off -> p to off }
        .flatMapLatest { (p, off) ->
            val ws = c.plans.weekStart(LocalDate.now(), p).plusWeeks(off.toLong())
            val end = ws.plusDays(6)
            combine(
                c.plans.observeRange(ws, end), c.plans.observeExercisesInRange(ws, end),
                combine(c.catalog.templates, c.catalog.templateExercises) { t, te -> t to te },
                c.catalog.exercises, c.workouts.activeSession,
            ) { planned, pe, (t, te), ex, active ->
                TrainState(p, ws, planned, pe, t, te, ex.associateBy { it.id }, active)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrainState())

    fun shiftWeek(delta: Int) { weekOffset.value += delta }
    fun thisWeek() { weekOffset.value = 0 }

    fun move(id: String, date: LocalDate) = viewModelScope.launch {
        c.plans.move(id, date)?.let { messages.emit(it) } ?: messages.emit("Moved to ${dateLabel(date)}")
    }

    fun setStatus(id: String, s: PlannedStatus) = viewModelScope.launch { c.plans.setStatus(id, s) }
    fun delete(id: String) = viewModelScope.launch { c.plans.delete(id) }

    fun regenerate() = viewModelScope.launch {
        val ws = state.value.weekStart
        val p = c.profiles.require()
        val today = LocalDate.now()
        val from = if (ws.isBefore(today)) today else ws
        c.plans.applyWeek(ws, c.plans.previewWeek(ws, p, from), from)
        messages.emit("Plan rebuilt from ${dateLabel(from)}. Completed workouts are kept.")
    }

    fun quick(kind: WorkoutKind, minutes: Int, onCreated: (String) -> Unit) = viewModelScope.launch {
        onCreated(c.plans.createQuick(LocalDate.now(), kind, minutes))
    }

    fun startTemplate(t: TemplateEntity, onStarted: (String) -> Unit) = viewModelScope.launch {
        val items = state.value.templateExercises.filter { it.templateId == t.id }.sortedBy { it.orderIndex }
        onStarted(c.workouts.startFromTemplate(t, items, state.value.exercises))
    }

    fun startEmpty(onStarted: (String) -> Unit) = viewModelScope.launch { onStarted(c.workouts.startEmpty()) }
}

private val rangeFmt = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun TrainScreen(
    onOpenPlanned: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onTemplate: (String) -> Unit,
) {
    val vm = appViewModel { TrainViewModel(it) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var quickOpen by remember { mutableStateOf(false) }
    var moveFor by remember { mutableStateOf<PlannedWorkoutEntity?>(null) }
    var confirmRegen by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }

    AppScaffold(
        title = "Train",
        actions = {
            IconButton(onClick = onLibrary) { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Exercise library") }
            IconButton(onClick = onHistory) { Icon(Icons.Filled.History, contentDescription = "Workout history") }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            s.active?.let { a ->
                item {
                    Banner("Workout in progress: ${a.title}. Tap to resume.", Tone.POSITIVE, Icons.Filled.PlayArrow) { onOpenSession(a.id) }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shiftWeek(-1) }) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous week") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${s.weekStart.format(rangeFmt)} – ${s.weekStart.plusDays(6).format(rangeFmt)}", style = MaterialTheme.typography.titleMedium)
                        val currentWs = s.profile?.let { com.fittrack.domain.planner.PlanGenerator.weekStartFor(today, it.weekStartDay) }
                        if (currentWs == s.weekStart) Muted("This week", style = MaterialTheme.typography.labelMedium)
                        else TextButton(onClick = vm::thisWeek) { Text("Back to this week") }
                    }
                    IconButton(onClick = { vm.shiftWeek(1) }) { Icon(Icons.Filled.ChevronRight, contentDescription = "Next week") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { quickOpen = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Bolt, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Quick workout")
                    }
                    OutlinedButton(onClick = { confirmRegen = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Refresh, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Rebuild week")
                    }
                }
            }
            (0..6).forEach { offset ->
                val date = s.weekStart.plusDays(offset.toLong())
                val dayWorkouts = s.planned.filter { it.date == date }
                item(key = "day-$date") {
                    Text(
                        dateLabel(date, today) + if (date == today || date == today.plusDays(1)) " · ${date.format(DateTimeFormatter.ofPattern("EEE d MMM"))}" else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (dayWorkouts.isEmpty()) {
                    item(key = "rest-$date") { Muted("Rest day", style = MaterialTheme.typography.bodySmall) }
                }
                items(dayWorkouts, key = { it.id }) { w ->
                    val count = s.plannedExercises.count { it.plannedWorkoutId == w.id && !it.dropped }
                    PlannedCard(w, count, today, onClick = { onOpenPlanned(w.id) }) {
                        PlannedMenu(w, onMove = { moveFor = w }, onStatus = { st -> vm.setStatus(w.id, st) }, onDelete = { vm.delete(w.id) })
                    }
                }
            }
            item { SectionTitle("Your templates", action = "New", onAction = { onTemplate("new") }) }
            if (s.templates.isEmpty()) {
                item { Muted("Save any workout as a template, or build one from the exercise library.", style = MaterialTheme.typography.bodySmall) }
            }
            items(s.templates, key = { "t-${it.id}" }) { t ->
                val n = s.templateExercises.count { it.templateId == t.id }
                AppCard(onClick = { onTemplate(t.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleMedium)
                            Muted("$n exercises · ${t.kind.label}", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { vm.startTemplate(t, onOpenSession) }) { Icon(Icons.Filled.PlayArrow, contentDescription = "Start ${t.name}") }
                    }
                }
            }
            item {
                TextButton(onClick = { vm.startEmpty(onOpenSession) }) {
                    Icon(Icons.Filled.Add, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Start an empty workout")
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (quickOpen) QuickWorkoutDialog(
        defaultMinutes = minOf(20, s.profile?.sessionMinutes ?: 20),
        onCreate = { kind, minutes -> vm.quick(kind, minutes, onOpenPlanned) },
        onDismiss = { quickOpen = false },
    )
    moveFor?.let { w ->
        MoveDialog(w, s.weekStart, today, onMove = { d -> vm.move(w.id, d) }, onDismiss = { moveFor = null })
    }
    if (confirmRegen) ConfirmDialog(
        "Rebuild this week?",
        "Open workouts from today onward are replaced with a fresh plan from your current settings. Completed workouts stay.",
        "Rebuild", onConfirm = vm::regenerate, onDismiss = { confirmRegen = false },
    )
}

@Composable
fun PlannedMenu(w: PlannedWorkoutEntity, onMove: () -> Unit, onStatus: (PlannedStatus) -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More for ${w.title}") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        if (w.status != PlannedStatus.COMPLETED) DropdownMenuItem(text = { Text("Move to another day") }, onClick = { open = false; onMove() })
        when (w.status) {
            PlannedStatus.PLANNED -> DropdownMenuItem(text = { Text("Skip") }, onClick = { open = false; onStatus(PlannedStatus.SKIPPED) })
            PlannedStatus.SKIPPED -> DropdownMenuItem(text = { Text("Un-skip") }, onClick = { open = false; onStatus(PlannedStatus.PLANNED) })
            PlannedStatus.COMPLETED -> {}
        }
        if (w.sessionId == null) DropdownMenuItem(text = { Text("Remove from plan") }, onClick = { open = false; onDelete() })
    }
}

@Composable
fun MoveDialog(w: PlannedWorkoutEntity, weekStart: LocalDate, today: LocalDate, onMove: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        add(today)
        (0..6).map { weekStart.plusDays(it.toLong()) }.filter { !it.isBefore(today) && it != today }.forEach { add(it) }
        if (none { it.isAfter(weekStart.plusDays(6)) }) add(weekStart.plusDays(7))
    }.distinct().filter { it != w.date }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move ${w.title}") },
        text = {
            Column {
                Muted("Pick a day. Nothing is lost by moving a session.")
                Spacer(Modifier.height(8.dp))
                ChipSelector(options, emptySet(), { dateLabel(it, today) }, { onMove(it); onDismiss() })
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun QuickWorkoutDialog(defaultMinutes: Int, onCreate: (WorkoutKind, Int) -> Unit, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(WorkoutKind.FULL_BODY) }
    var minutes by remember { mutableStateOf(defaultMinutes) }
    val kinds = listOf(WorkoutKind.FULL_BODY, WorkoutKind.UPPER, WorkoutKind.LOWER, WorkoutKind.CORE, WorkoutKind.CIRCUIT, WorkoutKind.MOBILITY)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick workout") },
        text = {
            Column {
                Muted("Built from your equipment and restrictions. Main lifts first, accessories trimmed to fit.")
                Spacer(Modifier.height(10.dp))
                Text("Focus", style = MaterialTheme.typography.titleSmall)
                ChipSelector(kinds, setOf(kind), { it.label }, { kind = it })
                Spacer(Modifier.height(8.dp))
                Text("Time", style = MaterialTheme.typography.titleSmall)
                ChipSelector(listOf(10, 15, 20, 30, 45), setOf(minutes), { "$it min" }, { minutes = it })
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(kind, minutes); onDismiss() }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
