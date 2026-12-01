package com.fittrack.ui.exercise

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.newId
import com.fittrack.domain.Units
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.MovementPattern
import com.fittrack.domain.model.Muscle
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.progression.ProgressionEngine
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.LinePoint
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.Tone
import com.fittrack.ui.components.TrendChart
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.FieldLabel
import com.fittrack.ui.train.dateLabel
import com.fittrack.ui.train.exerciseSubtitle
import com.fittrack.ui.workout.recordText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

// ---------------------------------------------------------------------------------------------- library

data class LibraryFilter(
    val query: String = "",
    val pattern: MovementPattern? = null,
    val muscle: Muscle? = null,
    val fitsMe: Boolean = true,
    val favorites: Boolean = false,
    val difficulty: com.fittrack.domain.model.Experience? = null,
    /** Exercises that use this equipment; NONE_EQUIPMENT = bodyweight only. */
    val equipment: com.fittrack.domain.model.Equipment? = null,
    val bodyweightOnly: Boolean = false,
)

class LibraryViewModel(c: AppContainer) : ViewModel() {
    private val cat = c.catalog
    val filter = MutableStateFlow(LibraryFilter())
    val state = combine(c.catalog.exercises, c.profiles.profile, filter) { ex, p, f ->
        val q = f.query.trim().lowercase()
        ex.filter { e ->
            (q.isEmpty() || e.name.lowercase().contains(q) || e.primaryMuscle.label.lowercase().contains(q)) &&
                (f.pattern == null || e.pattern == f.pattern) &&
                (f.muscle == null || e.primaryMuscle == f.muscle || f.muscle in e.secondaryMuscles) &&
                (!f.fitsMe || p == null || ExerciseRules.isAllowed(e, p)) &&
                (!f.favorites || e.isFavorite) &&
                (f.difficulty == null || e.difficulty == f.difficulty) &&
                (f.equipment == null || f.equipment in e.equipment) &&
                (!f.bodyweightOnly || e.equipment.isEmpty() || e.equipment == setOf(com.fittrack.domain.model.Equipment.MAT))
        } to p
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<ExerciseEntity>() to null)

    fun toggleFavorite(id: String) = viewModelScope.launch { cat.toggleFavorite(id) }
}

@Composable
fun ExerciseLibraryScreen(pickMode: Boolean, onBack: () -> Unit, onPick: (String) -> Unit, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val vm = appViewModel { LibraryViewModel(it) }
    val (list, _) = vm.state.collectAsState().value
    val f by vm.filter.collectAsState()
    var patternMenu by remember { mutableStateOf(false) }
    var muscleMenu by remember { mutableStateOf(false) }
    var levelMenu by remember { mutableStateOf(false) }
    var equipMenu by remember { mutableStateOf(false) }
    AppScaffold(
        title = if (pickMode) "Add exercise" else "Exercise library",
        onBack = onBack,
        floatingActionButton = {
            if (!pickMode) ExtendedFloatingActionButton(onClick = onCreate, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Custom") })
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                value = f.query, onValueChange = { vm.filter.value = f.copy(query = it) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (f.query.isNotEmpty()) IconButton(onClick = { vm.filter.value = f.copy(query = "") }) { Icon(Icons.Filled.Close, "Clear") } },
                placeholder = { Text("Search exercises") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(f.fitsMe, { vm.filter.value = f.copy(fitsMe = !f.fitsMe) }, { Text("Fits my setup") })
                FilterChip(f.favorites, { vm.filter.value = f.copy(favorites = !f.favorites) }, { Text("Favourites") })
                Column {
                    FilterChip(f.pattern != null, { patternMenu = true }, { Text(f.pattern?.label ?: "Movement") })
                    DropdownMenu(patternMenu, { patternMenu = false }) {
                        DropdownMenuItem(text = { Text("Any movement") }, onClick = { vm.filter.value = f.copy(pattern = null); patternMenu = false })
                        MovementPattern.entries.forEach { p ->
                            DropdownMenuItem(text = { Text(p.label) }, onClick = { vm.filter.value = f.copy(pattern = p); patternMenu = false })
                        }
                    }
                }
                Column {
                    FilterChip(f.muscle != null, { muscleMenu = true }, { Text(f.muscle?.label ?: "Muscle") })
                    DropdownMenu(muscleMenu, { muscleMenu = false }) {
                        DropdownMenuItem(text = { Text("Any muscle") }, onClick = { vm.filter.value = f.copy(muscle = null); muscleMenu = false })
                        Muscle.entries.forEach { m ->
                            DropdownMenuItem(text = { Text(m.label) }, onClick = { vm.filter.value = f.copy(muscle = m); muscleMenu = false })
                        }
                    }
                }
                Column {
                    FilterChip(f.difficulty != null, { levelMenu = true }, { Text(f.difficulty?.label ?: "Level") })
                    DropdownMenu(levelMenu, { levelMenu = false }) {
                        DropdownMenuItem(text = { Text("Any level") }, onClick = { vm.filter.value = f.copy(difficulty = null); levelMenu = false })
                        com.fittrack.domain.model.Experience.entries.forEach { x ->
                            DropdownMenuItem(text = { Text(x.label) }, onClick = { vm.filter.value = f.copy(difficulty = x); levelMenu = false })
                        }
                    }
                }
                Column {
                    FilterChip(f.equipment != null || f.bodyweightOnly, { equipMenu = true },
                        { Text(if (f.bodyweightOnly) "Bodyweight" else f.equipment?.label ?: "Equipment") })
                    DropdownMenu(equipMenu, { equipMenu = false }) {
                        DropdownMenuItem(text = { Text("Any equipment") }, onClick = { vm.filter.value = f.copy(equipment = null, bodyweightOnly = false); equipMenu = false })
                        DropdownMenuItem(text = { Text("Bodyweight only") }, onClick = { vm.filter.value = f.copy(equipment = null, bodyweightOnly = true); equipMenu = false })
                        com.fittrack.domain.model.Equipment.entries.forEach { q ->
                            DropdownMenuItem(text = { Text(q.label) }, onClick = { vm.filter.value = f.copy(equipment = q, bodyweightOnly = false); equipMenu = false })
                        }
                    }
                }
            }
            Muted("${list.size} exercises", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clickable { if (pickMode) onPick(e.id) else onOpen(e.id) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge)
                            Muted(exerciseSubtitle(e) + if (e.isCustom) " · custom" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { vm.toggleFavorite(e.id) }) {
                            Icon(if (e.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = if (e.isFavorite) "Remove favourite" else "Add favourite",
                                tint = if (e.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- detail

class ExerciseDetailViewModel(private val c: AppContainer, id: String) : ViewModel() {
    val state = combine(c.catalog.observe(id), c.catalog.exercises, c.profiles.profile, c.workouts.allHistory) { e, all, p, h ->
        DetailState(e, all.associateBy { it.id }, p, h.filter { it.exerciseId == id })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DetailState())

    fun toggleFavorite() = viewModelScope.launch { state.value.exercise?.let { c.catalog.toggleFavorite(it.id) } }
    fun toggleExcluded() = viewModelScope.launch {
        val id = state.value.exercise?.id ?: return@launch
        c.profiles.update { p -> p.copy(excludedExerciseIds = if (id in p.excludedExerciseIds) p.excludedExerciseIds - id else p.excludedExerciseIds + id) }
    }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { state.value.exercise?.let { c.catalog.deleteCustom(it.id) }; onDone() }
}

data class DetailState(
    val exercise: ExerciseEntity? = null,
    val all: Map<String, ExerciseEntity> = emptyMap(),
    val profile: ProfileEntity? = null,
    val history: List<SetHistoryRow> = emptyList(),
)

@Composable
fun ExerciseDetailScreen(id: String, onBack: () -> Unit, onOpen: (String) -> Unit, onEdit: (String) -> Unit) {
    val vm = appViewModel(key = "ex-$id") { ExerciseDetailViewModel(it, id) }
    val s by vm.state.collectAsState()
    var deleteOpen by remember { mutableStateOf(false) }
    val e = s.exercise
    val p = s.profile
    val u = p?.unitSystem ?: UnitSystem.METRIC
    AppScaffold(
        title = e?.name ?: "Exercise",
        onBack = onBack,
        actions = {
            if (e != null) {
                IconButton(onClick = vm::toggleFavorite) {
                    Icon(if (e.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder, contentDescription = "Favourite")
                }
                if (e.isCustom) {
                    IconButton(onClick = { onEdit(e.id) }) { Icon(Icons.Filled.Edit, "Edit") }
                    IconButton(onClick = { deleteOpen = true }) { Icon(Icons.Filled.Delete, "Delete") }
                }
            }
        },
    ) { pad ->
        if (e == null) return@AppScaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Tag(e.pattern.label); Tag(e.primaryMuscle.label); Tag(e.difficulty.label)
                Tag(if (e.equipment.isEmpty()) "Bodyweight" else e.equipment.joinToString { it.label })
                if (e.unilateral) Tag("Each side")
                if (e.highImpact) Tag("High impact")
            }
            if (p != null) {
                val conflicts = ExerciseRules.conflicts(e, p)
                if (conflicts.isNotEmpty()) Banner(conflicts.joinToString(" · "), Tone.WARNING, Icons.Filled.Warning)
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            OutlinedButton(onClick = {
                // No licensed media ships with the app; a search shows current demos from many coaches.
                val q = android.net.Uri.encode("${e.name} exercise proper form")
                runCatching {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=$q")))
                }
            }) {
                Icon(Icons.Filled.PlayCircle, null); Spacer(Modifier.width(6.dp)); Text("Watch a demo (YouTube search)")
            }
            AppCard {
                Text("How to", style = MaterialTheme.typography.titleSmall)
                Text(e.instructions.ifBlank { "No instructions yet." }, style = MaterialTheme.typography.bodyMedium)
                if (e.cues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Cues", style = MaterialTheme.typography.titleSmall)
                    e.cues.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
                if (e.mistakes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Common mistakes", style = MaterialTheme.typography.titleSmall)
                    Text(e.mistakes, style = MaterialTheme.typography.bodyMedium)
                }
                if (e.secondaryMuscles.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Muted("Also works: " + e.secondaryMuscles.joinToString { it.label }, style = MaterialTheme.typography.bodySmall)
                }
                if (e.stressRegions.isNotEmpty()) {
                    Muted("Loads: " + e.stressRegions.joinToString { it.label.lowercase() }, style = MaterialTheme.typography.bodySmall)
                }
            }
            val easier = e.easierVariationId?.let { s.all[it] }
            val harder = e.harderVariationId?.let { s.all[it] }
            if (easier != null || harder != null) {
                AppCard {
                    Text("Variations", style = MaterialTheme.typography.titleSmall)
                    easier?.let { TextButton(onClick = { onOpen(it.id) }) { Text("Easier: ${it.name}") } }
                    harder?.let { TextButton(onClick = { onOpen(it.id) }) { Text("Harder: ${it.name}") } }
                }
            }
            val sessions = ProgressionEngine.history(s.history)
            if (sessions.isNotEmpty()) {
                SectionTitle("Your history")
                val zone = ZoneId.systemDefault()
                val points = sessions.reversed().mapNotNull { sp ->
                    val date = sp.sets.first().startedAt.atZone(zone).toLocalDate()
                    val (v, label) = when (e.logType) {
                        LogType.WEIGHT_REPS, LogType.WEIGHT_TIME -> (sp.topWeight ?: return@mapNotNull null).let {
                            Units.kgToDisplay(it, u).toFloat() to "${dateLabel(date)}: ${Units.formatWeight(it, u)} top set"
                        }
                        LogType.REPS -> sp.sets.maxOf { it.reps ?: 0 }.let { it.toFloat() to "${dateLabel(date)}: $it reps best set" }
                        else -> sp.sets.maxOf { it.durationSec ?: 0 }.let { it.toFloat() to "${dateLabel(date)}: ${it}s best set" }
                    }
                    LinePoint(date.toEpochDay().toFloat(), v, label)
                }
                if (points.size >= 2) AppCard { TrendChart(raw = emptyList(), trend = points) }
                val records = RecordsCalculator.bests(s.history)[e.id].orEmpty()
                if (records.isNotEmpty()) AppCard {
                    Text("Personal records", style = MaterialTheme.typography.titleSmall)
                    records.forEach { r -> Text("${recordText(r, e, u)} · ${dateLabel(r.achievedAt.atZone(zone).toLocalDate())}", style = MaterialTheme.typography.bodyMedium) }
                }
                AppCard {
                    Text("Recent sessions", style = MaterialTheme.typography.titleSmall)
                    sessions.take(6).forEach { sp ->
                        val date = sp.sets.first().startedAt.atZone(zone).toLocalDate()
                        val setsText = sp.sets.joinToString(", ") { r ->
                            listOfNotNull(r.weightKg?.let { Units.formatWeight(it, u, false) }, r.reps?.toString(), r.durationSec?.let { "${it}s" }).joinToString("×")
                        }
                        Text("${dateLabel(date)}: $setsText", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (p != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Block, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Never suggest this")
                        Muted("The planner and swaps will skip it", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = e.id in p.excludedExerciseIds, onCheckedChange = { vm.toggleExcluded() })
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (deleteOpen) ConfirmDialog("Delete ${e?.name}?", "Past logs keep their sets but show the exercise id.", "Delete",
        onConfirm = { vm.delete(onBack) }, onDismiss = { deleteOpen = false }, destructive = true)
}

// ---------------------------------------------------------------------------------------------- custom exercise editor

class ExerciseEditViewModel(private val c: AppContainer, private val id: String) : ViewModel() {
    val draft = MutableStateFlow<ExerciseEntity?>(null)
    init {
        viewModelScope.launch {
            draft.value = if (id == "new") ExerciseEntity(id = "custom_" + newId().take(8), name = "", primaryMuscle = Muscle.FULL_BODY,
                pattern = MovementPattern.ISOLATION, isCustom = true) else c.catalog.get(id)
        }
    }
    fun update(e: ExerciseEntity) { draft.value = e }
    fun save(onDone: () -> Unit) = viewModelScope.launch {
        val e = draft.value ?: return@launch
        val time = e.logType == LogType.TIME || e.logType == LogType.WEIGHT_TIME
        c.catalog.saveCustom(e.copy(repMin = if (time) 0 else e.repMin, repMax = if (time) 0 else maxOf(e.repMin, e.repMax),
            durationSec = if (time) e.durationSec ?: 30 else null))
        onDone()
    }
}

@Composable
fun ExerciseEditScreen(id: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "exedit-$id") { ExerciseEditViewModel(it, id) }
    val d by vm.draft.collectAsState()
    val e = d
    AppScaffold(title = if (id == "new") "New exercise" else "Edit exercise", onBack = onBack, actions = {
        TextButton(enabled = e?.name?.isNotBlank() == true, onClick = { vm.save(onBack) }) { Text("Save") }
    }) { pad ->
        if (e == null) return@AppScaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            OutlinedTextField(e.name, { vm.update(e.copy(name = it)) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FieldLabel("Movement")
            ChipSelector(MovementPattern.entries, setOf(e.pattern), { it.label }, { vm.update(e.copy(pattern = it)) })
            FieldLabel("Main muscle")
            ChipSelector(Muscle.entries, setOf(e.primaryMuscle), { it.label }, { vm.update(e.copy(primaryMuscle = it)) })
            FieldLabel("Equipment needed")
            ChipSelector(Equipment.entries, e.equipment, { it.label }, { q -> vm.update(e.copy(equipment = if (q in e.equipment) e.equipment - q else e.equipment + q)) })
            FieldLabel("How you log it")
            ChipSelector(LogType.entries, setOf(e.logType), {
                when (it) { LogType.WEIGHT_REPS -> "Weight × reps"; LogType.REPS -> "Reps"; LogType.TIME -> "Time"; LogType.WEIGHT_TIME -> "Weight × time"; LogType.DISTANCE_TIME -> "Distance/time" }
            }, { vm.update(e.copy(logType = it)) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                NumberField(e.defaultSets.toString(), { vm.update(e.copy(defaultSets = it.toIntOrNull() ?: 3)) }, "Sets", Modifier.weight(1f), decimal = false)
                if (e.logType == LogType.TIME || e.logType == LogType.WEIGHT_TIME) {
                    NumberField(e.durationSec?.toString() ?: "", { vm.update(e.copy(durationSec = it.toIntOrNull())) }, "Seconds", Modifier.weight(1f), decimal = false)
                } else {
                    NumberField(e.repMin.toString(), { vm.update(e.copy(repMin = it.toIntOrNull() ?: 0)) }, "Reps min", Modifier.weight(1f), decimal = false)
                    NumberField(e.repMax.toString(), { vm.update(e.copy(repMax = it.toIntOrNull() ?: 0)) }, "Reps max", Modifier.weight(1f), decimal = false)
                }
                NumberField(e.restSec.toString(), { vm.update(e.copy(restSec = it.toIntOrNull() ?: 60)) }, "Rest s", Modifier.weight(1f), decimal = false)
            }
            ToggleRow("Each side separately", e.unilateral) { vm.update(e.copy(unilateral = it)) }
            ToggleRow("Weight is per hand", e.weightPerHand) { vm.update(e.copy(weightPerHand = it)) }
            ToggleRow("Compound (multi-joint)", e.isCompound) { vm.update(e.copy(isCompound = it)) }
            ToggleRow("High impact", e.highImpact) { vm.update(e.copy(highImpact = it)) }
            FieldLabel("Loads these areas")
            ChipSelector(BodyRegion.entries, e.stressRegions, { it.label }, { r ->
                vm.update(e.copy(stressRegions = if (r in e.stressRegions) e.stressRegions - r else e.stressRegions + r))
            })
            OutlinedTextField(e.instructions, { vm.update(e.copy(instructions = it)) }, label = { Text("Instructions") }, minLines = 3,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            Spacer(Modifier.height(16.dp))
            Button(enabled = e.name.isNotBlank(), onClick = { vm.save(onBack) }, modifier = Modifier.fillMaxWidth()) { Text("Save exercise") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
