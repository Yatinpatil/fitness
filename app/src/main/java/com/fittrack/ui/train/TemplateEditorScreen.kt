package com.fittrack.ui.train

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.DurationEstimator
import com.fittrack.domain.planner.PlanItem
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Stepper
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.FieldLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TemplateViewModel(private val c: AppContainer, private val id: String) : ViewModel() {
    val template = MutableStateFlow<TemplateEntity?>(null)
    val items = MutableStateFlow<List<TemplateExerciseEntity>>(emptyList())
    val exercises = c.catalog.exercises.map { l -> l.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    init {
        viewModelScope.launch {
            val loaded = if (id == "new") null else c.catalog.getTemplate(id)
            template.value = loaded?.first ?: TemplateEntity(name = "", kind = WorkoutKind.CUSTOM)
            items.value = loaded?.second.orEmpty()
        }
    }

    fun rename(n: String) { template.value = template.value?.copy(name = n) }
    fun kind(k: WorkoutKind) { template.value = template.value?.copy(kind = k) }

    fun add(exId: String) = viewModelScope.launch {
        val e = c.catalog.get(exId) ?: return@launch
        val t = template.value ?: return@launch
        items.value = items.value + TemplateExerciseEntity(
            templateId = t.id, exerciseId = e.id, orderIndex = items.value.size, sets = e.defaultSets,
            repMin = e.repMin, repMax = e.repMax, durationSec = e.durationSec, restSec = e.restSec,
            priority = if (e.isCompound) 1 else 2,
        )
    }

    fun edit(i: Int, t: (TemplateExerciseEntity) -> TemplateExerciseEntity) {
        items.value = items.value.toMutableList().also { it[i] = t(it[i]) }
    }

    fun remove(i: Int) { items.value = items.value.toMutableList().also { it.removeAt(i) } }
    fun move(i: Int, d: Int) {
        val j = i + d
        if (j !in items.value.indices) return
        items.value = items.value.toMutableList().also { val x = it[i]; it[i] = it[j]; it[j] = x }
    }

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        val t = template.value ?: return@launch
        c.catalog.saveTemplate(t.copy(name = t.name.ifBlank { "My workout" }), items.value)
        onDone()
    }

    fun start(onStarted: (String) -> Unit) = viewModelScope.launch {
        val t = template.value ?: return@launch
        c.catalog.saveTemplate(t.copy(name = t.name.ifBlank { "My workout" }), items.value)
        onStarted(c.workouts.startFromTemplate(t, items.value, c.catalog.map()))
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch { template.value?.let { c.catalog.deleteTemplate(it.id) }; onDone() }
}

@Composable
fun TemplateEditorScreen(
    id: String,
    pickedExerciseId: String?,
    onPickedConsumed: () -> Unit,
    onBack: () -> Unit,
    onAddExercise: () -> Unit,
    onStarted: (String) -> Unit,
) {
    val vm = appViewModel(key = "template-$id") { TemplateViewModel(it, id) }
    val t by vm.template.collectAsState()
    val items by vm.items.collectAsState()
    val ex by vm.exercises.collectAsState()
    var deleteOpen by remember { mutableStateOf(false) }
    LaunchedEffect(pickedExerciseId) { pickedExerciseId?.let { vm.add(it); onPickedConsumed() } }
    val est = DurationEstimator.estimateMinutes(items.map { PlanItem(it.exerciseId, it.sets, it.repMin, it.repMax, it.durationSec, it.restSec, it.priority) }, ex, 5)

    AppScaffold(
        title = if (id == "new") "New template" else "Template",
        onBack = onBack,
        actions = {
            if (id != "new") IconButton(onClick = { deleteOpen = true }) { Icon(Icons.Filled.Delete, "Delete template") }
            TextButton(onClick = { vm.save(onBack) }) { Text("Save") }
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onAddExercise, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Add, null); Text("Exercise") }
                Button(onClick = { vm.start(onStarted) }, enabled = items.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Start")
                }
            }
        },
    ) { pad ->
        val tpl = t ?: return@AppScaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(tpl.name, vm::rename, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FieldLabel("Type")
                ChipSelector(WorkoutKind.entries.filter { it != WorkoutKind.CARDIO }, setOf(tpl.kind), { it.label }, vm::kind)
                Muted("About $est min", modifier = Modifier.padding(top = 8.dp))
            }
            itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
                val e: ExerciseEntity? = ex[item.exerciseId]
                val timed = e?.logType == LogType.TIME || e?.logType == LogType.WEIGHT_TIME
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e?.name ?: item.exerciseId, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.move(i, -1) }) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                        IconButton(onClick = { vm.move(i, 1) }) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                        IconButton(onClick = { vm.remove(i) }) { Icon(Icons.Filled.Close, "Remove") }
                    }
                    Stepper("${item.sets}", { vm.edit(i) { it.copy(sets = (it.sets - 1).coerceAtLeast(1)) } },
                        { vm.edit(i) { it.copy(sets = it.sets + 1) } }, Modifier.fillMaxWidth(), "Sets")
                    if (timed) {
                        Stepper("${item.durationSec ?: 30}s", { vm.edit(i) { it.copy(durationSec = ((it.durationSec ?: 30) - 5).coerceAtLeast(5)) } },
                            { vm.edit(i) { it.copy(durationSec = (it.durationSec ?: 30) + 5) } }, Modifier.fillMaxWidth(), "Time")
                    } else {
                        Stepper("${item.repMin}", { vm.edit(i) { it.copy(repMin = (it.repMin - 1).coerceAtLeast(1)) } },
                            { vm.edit(i) { it.copy(repMin = it.repMin + 1, repMax = maxOf(it.repMax, it.repMin + 1)) } }, Modifier.fillMaxWidth(), "Reps from")
                        Stepper("${item.repMax}", { vm.edit(i) { it.copy(repMax = (it.repMax - 1).coerceAtLeast(it.repMin)) } },
                            { vm.edit(i) { it.copy(repMax = it.repMax + 1) } }, Modifier.fillMaxWidth(), "Reps to")
                    }
                    Stepper(Units.shortDuration(item.restSec), { vm.edit(i) { it.copy(restSec = (it.restSec - 15).coerceAtLeast(15)) } },
                        { vm.edit(i) { it.copy(restSec = it.restSec + 15) } }, Modifier.fillMaxWidth(), "Rest")
                }
            }
            if (items.isEmpty()) item { Muted("Add exercises from the library.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    if (deleteOpen) ConfirmDialog("Delete template?", "Past workouts aren't affected.", "Delete",
        onConfirm = { vm.delete(onBack) }, onDismiss = { deleteOpen = false }, destructive = true)
}
