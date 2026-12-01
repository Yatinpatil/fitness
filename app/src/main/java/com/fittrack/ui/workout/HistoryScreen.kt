package com.fittrack.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.EmptyState
import com.fittrack.ui.components.Muted
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import java.time.format.DateTimeFormatter

class HistoryViewModel(c: AppContainer) : ViewModel() {
    val state = combine(c.workouts.completed(500), c.workouts.allHistory) { s, h -> s to h }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<WorkoutSessionEntity>() to emptyList<SetHistoryRow>())
}

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val vm = appViewModel { HistoryViewModel(it) }
    val (sessions, rows) = vm.state.collectAsState().value
    val setsBySession = rows.groupBy { it.sessionId }
    AppScaffold("History", onBack = onBack) { pad ->
        if (sessions.isEmpty()) {
            EmptyState(Icons.Filled.History, "No workouts yet", "Finished workouts show up here.", Modifier.padding(pad))
            return@AppScaffold
        }
        val grouped = sessions.groupBy { it.date.format(monthFmt) }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grouped.forEach { (month, list) ->
                item(key = month) { Text("$month · ${list.size} workout" + if (list.size == 1) "" else "s", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                items(list, key = { it.id }) { w ->
                    val minutes = w.endedAt?.let { (Duration.between(w.startedAt, it).toMillis() - w.pausedTotalMs) / 60_000 } ?: 0
                    AppCard(onClick = { onOpen(w.id) }) {
                        Text(w.title, style = MaterialTheme.typography.titleMedium)
                        Muted("${dateLabel(w.date)} · $minutes min · ${setsBySession[w.id]?.size ?: 0} sets" +
                            (w.effort?.let { " · effort $it/10" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
