package com.fittrack.ui.train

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.planner.WarmupSuggestions
import com.fittrack.domain.progression.ProgressionEngine
import com.fittrack.ui.activity.LogActivityDialog
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlannedState(
    val planned: PlannedWorkoutEntity? = null,
    val items: List<PlannedExerciseEntity> = emptyList(),
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val profile: ProfileEntity? = null,
    val active: WorkoutSessionEntity? = null,
    val history: List<SetHistoryRow> = emptyList(),
)

class PlannedViewModel(private val c: AppContainer, private val id: String) : ViewModel() {
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private val history = MutableStateFlow<List<SetHistoryRow>>(emptyList())

    val state: StateFlow<PlannedState> = combine(
        c.plans.observe(id), c.plans.observeExercises(id), c.catalog.exercises, c.profiles.profile,
        combine(c.workouts.activeSession, history) { a, h -> a to h },
    ) { p, items, ex, prof, (active, h) ->
        PlannedState(p, items, ex.associateBy { it.id }, prof, active, h)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlannedState())

    init {
        viewModelScope.launch { history.value = c.workouts.allHistoryOnce() }
    }

    fun start(onStarted: (String) -> Unit) = viewModelScope.launch {
        val s = state.value
        val p = s.planned ?: return@launch
        val active = c.workouts.getActive()
        if (active != null && active.plannedWorkoutId != p.id) {
            messages.emit("Finish or discard “${active.title}” first.")
            return@launch
        }
        onStarted(active?.id ?: c.workouts.startFromPlanned(p, c.plans.getExercises(id), c.catalog.map()))
    }

    fun shorten(minutes: Int) = viewModelScope.launch {
        c.plans.shorten(id, minutes)
        messages.emit("Trimmed to fit $minutes min. Restore the full session any time.")
    }

    fun restore() = viewModelScope.launch { c.plans.restoreFull(id) }
    fun swap(peId: String, ex: ExerciseEntity) = viewModelScope.launch { c.plans.swapExercise(peId, id, ex) }
    fun setStatus(s: PlannedStatus) = viewModelScope.launch { c.plans.setStatus(id, s) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { c.plans.delete(id); onDone() }

    fun logCardio(a: com.fittrack.data.db.ActivityLogEntity) = viewModelScope.launch {
        c.activity.saveActivity(a)
        c.plans.markCardioDone(id, a.id)
        messages.emit("Logged. Nice work.")
    }

    fun saveTemplate(name: String) = viewModelScope.launch {
        val p = state.value.planned ?: return@launch
        val t = TemplateEntity(name = name, kind = p.kind, intensity = p.intensity)
        c.catalog.saveTemplate(t, state.value.items.filter { !it.dropped }.map {
            TemplateExerciseEntity(templateId = t.id, exerciseId = it.exerciseId, orderIndex = it.orderIndex, sets = it.sets,
                repMin = it.repMin, repMax = it.repMax, durationSec = it.durationSec, restSec = it.restSec, priority = it.priority)
        })
        messages.emit("Saved template “$name”")
    }
}

@Composable
fun PlannedWorkoutScreen(id: String, onBack: () -> Unit, onOpenSession: (String) -> Unit, onExercise: (String) -> Unit) {
    val vm = appViewModel(key = "planned-$id") { PlannedViewModel(it, id) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var shortenOpen by remember { mutableStateOf(false) }
    var swapFor by remember { mutableStateOf<PlannedExerciseEntity?>(null) }
    var logOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }

    val p = s.planned
    val profile = s.profile
    AppScaffold(
        title = p?.title ?: "Workout",
        onBack = onBack,
        snackbarHost = { SnackbarHost(snack) },
        actions = {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (p?.kind != WorkoutKind.CARDIO) DropdownMenuItem(text = { Text("Save as template") }, onClick = { menu = false; templateOpen = true })
                if (p?.status == PlannedStatus.PLANNED) DropdownMenuItem(text = { Text("Skip") }, onClick = { menu = false; vm.setStatus(PlannedStatus.SKIPPED) })
                if (p?.status == PlannedStatus.SKIPPED) DropdownMenuItem(text = { Text("Un-skip") }, onClick = { menu = false; vm.setStatus(PlannedStatus.PLANNED) })
                if (p?.sessionId == null) DropdownMenuItem(text = { Text("Remove from plan") }, onClick = { menu = false; vm.delete(onBack) })
            }
        },
        bottomBar = {
            if (p != null && p.status != PlannedStatus.COMPLETED) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (p.sessionId == null) OutlinedButton(onClick = { shortenOpen = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Timer, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Short on time")
                    }
                    if (p.kind == WorkoutKind.CARDIO) {
                        Button(onClick = { logOpen = true }, modifier = Modifier.weight(1f)) { Text("Log it") }
                    } else {
                        Button(onClick = { vm.start(onOpenSession) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null); Spacer(Modifier.width(6.dp))
                            Text(if (p.sessionId != null) "Resume" else "Start")
                        }
                    }
                }
            }
        },
    ) { pad ->
        if (p == null || profile == null) return@AppScaffold
        val active = s.items.filter { !it.dropped }
        val dropped = s.items.filter { it.dropped }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(dateLabel(p.date)); Tag("~${p.estimatedMinutes} min"); Tag(intensityLabel(p.intensity)); Tag(p.kind.label)
                }
            }
            if (p.status == PlannedStatus.COMPLETED) item { Banner("Done. Well played.", Tone.POSITIVE) }
            if (p.shortenedTo != null) {
                item {
                    Banner("Shortened to fit ${p.shortenedTo} min. Tap to restore the full session.", Tone.INFO, Icons.Filled.Timer, onClick = vm::restore)
                }
            }
            if (p.kind == WorkoutKind.CARDIO) {
                item {
                    AppCard {
                        Text("${p.activityType?.label ?: "Cardio"} for ${p.targetMinutes} min", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Muted("Easy-to-moderate pace: you can still talk in full sentences. Any activity counts: walk, cycle, swim.")
                    }
                }
            } else {
                item {
                    AppCard {
                        Text("Warm-up · ~${com.fittrack.domain.planner.DurationEstimator.warmupMinutes(p.shortenedTo ?: p.targetMinutes)} min",
                            style = MaterialTheme.typography.titleSmall)
                        WarmupSuggestions.forKind(p.kind, profile).forEach { Muted("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item { SectionTitle("Exercises") }
                items(active, key = { it.id }) { item ->
                    val ex = s.exercises[item.exerciseId]
                    val sug = ex?.let {
                        ProgressionEngine.suggest(it, s.history, profile, s.exercises, item.repMin, item.repMax, item.durationSec, item.sets)
                    }
                    AppCard(onClick = { onExercise(item.exerciseId) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ex?.name ?: item.exerciseId, style = MaterialTheme.typography.titleMedium)
                                Muted(
                                    prescription(item.sets, item.repMin, item.repMax, item.durationSec, ex?.logType, ex?.unilateral == true) +
                                        " · rest ${Units.shortDuration(item.restSec)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (item.priority == 1) Tag("Main")
                            if (p.status != PlannedStatus.COMPLETED) {
                                IconButton(onClick = { swapFor = item }) { Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap ${ex?.name}") }
                            }
                        }
                        if (sug != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 6.dp))
                                Muted(sug.reason, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (dropped.isNotEmpty()) {
                    item { SectionTitle("Removed to fit time", action = "Restore", onAction = vm::restore) }
                    items(dropped, key = { it.id }) { item ->
                        Muted("• ${s.exercises[item.exerciseId]?.name ?: item.exerciseId}")
                    }
                }
                item {
                    Muted("Cool-down: " + WarmupSuggestions.cooldown(p.kind).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (shortenOpen && p != null) {
        AlertDialog(
            onDismissRequest = { shortenOpen = false },
            title = { Text("How much time do you have?") },
            text = {
                Column {
                    Muted("Keeps the main lifts and trims accessories first. You can restore the full session later.")
                    Spacer(Modifier.height(8.dp))
                    ChipSelector(listOf(10, 15, 20, 30, 45).filter { it < maxOf(p.targetMinutes, p.estimatedMinutes) },
                        emptySet(), { "$it min" }, { vm.shorten(it); shortenOpen = false })
                }
            },
            confirmButton = { TextButton(onClick = { shortenOpen = false }) { Text("Cancel") } },
        )
    }
    swapFor?.let { pe ->
        val ex = s.exercises[pe.exerciseId]
        val profileNow = s.profile
        if (ex != null && profileNow != null) {
            ExerciseChoiceSheet("Swap ${ex.name}", ExerciseRules.alternatives(ex, s.exercises.values.toList(), profileNow),
                onPick = { vm.swap(pe.id, it) }, onDismiss = { swapFor = null })
        } else swapFor = null
    }
    if (logOpen && p != null && profile != null) {
        LogActivityDialog(profile.unitSystem, p.activityType ?: com.fittrack.domain.model.ActivityType.WALK, p.targetMinutes,
            onSave = vm::logCardio, onDismiss = { logOpen = false })
    }
    if (templateOpen && p != null) {
        NameDialog("Save as template", p.title, onSave = vm::saveTemplate, onDismiss = { templateOpen = false })
    }
}

@Composable
fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
