package com.fittrack.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.DatePickerDialogField
import com.fittrack.ui.components.LinePoint
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.TrendChart
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class MetricsViewModel(private val c: AppContainer) : ViewModel() {
    val state = combine(c.activity.allMetrics(), c.profiles.profile) { m, p -> m to (p?.unitSystem ?: UnitSystem.METRIC) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<MetricEntryEntity>() to UnitSystem.METRIC)

    fun add(type: MetricType, value: Double, value2: Double?, date: LocalDate, notes: String) = viewModelScope.launch {
        val at = if (date == LocalDate.now()) java.time.Instant.now() else date.atTime(LocalTime.of(8, 0)).atZone(ZoneId.systemDefault()).toInstant()
        c.activity.addMetric(type, value, value2, at, notes)
    }

    fun delete(id: String) = viewModelScope.launch { c.activity.deleteMetric(id) }
}

fun metricText(m: MetricEntryEntity, u: UnitSystem): String = when (m.type) {
    MetricType.WEIGHT -> Units.formatWeight(m.value, u)
    MetricType.WAIST -> Units.formatLength(m.value, u)
    MetricType.RESTING_HR -> "${m.value.toInt()} bpm"
    MetricType.BLOOD_PRESSURE -> "${m.value.toInt()}/${m.value2?.toInt() ?: "–"} mmHg"
}

private fun toDisplay(type: MetricType, v: Double, u: UnitSystem) = when (type) {
    MetricType.WEIGHT -> Units.kgToDisplay(v, u)
    MetricType.WAIST -> Units.cmToDisplay(v, u)
    else -> v
}

private fun fromDisplay(type: MetricType, v: Double, u: UnitSystem) = when (type) {
    MetricType.WEIGHT -> Units.displayToKg(v, u)
    MetricType.WAIST -> Units.displayToCm(v, u)
    else -> v
}

@Composable
fun MetricsScreen(onBack: () -> Unit) {
    val vm = appViewModel { MetricsViewModel(it) }
    val (all, u) = vm.state.collectAsState().value
    var tab by remember { mutableStateOf(MetricType.WEIGHT) }
    var addOpen by remember { mutableStateOf(false) }
    val list = all.filter { it.type == tab }
    AppScaffold(
        title = "Measurements", onBack = onBack,
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { addOpen = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ScrollableTabRow(selectedTabIndex = MetricType.entries.indexOf(tab), edgePadding = 16.dp) {
                    MetricType.entries.forEach { t -> Tab(selected = t == tab, onClick = { tab = t }, text = { Text(t.label) }) }
                }
            }
            val sorted = list.sortedBy { it.measuredAt }
            if (sorted.size >= 2) item {
                AppCard(Modifier.padding(horizontal = 16.dp)) {
                    val raw = sorted.map { LinePoint(it.date.toEpochDay().toFloat(), toDisplay(tab, it.value, u).toFloat(), "${dateLabel(it.date)}: ${metricText(it, u)}") }
                    if (tab == MetricType.WEIGHT) {
                        val trend = movingAverage(sorted, 7).map { (d, v) ->
                            LinePoint(d.toEpochDay().toFloat(), toDisplay(tab, v, u).toFloat(), "${dateLabel(d)}: 7-day avg ${Units.formatWeight(v, u)}")
                        }
                        TrendChart(raw, trend)
                    } else TrendChart(emptyList(), raw)
                }
            }
            if (list.isEmpty()) item { Muted("No ${tab.label.lowercase()} entries yet.", modifier = Modifier.padding(16.dp)) }
            items(list, key = { it.id }) { m ->
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text(metricText(m, u), style = MaterialTheme.typography.titleMedium)
                        Muted(dateLabel(m.date) + if (m.notes.isNotBlank()) " · ${m.notes}" else "", style = MaterialTheme.typography.bodySmall)
                    }
                    if (m.source != com.fittrack.domain.model.DataSource.MANUAL) Tag(m.source.label)
                    IconButton(onClick = { vm.delete(m.id) }) { Icon(Icons.Filled.Close, "Delete entry") }
                }
            }
        }
    }
    if (addOpen) AddMetricDialog(tab, u, onSave = vm::add, onDismiss = { addOpen = false })
}

@Composable
private fun AddMetricDialog(type: MetricType, u: UnitSystem, onSave: (MetricType, Double, Double?, LocalDate, String) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf("") }
    var v2 by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var pick by remember { mutableStateOf(false) }
    val suffix = when (type) {
        MetricType.WEIGHT -> Units.weightUnit(u); MetricType.WAIST -> Units.lengthUnit(u); MetricType.RESTING_HR -> "bpm"; MetricType.BLOOD_PRESSURE -> "mmHg"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${type.label.lowercase()}") },
        text = {
            androidx.compose.foundation.layout.Column {
                if (type == MetricType.BLOOD_PRESSURE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(v, { v = it }, "Systolic", Modifier.weight(1f), decimal = false)
                        NumberField(v2, { v2 = it }, "Diastolic", Modifier.weight(1f), decimal = false)
                    }
                } else NumberField(v, { v = it }, type.label, suffix = suffix)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { pick = true }) { Text(dateLabel(date)) }
                OutlinedTextField(notes, { notes = it }, label = { Text("Note") }, singleLine = true)
                if (type == MetricType.BLOOD_PRESSURE || type == MetricType.RESTING_HR) {
                    Muted("For your own records only; FitTrack doesn't interpret these readings.", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = v.toDoubleOrNull() != null, onClick = {
                onSave(type, fromDisplay(type, v.toDouble(), u), v2.toDoubleOrNull(), date, notes); onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pick) DatePickerDialogField(date, { date = it }, { pick = false })
}
