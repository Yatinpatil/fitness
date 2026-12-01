package com.fittrack.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.CheckInEntity
import com.fittrack.domain.Units
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ScaleSelector
import com.fittrack.ui.components.Stepper
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.fittrack.domain.sleep.SleepMath
import kotlin.math.roundToInt

class CheckInViewModel(private val c: AppContainer) : ViewModel() {
    private val today = LocalDate.now()
    val draft = MutableStateFlow(CheckInEntity(date = today))
    /** Set when sleep was filled in from last night's sleep log. */
    val fromSleepLog = MutableStateFlow(false)
    init {
        viewModelScope.launch {
            val existing = c.activity.checkInOnce(today)
            var d = existing ?: CheckInEntity(date = today)
            val night = SleepMath.nights(c.activity.sleepOnce(today, today))[today]
            if (night != null && d.sleepHours == null) {
                d = d.copy(sleepHours = (night.durationMin / 30.0).roundToInt() / 2.0, sleepQuality = d.sleepQuality ?: night.quality)
                fromSleepLog.value = true
            }
            draft.value = d
        }
    }
    fun update(t: (CheckInEntity) -> CheckInEntity) { draft.value = t(draft.value) }
    fun save(onDone: () -> Unit) = viewModelScope.launch { c.activity.saveCheckIn(draft.value); onDone() }
}

@Composable
fun CheckInScreen(onBack: () -> Unit) {
    val vm = appViewModel { CheckInViewModel(it) }
    val d by vm.draft.collectAsState()
    val r = ReadinessEngine.evaluate(d)
    AppScaffold(
        title = "Daily check-in",
        onBack = onBack,
        bottomBar = {
            Button(onClick = { vm.save(onBack) }, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { Text("Save") }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Muted("Everything is optional. Skip anything you don't feel like answering.")
            Stepper(d.sleepHours?.let { "${Units.num(it)} h" } ?: "–",
                onMinus = { vm.update { it.copy(sleepHours = ((it.sleepHours ?: 7.0) - 0.5).coerceAtLeast(0.0)) } },
                onPlus = { vm.update { it.copy(sleepHours = ((it.sleepHours ?: 6.5) + 0.5).coerceAtMost(14.0)) } },
                Modifier.fillMaxWidth(), label = "Sleep last night")
            if (vm.fromSleepLog.collectAsState().value) Muted("Filled in from your sleep log.", style = MaterialTheme.typography.labelSmall)
            ScaleSelector("Sleep quality", d.sleepQuality, { v -> vm.update { it.copy(sleepQuality = v) } }, "Poor", "Great")
            ScaleSelector("Energy", d.energy, { v -> vm.update { it.copy(energy = v) } }, "Drained", "Full of energy")
            ScaleSelector("Stress", d.stress, { v -> vm.update { it.copy(stress = v) } }, "Calm", "Very stressed")
            ScaleSelector("Muscle soreness", d.soreness, { v -> vm.update { it.copy(soreness = v) } }, "None", "Very sore")
            ScaleSelector("Mood", d.mood, { v -> vm.update { it.copy(mood = v) } }, "Low", "Great")
            OutlinedTextField(d.notes, { n -> vm.update { it.copy(notes = n) } }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            if (r.level != ReadinessLevel.UNKNOWN) {
                AppCard {
                    Text(r.level.label, style = MaterialTheme.typography.titleMedium)
                    Text(r.recommendation)
                    Spacer(Modifier.height(6.dp))
                    Muted("Factors: " + r.factors.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    Muted("A simple wellness heuristic, not a medical score. Ignore it whenever you like.", style = MaterialTheme.typography.labelSmall)
                }
            } else Muted(r.recommendation, style = MaterialTheme.typography.bodySmall)
        }
    }
}
