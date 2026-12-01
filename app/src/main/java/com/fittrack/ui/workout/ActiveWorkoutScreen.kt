package com.fittrack.ui.workout

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.fittrack.ui.components.BigButton
import com.fittrack.ui.components.IconBubble
import com.fittrack.ui.components.ProgressRing
import com.fittrack.ui.components.heroBrush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SessionExerciseEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.SetLogEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.repo.SessionDetail
import com.fittrack.domain.Units
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.planner.WarmupSuggestions
import com.fittrack.domain.progression.ProgressionAction
import com.fittrack.domain.progression.ProgressionEngine
import com.fittrack.domain.progression.ProgressionSuggestion
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.ExerciseChoiceSheet
import com.fittrack.ui.train.NameDialog
import com.fittrack.ui.train.prescription
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class ActiveState(
    val detail: SessionDetail? = null,
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val profile: ProfileEntity? = null,
    val settings: AppSettings = AppSettings(),
    val history: List<SetHistoryRow> = emptyList(),
    val readinessLow: Boolean = false,
    val loaded: Boolean = false,
)

class ActiveWorkoutViewModel(private val c: AppContainer, private val sessionId: String) : ViewModel() {
    private val history = MutableStateFlow<List<SetHistoryRow>>(emptyList())

    val state: StateFlow<ActiveState> = combine(
        c.workouts.observeDetail(sessionId),
        c.catalog.exercises.map { l -> l.associateBy { it.id } },
        c.profiles.profile,
        c.settings.settings,
        combine(history, c.activity.checkIn(LocalDate.now())) { h, ci -> h to (ReadinessEngine.evaluate(ci).level == ReadinessLevel.LOW) },
    ) { d, ex, p, s, (h, low) ->
        ActiveState(d, ex, p, s, h, low, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActiveState())

    init {
        viewModelScope.launch {
            history.value = c.workouts.allHistoryOnce().filter { it.sessionId != sessionId }
            refreshOngoing()
        }
    }

    private suspend fun refreshOngoing() {
        val s = c.workouts.getSession(sessionId) ?: return
        if (s.endedAt != null) return
        c.restTimer.showOngoing(s.title, s.id, s.startedAt, s.restEndsAt, s.pausedAt != null)
    }

    fun toggleSet(set: SetLogEntity) = viewModelScope.launch {
        val rest = c.workouts.toggleSetComplete(set.id)
        if (rest != null && rest > 0 && !isLastSet(set)) startRest(rest)
    }

    private fun isLastSet(set: SetLogEntity): Boolean {
        val d = state.value.detail ?: return false
        val lastEx = d.exercises.maxByOrNull { it.orderIndex } ?: return false
        val sets = d.setsFor(lastEx.id)
        return set.sessionExerciseId == lastEx.id && sets.lastOrNull()?.id == set.id
    }

    private suspend fun startRest(sec: Int) {
        val ends = Instant.now().plusSeconds(sec.toLong())
        c.workouts.setRest(sessionId, ends, sec)
        if (c.settings.get().restTimerAlerts) c.restTimer.schedule(ends)
        refreshOngoing()
    }

    fun adjustRest(delta: Int) = viewModelScope.launch {
        val s = c.workouts.getSession(sessionId) ?: return@launch
        val ends = s.restEndsAt ?: return@launch
        val next = ends.plusSeconds(delta.toLong())
        if (!next.isAfter(Instant.now())) skipRest() else {
            c.workouts.setRest(sessionId, next, (s.restTotalSec ?: 0) + delta)
            if (c.settings.get().restTimerAlerts) c.restTimer.schedule(next)
            refreshOngoing()
        }
    }

    fun skipRest() = viewModelScope.launch {
        c.workouts.setRest(sessionId, null, null)
        c.restTimer.cancel()
        refreshOngoing()
    }

    private val editLock = Mutex()

    fun editSet(setId: String, transform: (SetLogEntity) -> SetLogEntity) = viewModelScope.launch {
        editLock.withLock {
            val before = c.workouts.getSetById(setId) ?: return@withLock
            c.workouts.editSet(setId, transform)
            // Carry a new weight forward to later, not-yet-done sets that were empty or matched the old value,
            // so a typical straight-sets exercise needs the weight typed only once.
            val after = c.workouts.getSetById(setId) ?: return@withLock
            val w = after.weightKg
            if (w != null && w != before.weightKg) {
                c.workouts.setsForExercise(after.sessionExerciseId)
                    .filter { it.setIndex > after.setIndex && !it.completed && (it.weightKg == null || it.weightKg == before.weightKg) }
                    .forEach { s -> c.workouts.editSet(s.id) { it.copy(weightKg = w) } }
            }
        }
    }
    fun addSet(seId: String) = viewModelScope.launch { c.workouts.addSet(seId) }
    fun removeLastSet(seId: String) = viewModelScope.launch {
        val sets = state.value.detail?.setsFor(seId).orEmpty()
        (sets.lastOrNull { !it.completed } ?: sets.lastOrNull())?.let { c.workouts.deleteSet(it) }
    }

    fun addExercise(exId: String) = viewModelScope.launch {
        c.catalog.get(exId)?.let { c.workouts.addExercise(sessionId, it) }
    }

    fun removeExercise(seId: String) = viewModelScope.launch { c.workouts.removeExercise(seId) }
    fun swap(seId: String, ex: ExerciseEntity) = viewModelScope.launch { c.workouts.swapExercise(seId, ex) }
    fun move(seId: String, delta: Int) = viewModelScope.launch { c.workouts.moveExercise(sessionId, seId, delta) }
    fun discomfort(seId: String, d: Discomfort) = viewModelScope.launch { c.workouts.setDiscomfort(seId, d) }
    fun notes(seId: String, n: String) = viewModelScope.launch { c.workouts.setExerciseNotes(seId, n) }
    fun warmupDone(done: Boolean) = viewModelScope.launch { c.workouts.setWarmupDone(sessionId, done) }
    fun rename(t: String) = viewModelScope.launch { c.workouts.rename(sessionId, t); refreshOngoing() }

    fun pauseOrResume() = viewModelScope.launch {
        val s = c.workouts.getSession(sessionId) ?: return@launch
        if (s.pausedAt == null) { c.workouts.pause(sessionId); c.restTimer.cancel() } else c.workouts.resume(sessionId)
        refreshOngoing()
    }

    /** Apply a progression suggestion to the remaining (not yet completed) working sets. */
    fun apply(se: SessionExerciseEntity, sug: ProgressionSuggestion) = viewModelScope.launch {
        val next = sug.nextExerciseId
        if (sug.action == ProgressionAction.HARDER_VARIATION && next != null) {
            c.catalog.get(next)?.let { c.workouts.swapExercise(se.id, it) }
            return@launch
        }
        val sets = state.value.detail?.setsFor(se.id).orEmpty().filter { !it.completed && it.type == SetType.WORKING }
        sets.forEach { set ->
            c.workouts.editSet(set.id) {
                it.copy(
                    weightKg = sug.weightKg ?: it.weightKg,
                    reps = sug.reps ?: it.reps,
                    durationSec = sug.durationSec ?: it.durationSec,
                )
            }
        }
        if (sug.action == ProgressionAction.ADD_SET) c.workouts.addSet(se.id)
    }

    fun finish(effort: Int?, notes: String, onDone: () -> Unit) = viewModelScope.launch {
        c.workouts.finish(sessionId, effort, notes)
        c.restTimer.clearOngoing()
        onDone()
    }

    fun discard(onDone: () -> Unit) = viewModelScope.launch {
        c.workouts.discard(sessionId)
        c.restTimer.clearOngoing()
        onDone()
    }

    fun saveTemplate(name: String) = viewModelScope.launch { c.workouts.saveAsTemplate(sessionId, name, c.catalog) }

    fun suggestionFor(se: SessionExerciseEntity, s: ActiveState): ProgressionSuggestion? {
        val ex = s.exercises[se.exerciseId] ?: return null
        val p = s.profile ?: return null
        return ProgressionEngine.suggest(ex, s.history, p, s.exercises, se.repMin, se.repMax, se.durationSec, se.targetSets, s.readinessLow)
    }

    fun lastSummary(exId: String, s: ActiveState): String? {
        val last = ProgressionEngine.history(s.history.filter { it.exerciseId == exId }).firstOrNull() ?: return null
        val u = s.profile?.unitSystem ?: UnitSystem.METRIC
        return last.sets.joinToString(", ") { r ->
            when {
                r.weightKg != null && r.reps != null -> "${Units.formatWeight(r.weightKg, u, false)}×${r.reps}"
                r.reps != null -> "${r.reps}"
                r.durationSec != null -> "${r.durationSec}s"
                else -> "✓"
            }
        } + if (last.sets.any { it.weightKg != null }) " ${Units.weightUnit(u)}" else ""
    }
}

@Composable
fun ActiveWorkoutScreen(
    sessionId: String,
    pickedExerciseId: String?,
    onPickedConsumed: () -> Unit,
    onBack: () -> Unit,
    onAddExercise: () -> Unit,
    onFinished: (String) -> Unit,
    onDiscarded: () -> Unit,
    onExercise: (String) -> Unit,
) {
    val vm = appViewModel(key = "session-$sessionId") { ActiveWorkoutViewModel(it, sessionId) }
    val s by vm.state.collectAsState()
    val detail = s.detail
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    var finishOpen by remember { mutableStateOf(false) }
    var discardOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var swapFor by remember { mutableStateOf<SessionExerciseEntity?>(null) }
    var discomfortFor by remember { mutableStateOf<SessionExerciseEntity?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    LaunchedEffect(pickedExerciseId) { pickedExerciseId?.let { vm.addExercise(it); onPickedConsumed() } }
    DisposableEffect(s.settings.keepScreenOn) {
        view.keepScreenOn = s.settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    // If the session was completed elsewhere (or deleted), leave.
    LaunchedEffect(s.loaded, detail?.session?.endedAt) {
        if (s.loaded && detail == null) onDiscarded()
    }
    if (detail == null) return
    val session = detail.session
    val unit = s.profile?.unitSystem ?: UnitSystem.METRIC
    val paused = session.pausedAt != null
    val nowInstant = Instant.ofEpochMilli(now)
    val elapsed = detail.elapsed(nowInstant)
    val restLeft = session.restEndsAt?.let { Duration.between(nowInstant, it).seconds }?.takeIf { it > 0 }
    val nowVisible by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column(Modifier.clickable { renameOpen = true }) {
                        Text(session.title, style = MaterialTheme.typography.titleMedium)
                        Muted((if (paused) "Paused · " else "") + Units.clock(elapsed.seconds), style = MaterialTheme.typography.labelMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back (workout keeps running)") }
                },
                actions = {
                    IconButton(onClick = vm::pauseOrResume) {
                        Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = if (paused) "Resume" else "Pause")
                    }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renameOpen = true })
                        DropdownMenuItem(text = { Text("Save as template") }, onClick = { menu = false; templateOpen = true })
                        DropdownMenuItem(text = { Text("Discard workout", color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; discardOpen = true })
                    }
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding()) {
                // The big rest ring lives in the "Now" card; once that card scrolls away, a compact bar takes over.
                if (restLeft != null && !paused && !nowVisible) RestBar(restLeft, session.restTotalSec ?: restLeft.toInt(), vm::adjustRest, vm::skipRest)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton("Exercise", onAddExercise, Modifier.weight(1f), icon = Icons.Filled.Add, secondary = true)
                    BigButton("Finish", { finishOpen = true }, Modifier.weight(1f), icon = Icons.Filled.Flag)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "now") {
                val ordered = detail.exercises.sortedBy { it.orderIndex }
                val nextSe = ordered.firstOrNull { se -> detail.setsFor(se.id).any { !it.completed } }
                if (nextSe != null) {
                    val sets = detail.setsFor(nextSe.id)
                    val set = sets.first { !it.completed }
                    NowCard(
                        ex = s.exercises[nextSe.exerciseId], se = nextSe, set = set, setIndex = sets.indexOf(set), setCount = sets.size, unit = unit,
                        restLeft = restLeft.takeIf { !paused }, restTotal = session.restTotalSec ?: (restLeft?.toInt() ?: 0),
                        onComplete = {
                            if (s.settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.toggleSet(set)
                        },
                        onAdjust = vm::adjustRest, onSkip = vm::skipRest,
                    )
                } else if (detail.exercises.isNotEmpty()) {
                    AppCard(brush = heroBrush()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(Icons.Filled.Check, MaterialTheme.colorScheme.primary, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("All sets done", style = MaterialTheme.typography.titleMedium)
                                Muted("Add an exercise or finish the workout.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (paused) item { Banner("Paused. Timer stopped. Tap ▶ to resume.", Tone.INFO) }
            if (s.readinessLow) item {
                Banner("Today's check-in was low. Keep it light; finishing early is a fine choice.", Tone.WARNING)
            }
            s.profile?.let { p ->
                item { WarmupCard(WarmupSuggestions.forKind(session.kind, p), session.warmupDone, vm::warmupDone) }
            }
            if (detail.exercises.isEmpty()) item {
                Muted("No exercises yet. Add one below.", modifier = Modifier.padding(16.dp))
            }
            items(detail.exercises.sortedBy { it.orderIndex }, key = { it.id }) { se ->
                val ex = s.exercises[se.exerciseId]
                ExerciseLogCard(
                    se = se, ex = ex, sets = detail.setsFor(se.id), unit = unit,
                    last = vm.lastSummary(se.exerciseId, s), suggestion = vm.suggestionFor(se, s),
                    onToggle = { set ->
                        if (!set.completed && s.settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.toggleSet(set)
                    },
                    onEdit = vm::editSet,
                    onAddSet = { vm.addSet(se.id) }, onRemoveSet = { vm.removeLastSet(se.id) },
                    onSwap = { swapFor = se }, onDiscomfort = { discomfortFor = se },
                    onMoveUp = { vm.move(se.id, -1) }, onMoveDown = { vm.move(se.id, 1) },
                    onRemove = { vm.removeExercise(se.id) }, onApply = { vm.apply(se, it) },
                    onOpen = { onExercise(se.exerciseId) },
                )
            }
            item {
                Muted("Cool-down: " + WarmupSuggestions.cooldown(session.kind).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp))
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (finishOpen) {
        val unfinished = detail.sets.count { !it.completed }
        FinishDialog(unfinished, session.notes, onFinish = { effort, notes -> vm.finish(effort, notes) { onFinished(sessionId) } },
            onDismiss = { finishOpen = false })
    }
    if (discardOpen) ConfirmDialog("Discard this workout?", "Nothing from this session will be saved.", "Discard",
        onConfirm = { vm.discard(onDiscarded) }, onDismiss = { discardOpen = false }, destructive = true)
    if (renameOpen) NameDialog("Rename workout", session.title, onSave = vm::rename, onDismiss = { renameOpen = false })
    if (templateOpen) NameDialog("Save as template", session.title, onSave = vm::saveTemplate, onDismiss = { templateOpen = false })
    swapFor?.let { se ->
        val ex = s.exercises[se.exerciseId]
        val p = s.profile
        if (ex != null && p != null) {
            ExerciseChoiceSheet("Swap ${ex.name}", ExerciseRules.alternatives(ex, s.exercises.values.toList(), p),
                onPick = { vm.swap(se.id, it) }, onDismiss = { swapFor = null })
        }
    }
    discomfortFor?.let { se ->
        DiscomfortDialog(
            current = se.discomfort,
            onSelect = { vm.discomfort(se.id, it) },
            onSwap = { discomfortFor = null; swapFor = se },
            onDismiss = { discomfortFor = null },
        )
    }
}

@Composable
private fun WarmupCard(lines: List<String>, done: Boolean, onDone: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(!done) }
    AppCard(onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Warm-up", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Checkbox(checked = done, onCheckedChange = { onDone(it); if (it) open = false })
        }
        if (open) lines.forEach { Muted("• $it", style = MaterialTheme.typography.bodySmall) }
    }
}

/**
 * The focus card at the top of a live workout: the next set to do, as tiles, with one big button to complete it.
 * While resting it turns into a countdown ring.
 */
@Composable
private fun NowCard(
    ex: ExerciseEntity?, se: SessionExerciseEntity, set: SetLogEntity, setIndex: Int, setCount: Int, unit: UnitSystem,
    restLeft: Long?, restTotal: Int, onComplete: () -> Unit, onAdjust: (Int) -> Unit, onSkip: () -> Unit,
) {
    val logType = ex?.logType ?: LogType.WEIGHT_REPS
    val setLabel = if (set.type == SetType.WARMUP) "Warm-up" else "${setIndex + 1}/$setCount"
    AppCard(brush = heroBrush()) {
        if (restLeft != null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Muted("Rest", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                ProgressRing(if (restTotal > 0) restLeft.toFloat() / restTotal else 0f, size = 180.dp, stroke = 12.dp,
                    modifier = Modifier.semantics { contentDescription = "Rest, ${restLeft} seconds left" }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Units.clock(restLeft), style = MaterialTheme.typography.displaySmall)
                        Muted("of ${Units.clock(restTotal.toLong())}", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Muted("Up next: ${ex?.name ?: se.exerciseId} · set $setLabel", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("−15s") { onAdjust(-15) }
                    PillButton("+15s") { onAdjust(15) }
                    PillButton("Skip rest") { onSkip() }
                }
            }
        } else {
            Muted("Now", style = MaterialTheme.typography.labelLarge)
            Text(ex?.name ?: se.exerciseId, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NowTile("Set", setLabel, Modifier.weight(1f))
                if (logType == LogType.WEIGHT_REPS || logType == LogType.WEIGHT_TIME) {
                    NowTile(Units.weightUnit(unit).replaceFirstChar { it.uppercase() },
                        set.weightKg?.let { Units.formatWeight(it, unit, withUnit = false) } ?: "–", Modifier.weight(1f))
                }
                if (logType == LogType.WEIGHT_REPS || logType == LogType.REPS) {
                    NowTile("Reps", set.reps?.toString() ?: if (se.repMax > se.repMin) "${se.repMin}–${se.repMax}" else "${se.repMin}", Modifier.weight(1f))
                }
                if (logType == LogType.TIME || logType == LogType.WEIGHT_TIME || logType == LogType.DISTANCE_TIME) {
                    NowTile("Time", (set.durationSec ?: se.durationSec)?.let { Units.shortDuration(it) } ?: "–", Modifier.weight(1f))
                }
                NowTile("Rest", Units.clock(se.restSec.toLong()), Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            BigButton("Complete set", onComplete, icon = Icons.Filled.Check)
            Muted("Change the numbers in the set rows below first if you did something different.",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun NowTile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Muted(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) { Text(text) }
}

@Composable
private fun RestBar(left: Long, total: Int, onAdjust: (Int) -> Unit, onSkip: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(if (total > 0) left.toFloat() / total else 0f, size = 40.dp, stroke = 5.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Muted("Rest", style = MaterialTheme.typography.labelSmall)
                Text(Units.clock(left), style = MaterialTheme.typography.titleLarge)
            }
            TextButton(onClick = { onAdjust(-15) }) { Text("−15s") }
            TextButton(onClick = { onAdjust(15) }) { Text("+15s") }
            TextButton(onClick = onSkip) { Text("Skip") }
        }
    }
}

@Composable
fun ExerciseLogCard(
    se: SessionExerciseEntity,
    ex: ExerciseEntity?,
    sets: List<SetLogEntity>,
    unit: UnitSystem,
    last: String?,
    suggestion: ProgressionSuggestion?,
    onToggle: (SetLogEntity) -> Unit,
    onEdit: (String, (SetLogEntity) -> SetLogEntity) -> Unit,
    onAddSet: () -> Unit,
    onRemoveSet: () -> Unit,
    onSwap: () -> Unit,
    onDiscomfort: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onApply: (ProgressionSuggestion) -> Unit,
    onOpen: () -> Unit,
    editingCompleted: Boolean = false,
) {
    var menu by remember { mutableStateOf(false) }
    var showReason by remember { mutableStateOf(false) }
    val logType = ex?.logType ?: LogType.WEIGHT_REPS
    AppCard(contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen)) {
                Text(ex?.name ?: se.exerciseId, style = MaterialTheme.typography.titleMedium)
                Muted(
                    prescription(se.targetSets, se.repMin, se.repMax, se.durationSec, logType, ex?.unilateral == true) +
                        " · rest ${Units.shortDuration(se.restSec)}" + if (ex?.weightPerHand == true) " · weight per hand" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (se.discomfort != Discomfort.NONE) {
                Tag(se.discomfort.label, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
            }
            if (!editingCompleted) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${ex?.name}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Swap exercise") }, onClick = { menu = false; onSwap() })
                    DropdownMenuItem(text = { Text("Flag discomfort") }, leadingIcon = { Icon(Icons.Filled.Healing, null) },
                        onClick = { menu = false; onDiscomfort() })
                    DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMoveUp() })
                    DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMoveDown() })
                    DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onRemove() })
                }
            }
        }
        if (se.substitutedFromId != null) Muted("Swapped in", style = MaterialTheme.typography.labelSmall)
        if (last != null) Muted("Last time: $last", style = MaterialTheme.typography.bodySmall)
        if (suggestion != null && !editingCompleted && sets.any { !it.completed }) {
            AssistChip(
                onClick = { showReason = !showReason },
                label = { Text(suggestionLabel(suggestion, unit), maxLines = 1) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            if (showReason) {
                Muted(suggestion.reason, style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { onApply(suggestion); showReason = false }) { Text("Apply to remaining sets") }
                    TextButton(onClick = { showReason = false }) { Text("Not now") }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        SetHeader(logType, unit)
        sets.forEachIndexed { i, set ->
            SetRow(i, set, logType, unit, onToggle = { onToggle(set) }, onEdit = { t -> onEdit(set.id, t) }, showToggle = !editingCompleted)
        }
        if (!editingCompleted) Row {
            TextButton(onClick = onAddSet) { Text("+ Set") }
            if (sets.isNotEmpty()) TextButton(onClick = onRemoveSet) { Text("− Set") }
        }
    }
}

fun suggestionLabel(s: ProgressionSuggestion, unit: UnitSystem): String = when (s.action) {
    ProgressionAction.INCREASE_LOAD -> "Try ${Units.formatWeight(s.weightKg, unit)} × ${s.reps}"
    ProgressionAction.REDUCE_LOAD -> "Go lighter: ${Units.formatWeight(s.weightKg, unit)}"
    ProgressionAction.HOLD -> if (s.weightKg != null) "Repeat ${Units.formatWeight(s.weightKg, unit)}" else "Repeat last time"
    ProgressionAction.ADD_REPS -> "Aim for ${s.reps} reps"
    ProgressionAction.ADD_SET -> "Add a set"
    ProgressionAction.ADD_TIME -> "Try ${s.durationSec}s"
    ProgressionAction.HARDER_VARIATION -> "Ready for a harder version"
}

@Composable
private fun SetHeader(logType: LogType, unit: UnitSystem) {
    Row(Modifier.fillMaxWidth().padding(end = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderCell("Set", Modifier.width(44.dp))
        if (logType == LogType.WEIGHT_REPS || logType == LogType.WEIGHT_TIME) HeaderCell(Units.weightUnit(unit), Modifier.weight(1f))
        if (logType == LogType.WEIGHT_REPS || logType == LogType.REPS) HeaderCell("Reps", Modifier.weight(1f))
        if (logType == LogType.TIME || logType == LogType.WEIGHT_TIME || logType == LogType.DISTANCE_TIME) HeaderCell("Sec", Modifier.weight(1f))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
        textAlign = TextAlign.Center)
}

@Composable
fun SetRow(
    index: Int,
    set: SetLogEntity,
    logType: LogType,
    unit: UnitSystem,
    onToggle: () -> Unit,
    onEdit: ((SetLogEntity) -> SetLogEntity) -> Unit,
    showToggle: Boolean = true,
) {
    val done = set.completed
    val rowColor = if (done && showToggle) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.Transparent
    Row(
        Modifier.fillMaxWidth().background(rowColor, RoundedCornerShape(10.dp)).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(44.dp).height(48.dp).clickable {
                onEdit { it.copy(type = if (it.type == SetType.WORKING) SetType.WARMUP else SetType.WORKING) }
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (set.type == SetType.WARMUP) "W" else "${index + 1}",
                style = MaterialTheme.typography.titleSmall,
                color = if (set.type == SetType.WARMUP) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (logType == LogType.WEIGHT_REPS || logType == LogType.WEIGHT_TIME) {
            val initial = set.weightKg?.let { Units.formatWeight(it, unit, withUnit = false) } ?: ""
            var text by remember(set.id) { mutableStateOf(initial) }
            LaunchedEffect(set.weightKg) {
                val parsed = text.toDoubleOrNull()?.let { Units.displayToKg(it, unit) }
                if (set.weightKg != null && (parsed == null || kotlin.math.abs(parsed - set.weightKg) > 0.01)) text = initial
            }
            CellField(text, { v -> text = v; onEdit { it.copy(weightKg = v.toDoubleOrNull()?.let { d -> Units.displayToKg(d, unit) }) } },
                decimal = true, modifier = Modifier.weight(1f))
        }
        if (logType == LogType.WEIGHT_REPS || logType == LogType.REPS) {
            var text by remember(set.id) { mutableStateOf(set.reps?.toString() ?: "") }
            LaunchedEffect(set.reps) { if (set.reps != null && text.toIntOrNull() != set.reps) text = set.reps.toString() }
            CellField(text, { v -> text = v; onEdit { it.copy(reps = v.toIntOrNull()) } }, decimal = false, modifier = Modifier.weight(1f))
        }
        if (logType == LogType.TIME || logType == LogType.WEIGHT_TIME || logType == LogType.DISTANCE_TIME) {
            var text by remember(set.id) { mutableStateOf(set.durationSec?.toString() ?: "") }
            LaunchedEffect(set.durationSec) { if (set.durationSec != null && text.toIntOrNull() != set.durationSec) text = set.durationSec.toString() }
            CellField(text, { v -> text = v; onEdit { it.copy(durationSec = v.toIntOrNull()) } }, decimal = false, modifier = Modifier.weight(1f))
        }
        if (showToggle) {
            FilledIconToggleButton(checked = done, onCheckedChange = { onToggle() }, modifier = Modifier.padding(start = 4.dp, end = 4.dp).size(44.dp)) {
                Icon(Icons.Filled.Check, contentDescription = if (done) "Set ${index + 1} done, tap to undo" else "Complete set ${index + 1}")
            }
        } else Spacer(Modifier.width(52.dp))
    }
}

@Composable
private fun CellField(value: String, onChange: (String) -> Unit, decimal: Boolean, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.replace(',', '.')) },
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun FinishDialog(unfinished: Int, initialNotes: String, onFinish: (Int?, String) -> Unit, onDismiss: () -> Unit) {
    var effort by remember { mutableFloatStateOf(6f) }
    var rated by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(initialNotes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finish workout") },
        text = {
            Column {
                if (unfinished > 0) Muted("$unfinished unfinished set${if (unfinished > 1) "s" else ""} won't be saved. Finishing early is fine.")
                Spacer(Modifier.height(8.dp))
                Text("How hard was it overall? ${if (rated) effort.toInt().toString() + "/10" else "(optional)"}", style = MaterialTheme.typography.titleSmall)
                Slider(value = effort, onValueChange = { effort = it; rated = true }, valueRange = 1f..10f, steps = 8)
                Row(Modifier.fillMaxWidth()) {
                    Muted("Easy", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Muted("Max effort", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onFinish(if (rated) effort.toInt() else null, notes); onDismiss() }) { Text("Save workout") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep going") } },
    )
}

@Composable
private fun DiscomfortDialog(current: Discomfort, onSelect: (Discomfort) -> Unit, onSwap: () -> Unit, onDismiss: () -> Unit) {
    var sel by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Discomfort or pain?") },
        text = {
            Column {
                Discomfort.entries.forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { sel = d; onSelect(d) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(selected = sel == d, onClick = { sel = d; onSelect(d) })
                        Text(d.label)
                    }
                }
                if (sel == Discomfort.MODERATE || sel == Discomfort.SEVERE) {
                    Spacer(Modifier.height(8.dp))
                    Banner(
                        "Stop or modify this exercise. Swap it, lighten it, or end the session. If pain is severe, persistent, or comes with " +
                            "chest pain, dizziness or shortness of breath, stop and seek medical help.",
                        Tone.WARNING,
                    )
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Muted("Progression for this exercise pauses until a session without this flag.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = onSwap) { Text("Swap exercise") } },
    )
}
