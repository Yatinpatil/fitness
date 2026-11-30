package com.fittrack.ui.activity

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.EmptyState
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Stepper
import com.fittrack.ui.components.TimePickerDialog
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.dayShort
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.profile.orderedDays
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class HabitsViewModel(private val c: AppContainer) : ViewModel() {
    private val today = LocalDate.now()
    val state = combine(c.activity.allHabits, c.activity.habitLogs(today.minusDays(27), today), c.profiles.profile) { h, l, p -> Triple(h, l, p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Triple(emptyList<HabitEntity>(), emptyList<HabitLogEntity>(), null))

    fun save(h: HabitEntity) = viewModelScope.launch { c.activity.saveHabit(h); c.reminders.rescheduleAll() }
    fun delete(h: HabitEntity) = viewModelScope.launch { c.reminders.cancelHabit(h.id); c.activity.deleteHabit(h.id) }
}

@Composable
fun HabitsScreen(onBack: () -> Unit) {
    val vm = appViewModel { HabitsViewModel(it) }
    val (habits, logs, profile) = vm.state.collectAsState().value
    var editing by remember { mutableStateOf<HabitEntity?>(null) }
    val today = LocalDate.now()
    AppScaffold(
        title = "Habits", onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { editing = HabitEntity(name = "", orderIndex = habits.size) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New habit") })
        },
    ) { pad ->
        if (habits.isEmpty()) {
            EmptyState(Icons.Filled.CheckCircle, "No habits yet", "Small, specific habits work best: walk after lunch, stretch before bed, take the stairs.",
                Modifier.padding(pad))
            return@AppScaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(habits, key = { it.id }) { h ->
                val created = h.createdAt.atZone(ZoneId.systemDefault()).toLocalDate()
                val days = (27 downTo 0).map { today.minusDays(it.toLong()) }
                val scheduled = days.filter { it.dayOfWeek.value in h.days && !it.isBefore(created) }
                val done = scheduled.count { d -> (logs.firstOrNull { it.habitId == h.id && it.date == d }?.count ?: 0) >= h.targetPerDay }
                AppCard(onClick = { editing = h }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.name + if (!h.active) " (paused)" else "", style = MaterialTheme.typography.titleMedium)
                            Muted(
                                (if (h.days.size == 7) "Every day" else orderedDays(profile?.weekStartDay ?: 1).filter { it in h.days }.joinToString { dayShort(it) }) +
                                    (if (h.targetPerDay > 1) " · ${h.targetPerDay}× a day" else "") +
                                    (h.reminderTime?.let { " · reminder ${formatTime(it)}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Muted(if (scheduled.isEmpty()) "–" else "$done/${scheduled.size}", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(8.dp))
                    // 4-week strip: one square per day; filled = done, outlined = scheduled, faint = not scheduled.
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.semantics {
                        contentDescription = "$done of ${scheduled.size} scheduled days done in the last 4 weeks"
                    }) {
                        days.forEach { d ->
                            val isSched = d in scheduled
                            val isDone = (logs.firstOrNull { it.habitId == h.id && it.date == d }?.count ?: 0) >= h.targetPerDay
                            Box(Modifier.weight(1f).height(14.dp).background(
                                when {
                                    isDone -> MaterialTheme.colorScheme.primary
                                    isSched -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                }, RoundedCornerShape(3.dp),
                            ))
                        }
                    }
                    Muted("Last 4 weeks. Missing a day is normal; streaks aren't the point.", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    editing?.let { h -> HabitDialog(h, profile?.weekStartDay ?: 1, onSave = vm::save, onDelete = { vm.delete(h) }, onDismiss = { editing = null }) }
}

@Composable
private fun HabitDialog(initial: HabitEntity, weekStart: Int, onSave: (HabitEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var h by remember { mutableStateOf(initial) }
    var pickTime by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isBlank()) "New habit" else "Edit habit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(h.name, { h = h.copy(name = it) }, label = { Text("Habit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChipSelector(orderedDays(weekStart), h.days, { dayShort(it) }, { d -> h = h.copy(days = if (d in h.days) h.days - d else h.days + d) })
                Stepper("${h.targetPerDay}×", { h = h.copy(targetPerDay = (h.targetPerDay - 1).coerceAtLeast(1)) },
                    { h = h.copy(targetPerDay = h.targetPerDay + 1) }, Modifier.fillMaxWidth(), "Times per day")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reminder", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { pickTime = true }) { Text(h.reminderTime?.let(::formatTime) ?: "None") }
                    if (h.reminderTime != null) TextButton(onClick = { h = h.copy(reminderTime = null) }) { Text("Clear") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", modifier = Modifier.weight(1f))
                    Switch(h.active, { h = h.copy(active = it) })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = h.name.isNotBlank() && h.days.isNotEmpty(), onClick = { onSave(h.copy(name = h.name.trim())); onDismiss() }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (initial.name.isNotBlank()) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
    if (pickTime) TimePickerDialog(h.reminderTime ?: LocalTime.of(13, 0), { h = h.copy(reminderTime = it) }, { pickTime = false })
}
