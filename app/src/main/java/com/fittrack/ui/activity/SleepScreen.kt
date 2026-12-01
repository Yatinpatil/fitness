package com.fittrack.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.SleepLogEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.sleep.SleepMath
import com.fittrack.domain.sleep.SleepSummary
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.BarChart
import com.fittrack.ui.components.ChartPoint
import com.fittrack.ui.components.DatePickerDialogField
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ScaleSelector
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.TimePickerDialog
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.FieldLabel
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class SleepState(
    val logs: List<SleepLogEntity> = emptyList(),
    val checkIns: List<CheckInEntity> = emptyList(),
    val summary: SleepSummary? = null,
    val healthConnect: Boolean = false,
)

class SleepViewModel(private val c: AppContainer) : ViewModel() {
    private val today = LocalDate.now()
    val state = combine(c.activity.sleep(today.minusDays(29), today), c.activity.checkIns(today.minusDays(13), today), c.settings.settings) { l, ci, s ->
        SleepState(l, ci, SleepMath.summary(l, today), s.healthConnectEnabled)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SleepState())

    fun save(s: SleepLogEntity) = viewModelScope.launch { c.activity.saveSleep(s) }
    fun delete(id: String) = viewModelScope.launch { c.activity.deleteSleep(id) }
}

@Composable
fun SleepScreen(onBack: () -> Unit) {
    val vm = appViewModel { SleepViewModel(it) }
    val s by vm.state.collectAsState()
    var editing by remember { mutableStateOf<SleepLogEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val sum = s.summary

    AppScaffold(
        "Sleep & recovery", onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Log sleep") })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bedtime, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(10.dp))
                        Text("Last night", style = MaterialTheme.typography.titleMedium)
                    }
                    val last = sum?.lastNight
                    if (last == null) {
                        Muted("Not logged yet. Tap “Log sleep”" + if (s.healthConnect) ", or it'll come in from Health Connect if your watch or phone tracks it." else ".",
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(SleepMath.label(last.durationMin), style = MaterialTheme.typography.headlineSmall)
                        Muted("${formatTime(last.bedtime.atZone(zone).toLocalTime())} – ${formatTime(last.wakeTime.atZone(zone).toLocalTime())}" +
                            (last.quality?.let { " · quality $it/5" } ?: "") + if (last.source == DataSource.HEALTH_CONNECT) " · Health Connect" else "",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (sum != null && sum.nights7 > 0) {
                item {
                    AppCard {
                        Text("Last 7 nights", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        StatRow(listOf(
                            "average" to (sum.avg7?.let { SleepMath.label((it * 60).toInt()) } ?: "–"),
                            "typical bedtime" to (sum.typicalBedtime?.let(::formatTime) ?: "–"),
                            "nights logged" to "${sum.nights7}",
                        ))
                        SleepMath.trend(sum)?.let { Muted(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                        sum.bedtimeSpreadMin?.let { sp ->
                            Muted(if (sp <= 30) "Bedtimes were fairly regular (within about $sp min)." else "Bedtimes varied by about ±$sp min.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        sum.avgQuality?.let { Muted("Quality averaged ${Units.num(it)}/5.", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    AppCard {
                        Text("Hours asleep, last 14 nights", style = MaterialTheme.typography.titleMedium)
                        val nights = SleepMath.nights(s.logs)
                        val pts = (13 downTo 0).map { today.minusDays(it.toLong()) }.map { d ->
                            val h = SleepMath.hoursFor(d, nights, s.checkIns)
                            val fromCheckIn = h != null && nights[d] == null
                            ChartPoint(d.dayOfMonth.toString(), (h ?: 0.0).toFloat(),
                                (h?.let { SleepMath.label((it * 60).toInt()) + if (fromCheckIn) " (check-in)" else " asleep" } ?: "not logged"))
                        }
                        BarChart(pts, goal = 7f, goalLabel = "7 h", yFormat = { Units.num(it.toDouble(), 0) + " h" })
                        Muted("Check-in sleep fills days without a sleep log. 7 h is a reference line, not a target for you.",
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            val recent = s.checkIns.sortedBy { it.date }
            if (recent.any { it.energy != null || it.soreness != null }) {
                item {
                    AppCard {
                        Text("Recovery (from check-ins)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        fun avg(days: IntRange, f: (CheckInEntity) -> Int?) =
                            recent.filter { (today.toEpochDay() - it.date.toEpochDay()).toInt() in days }.mapNotNull(f).takeIf { it.isNotEmpty() }?.average()
                        StatRow(listOf(
                            "energy, 7 days" to (avg(0..6) { it.energy }?.let { "${Units.num(it)}/5" } ?: "–"),
                            "soreness, 7 days" to (avg(0..6) { it.soreness }?.let { "${Units.num(it)}/5" } ?: "–"),
                            "stress, 7 days" to (avg(0..6) { it.stress }?.let { "${Units.num(it)}/5" } ?: "–"),
                        ))
                        val e1 = avg(0..6) { it.energy }
                        val e0 = avg(7..13) { it.energy }
                        if (e1 != null && e0 != null) {
                            Muted(when {
                                e1 - e0 >= 0.5 -> "Energy is up on the week before."
                                e0 - e1 >= 0.5 -> "Energy is down on the week before. Lighter sessions are fine."
                                else -> "Energy is about the same as the week before."
                            }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
            item { SectionTitle("Nights") }
            if (s.logs.isEmpty()) item { Muted("Your sleep log shows up here.") }
            items(s.logs, key = { it.id }) { l ->
                AppCard(onClick = { if (l.source == DataSource.MANUAL) editing = l }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${dateLabel(l.date)} · ${SleepMath.label(l.durationMin)}", style = MaterialTheme.typography.titleSmall)
                            Muted("${formatTime(l.bedtime.atZone(zone).toLocalTime())} – ${formatTime(l.wakeTime.atZone(zone).toLocalTime())}" +
                                (l.quality?.let { " · quality $it/5" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        }
                        if (l.source == DataSource.HEALTH_CONNECT) Tag("Health Connect")
                        IconButton(onClick = { vm.delete(l.id) }) { Icon(Icons.Filled.Close, "Delete") }
                    }
                }
            }
            item {
                Muted("A personal log, not a sleep assessment. Sleep needs vary; if poor sleep keeps affecting your days, talk to a doctor.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (adding) SleepDialog(null, onSave = vm::save, onDismiss = { adding = false })
    editing?.let { l -> SleepDialog(l, onSave = vm::save, onDismiss = { editing = null }) }
}

@Composable
fun SleepDialog(existing: SleepLogEntity?, onSave: (SleepLogEntity) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    var date by remember { mutableStateOf(existing?.date ?: LocalDate.now()) }
    var bed by remember { mutableStateOf(existing?.bedtime?.atZone(zone)?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(23, 0)) }
    var wake by remember { mutableStateOf(existing?.wakeTime?.atZone(zone)?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(7, 0)) }
    var quality by remember { mutableStateOf(existing?.quality) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var pick by remember { mutableStateOf<String?>(null) }
    val (bedAt, wakeAt) = SleepMath.interval(date, bed, wake, zone)
    val minutes = SleepMath.minutes(bedAt, wakeAt)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Log sleep" else "Edit sleep") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FieldLabel("Woke up on")
                OutlinedButton(onClick = { pick = "date" }) { Text(dateLabel(date)) }
                FieldLabel("Times")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pick = "bed" }) { Text("Bed ${formatTime(bed)}") }
                    OutlinedButton(onClick = { pick = "wake" }) { Text("Up ${formatTime(wake)}") }
                }
                Muted("≈ ${SleepMath.label(minutes)} in bed", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
                ScaleSelector("Quality (optional)", quality, { quality = it }, "Poor", "Great")
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = minutes in 30..(16 * 60), onClick = {
                onSave((existing ?: SleepLogEntity(date = date, bedtime = bedAt, wakeTime = wakeAt, durationMin = minutes)).copy(
                    date = date, bedtime = bedAt, wakeTime = wakeAt, durationMin = minutes, quality = quality, notes = notes.trim(),
                ))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    when (pick) {
        "date" -> DatePickerDialogField(date, { date = if (it.isAfter(LocalDate.now())) LocalDate.now() else it }, { pick = null })
        "bed" -> TimePickerDialog(bed, { bed = it }, { pick = null }, title = "Went to bed")
        "wake" -> TimePickerDialog(wake, { wake = it }, { pick = null }, title = "Woke up")
    }
}
