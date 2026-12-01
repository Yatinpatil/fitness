package com.fittrack.ui.progress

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.GoalEntity
import com.fittrack.domain.Units
import com.fittrack.domain.goals.GoalData
import com.fittrack.domain.goals.GoalMath
import com.fittrack.domain.goals.GoalView
import com.fittrack.domain.model.GoalStatus
import com.fittrack.domain.model.GoalType
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.DatePickerDialogField
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.FieldLabel
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

data class GoalsState(
    val loaded: Boolean = false,
    val views: List<GoalView> = emptyList(),
    val unit: UnitSystem = UnitSystem.METRIC,
    /** Exercises you've logged, for lift goals. */
    val exercises: List<ExerciseEntity> = emptyList(),
    val names: Map<String, String> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class GoalsViewModel(private val c: AppContainer) : ViewModel() {
    private val dao = c.db.goalDao()

    val state = combine(dao.observeAll(), c.profiles.profile, c.catalog.exercises) { g, p, e -> Triple(g, p, e) }
        .mapLatest { (goals, p, exercises) ->
            val d = data()
            val logged = d.history.map { it.exerciseId }.toSet()
            val unit = p?.unitSystem ?: UnitSystem.METRIC
            val views = goals.filter { it.status != GoalStatus.ARCHIVED }.map { GoalMath.evaluate(it, d, unit) }
            // Mark newly reached goals once, with the date.
            views.filter { it.reached && it.goal.status == GoalStatus.ACTIVE }.forEach {
                dao.upsert(it.goal.copy(status = GoalStatus.ACHIEVED, achievedAt = Instant.now()))
            }
            GoalsState(true, views, unit, exercises.filter { it.id in logged }, exercises.associate { it.id to it.name })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GoalsState())

    private suspend fun data(): GoalData {
        val today = LocalDate.now()
        return GoalData(
            today = today,
            weights = c.activity.metricsOnce(MetricType.WEIGHT, today.minusDays(60), today),
            waists = c.activity.metricsOnce(MetricType.WAIST, today.minusDays(365), today),
            sessions28 = c.workouts.completedInRangeOnce(today.minusDays(27), today),
            steps = c.activity.stepsOnce(today.minusDays(6), today),
            history = c.workouts.allHistoryOnce(),
        )
    }

    fun save(g: GoalEntity) = viewModelScope.launch {
        // The starting point is today's value, so the bar shows progress from here.
        val start = g.startValue ?: GoalMath.current(g.type, g.exerciseId, data())
        dao.upsert(g.copy(startValue = start))
    }

    fun archive(g: GoalEntity) = viewModelScope.launch { dao.upsert(g.copy(status = GoalStatus.ARCHIVED)) }
    fun delete(id: String) = viewModelScope.launch { dao.delete(id) }
}

@Composable
fun GoalsScreen(onBack: () -> Unit) {
    val vm = appViewModel { GoalsViewModel(it) }
    val s by vm.state.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GoalEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<GoalEntity?>(null) }

    AppScaffold(
        "Goals", onBack = onBack,
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add goal") }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.loaded && s.views.isEmpty()) {
                item {
                    Muted("Set a target with an optional date: a body weight, waist size, how often you train, daily steps, or a weight to lift. " +
                        "Progress is worked out from what you already log.")
                }
            }
            val active = s.views.filter { !it.reached }
            val done = s.views.filter { it.reached }
            items(active, key = { it.goal.id }) { v -> GoalCard(v, s, onEdit = { editing = v.goal }, onDelete = { confirmDelete = v.goal }) }
            if (done.isNotEmpty()) {
                item { SectionTitle("Reached") }
                items(done, key = { it.goal.id }) { v -> GoalCard(v, s, onEdit = { editing = v.goal }, onDelete = { confirmDelete = v.goal }) }
            }
            item {
                Muted("Goals are yours to set and change. Weight moves around day to day, so the app uses your 7-day average.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (adding) GoalDialog(null, s, onSave = vm::save, onDismiss = { adding = false })
    editing?.let { g -> GoalDialog(g, s, onSave = vm::save, onArchive = { vm.archive(g) }, onDismiss = { editing = null }) }
    confirmDelete?.let { g ->
        ConfirmDialog("Delete this goal?", "Your logged data stays; only the goal is removed.", "Delete", onConfirm = { vm.delete(g.id) },
            onDismiss = { confirmDelete = null }, destructive = true)
    }
}

@Composable
private fun GoalCard(v: GoalView, s: GoalsState, onEdit: () -> Unit, onDelete: () -> Unit) {
    AppCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(GoalMath.title(v.goal, s.unit, v.goal.exerciseId?.let(s.names::get)), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (v.reached) Icon(Icons.Filled.CheckCircle, "Reached", tint = MaterialTheme.colorScheme.primary)
        }
        Muted(v.headline, style = MaterialTheme.typography.bodySmall)
        v.fraction?.let {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().height(8.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
        }
        v.detail?.let { Muted(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp)) }
        v.goal.achievedAt?.let { Muted("Reached on ${dateLabel(it.atZone(java.time.ZoneId.systemDefault()).toLocalDate())}", style = MaterialTheme.typography.labelSmall) }
        TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun GoalDialog(existing: GoalEntity?, s: GoalsState, onSave: (GoalEntity) -> Unit, onArchive: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val u = s.unit
    var type by remember { mutableStateOf(existing?.type ?: GoalType.BODY_WEIGHT) }
    fun display(t: GoalType, v: Double) = when (t) {
        GoalType.BODY_WEIGHT, GoalType.LIFT -> Units.num(Units.kgToDisplay(v, u))
        GoalType.WAIST -> Units.num(Units.cmToDisplay(v, u))
        else -> Units.num(v, 0)
    }
    var target by remember { mutableStateOf(existing?.let { display(it.type, it.targetValue) } ?: "") }
    var exerciseId by remember { mutableStateOf(existing?.exerciseId) }
    var date by remember { mutableStateOf(existing?.targetDate) }
    var pickDate by remember { mutableStateOf(false) }
    var exMenu by remember { mutableStateOf(false) }
    val suffix = when (type) {
        GoalType.BODY_WEIGHT, GoalType.LIFT -> Units.weightUnit(u)
        GoalType.WAIST -> Units.lengthUnit(u)
        GoalType.WEEKLY_WORKOUTS -> "a week"
        GoalType.DAILY_STEPS -> "steps"
    }
    val value = target.toDoubleOrNull()
    val canonical = value?.let {
        when (type) {
            GoalType.BODY_WEIGHT, GoalType.LIFT -> Units.displayToKg(it, u)
            GoalType.WAIST -> Units.displayToCm(it, u)
            else -> it
        }
    }
    val sane = canonical != null && when (type) {
        GoalType.BODY_WEIGHT -> canonical in 30.0..300.0
        GoalType.WAIST -> canonical in 40.0..200.0
        GoalType.WEEKLY_WORKOUTS -> canonical in 1.0..14.0
        GoalType.DAILY_STEPS -> canonical in 1000.0..50000.0
        GoalType.LIFT -> canonical in 1.0..500.0 && exerciseId != null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New goal" else "Edit goal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (existing == null) ChipSelector(GoalType.entries, setOf(type), { it.label }, { type = it; target = "" })
                if (type == GoalType.LIFT) {
                    FieldLabel("Exercise")
                    Box {
                        OutlinedButton(onClick = { exMenu = true }) { Text(exerciseId?.let(s.names::get) ?: "Pick an exercise") }
                        DropdownMenu(expanded = exMenu, onDismissRequest = { exMenu = false }) {
                            if (s.exercises.isEmpty()) DropdownMenuItem(text = { Text("Log an exercise in a workout first") }, onClick = { exMenu = false })
                            s.exercises.forEach { e -> DropdownMenuItem(text = { Text(e.name) }, onClick = { exerciseId = e.id; exMenu = false }) }
                        }
                    }
                }
                FieldLabel("Target")
                NumberField(target, { target = it }, "Target", Modifier.fillMaxWidth(), decimal = type != GoalType.DAILY_STEPS, suffix = suffix)
                FieldLabel("By (optional)")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate = true }) { Text(date?.let(::dateLabel) ?: "No date") }
                    if (date != null) TextButton(onClick = { date = null }) { Text("Clear") }
                }
                if (type == GoalType.BODY_WEIGHT) {
                    Muted("A sustainable pace is usually up to about 0.5–1 kg a week. The app will mention it if the date makes for a steep pace.",
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
                if (onArchive != null) TextButton(onClick = { onArchive(); onDismiss() }) { Text("Archive (hide without deleting)") }
            }
        },
        confirmButton = {
            TextButton(enabled = sane, onClick = {
                val g = (existing ?: GoalEntity(type = type, targetValue = canonical!!)).copy(
                    type = type, targetValue = canonical!!, exerciseId = exerciseId.takeIf { type == GoalType.LIFT }, targetDate = date,
                    // Changing the target re-opens a reached goal.
                    status = if (existing?.status == GoalStatus.ACHIEVED && existing.targetValue != canonical) GoalStatus.ACTIVE else existing?.status ?: GoalStatus.ACTIVE,
                    achievedAt = if (existing?.targetValue != canonical) null else existing?.achievedAt,
                )
                onSave(g)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickDate) DatePickerDialogField(date ?: LocalDate.now().plusMonths(2), { date = if (it.isAfter(LocalDate.now())) it else null }, { pickDate = false })
}
