package com.fittrack.ui.workout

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.fittrack.data.db.SetLogEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.data.repo.SessionDetail
import com.fittrack.domain.Units
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.records.PersonalRecord
import com.fittrack.domain.records.RecordType
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.domain.review.ActivityMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.EmptyState
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.NameDialog
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class SummaryState(
    val detail: SessionDetail? = null,
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val profile: ProfileEntity? = null,
    val history: List<SetHistoryRow> = emptyList(),
)

class SummaryViewModel(private val c: AppContainer, private val id: String) : ViewModel() {
    val state: StateFlow<SummaryState> = combine(
        c.workouts.observeDetail(id), c.catalog.exercises, c.profiles.profile, c.workouts.allHistory,
    ) { d, ex, p, h -> SummaryState(d, ex.associateBy { it.id }, p, h) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SummaryState())

    fun editSet(setId: String, t: (SetLogEntity) -> SetLogEntity) = viewModelScope.launch { c.workouts.editSet(setId, t) }
    fun saveMeta(effort: Int?, notes: String) = viewModelScope.launch { c.workouts.updateSessionMeta(id, effort, notes) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { c.workouts.deleteCompleted(id); onDone() }
    fun saveTemplate(name: String) = viewModelScope.launch { c.workouts.saveAsTemplate(id, name, c.catalog) }
}

fun recordText(r: PersonalRecord, ex: ExerciseEntity?, u: UnitSystem): String {
    val perHand = if (ex?.weightPerHand == true) " per hand" else ""
    return when (r.type) {
        RecordType.HEAVIEST -> "Heaviest: ${Units.formatWeight(r.value, u)}$perHand" + (r.reps?.let { " × $it" } ?: "")
        RecordType.EST_1RM -> "Est. 1-rep max: ${Units.formatWeight(r.value, u)}$perHand (estimate)"
        RecordType.MOST_REPS -> "Most reps: ${r.value.toInt()}"
        RecordType.LONGEST_TIME -> "Longest: ${Units.shortDuration(r.value.toInt())}"
        RecordType.BEST_VOLUME -> "Best set: ${Units.formatWeight(r.value, u)}·reps"
    }
}

@Composable
fun SummaryScreen(id: String, onBack: () -> Unit, onDone: () -> Unit, onExercise: (String) -> Unit) {
    val vm = appViewModel(key = "summary-$id") { SummaryViewModel(it, id) }
    val s by vm.state.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var templateOpen by remember { mutableStateOf(false) }
    val d = s.detail
    val u = s.profile?.unitSystem ?: UnitSystem.METRIC

    AppScaffold(
        title = "Workout summary",
        onBack = onBack,
        actions = {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Save as template") }, onClick = { menu = false; templateOpen = true })
                DropdownMenuItem(text = { Text("Delete workout") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    onClick = { menu = false; deleteOpen = true })
            }
        },
        bottomBar = {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { Text("Done") }
        },
    ) { pad ->
        if (d == null) {
            EmptyState(Icons.Filled.FitnessCenter, "Workout not found", "It may have been deleted.", Modifier.padding(pad))
            return@AppScaffold
        }
        val session = d.session
        val working = d.sets.filter { it.completed && it.type == SetType.WORKING }
        val rows = s.history.filter { it.sessionId == id }
        val volume = ActivityMath.volumeKg(rows)
        val prs = RecordsCalculator.prsInSession(id, s.history)
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(session.title, style = MaterialTheme.typography.headlineSmall)
                Muted("${dateLabel(session.date)} · ${session.startedAt.atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))}")
            }
            item {
                AppCard {
                    StatRow(listOf(
                        "Duration" to Units.clock(d.elapsed().seconds),
                        "Sets" to working.size.toString(),
                        "Exercises" to d.exercises.size.toString(),
                        "Volume" to if (volume > 0) Units.formatWeight(volume, u) else "–",
                    ))
                    if (volume > 0) Muted("Volume = load × reps, a rough guide only.", style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
            if (prs.isNotEmpty()) item {
                AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(8.dp))
                        Text("New personal records", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    prs.forEach { r ->
                        val ex = s.exercises[r.exerciseId]
                        Text("${ex?.name ?: r.exerciseId}: ${recordText(r, ex, u)}", color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { EffortNotes(session, vm::saveMeta) }
            items(d.exercises.sortedBy { it.orderIndex }, key = { it.id }) { se ->
                ExerciseLogCard(
                    se = se, ex = s.exercises[se.exerciseId], sets = d.setsFor(se.id), unit = u, last = null, suggestion = null,
                    onToggle = {}, onEdit = vm::editSet, onAddSet = {}, onRemoveSet = {}, onSwap = {}, onDiscomfort = {},
                    onMoveUp = {}, onMoveDown = {}, onRemove = {}, onApply = {}, onOpen = { onExercise(se.exerciseId) },
                    editingCompleted = true,
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    if (deleteOpen) ConfirmDialog("Delete this workout?", "Its sets and records are removed from history.", "Delete",
        onConfirm = { vm.delete(onBack) }, onDismiss = { deleteOpen = false }, destructive = true)
    if (templateOpen) NameDialog("Save as template", d?.session?.title ?: "", onSave = vm::saveTemplate, onDismiss = { templateOpen = false })
}

@Composable
private fun EffortNotes(session: WorkoutSessionEntity, onSave: (Int?, String) -> Unit) {
    var notes by remember(session.id) { mutableStateOf(session.notes) }
    AppCard {
        Text("Effort", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..10).forEach { v ->
                TextButton(onClick = { onSave(if (session.effort == v) null else v, notes) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp)) {
                    Text("$v", color = if (session.effort == v) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = if (session.effort == v) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                }
            }
        }
        OutlinedTextField(notes, { notes = it; onSave(session.effort, it) }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
    }
}
