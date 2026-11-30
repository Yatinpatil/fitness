package com.fittrack.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.planner.GeneratedWorkout
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.AboutSection
import com.fittrack.ui.profile.EquipmentSection
import com.fittrack.ui.profile.GoalSection
import com.fittrack.ui.profile.RestrictionsSection
import com.fittrack.ui.profile.SAFETY_TEXT
import com.fittrack.ui.profile.ScheduleSection
import com.fittrack.ui.train.PlanPreviewList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class OnboardingViewModel(private val c: AppContainer) : ViewModel() {
    val draft = MutableStateFlow(ProfileEntity())
    val step = MutableStateFlow(0)
    val weightText = MutableStateFlow("")
    val waistText = MutableStateFlow("")
    val preview = MutableStateFlow<List<GeneratedWorkout>>(emptyList())
    val previewWeekStart = MutableStateFlow<LocalDate?>(null)
    val exercises = MutableStateFlow<Map<String, ExerciseEntity>>(emptyMap())
    val saving = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            c.profiles.get()?.let { draft.value = it }
            c.catalog.ensureSeeded()
            exercises.value = c.catalog.map()
        }
    }

    fun update(p: ProfileEntity) { draft.value = p }

    fun next() {
        step.value = (step.value + 1).coerceAtMost(LAST)
        if (step.value == LAST) buildPreview()
    }

    fun back() { step.value = (step.value - 1).coerceAtLeast(0) }

    private fun buildPreview() = viewModelScope.launch {
        val today = LocalDate.now()
        val p = draft.value
        var ws = c.plans.weekStart(today, p)
        var plan = c.plans.previewWeek(ws, p, today)
        if (plan.isEmpty()) {
            ws = ws.plusWeeks(1)
            plan = c.plans.previewWeek(ws, p)
        }
        previewWeekStart.value = ws
        preview.value = plan
    }

    fun finish(onDone: () -> Unit) = viewModelScope.launch {
        saving.value = true
        val p = draft.value.copy(onboardingComplete = true)
        c.profiles.save(p)
        weightText.value.toDoubleOrNull()?.let { c.activity.addMetric(MetricType.WEIGHT, Units.displayToKg(it, p.unitSystem)) }
        waistText.value.toDoubleOrNull()?.let { c.activity.addMetric(MetricType.WAIST, Units.displayToCm(it, p.unitSystem)) }
        val ws = previewWeekStart.value
        if (ws != null) {
            c.plans.applyWeek(ws, preview.value, LocalDate.now())
            val current = c.plans.weekStart(LocalDate.now(), p)
            c.settings.update { it.copy(lastAutoPlannedWeek = current.toString()) }
        }
        c.reminders.rescheduleAll()
        saving.value = false
        onDone()
    }

    companion object { const val LAST = 6 }
}

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val vm = appViewModel { OnboardingViewModel(it) }
    val step by vm.step.collectAsState()
    val p by vm.draft.collectAsState()
    val saving by vm.saving.collectAsState()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.finish(onFinished) }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                LinearProgressIndicator(progress = { (step + 1) / (OnboardingViewModel.LAST + 1f) }, modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            }
        },
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) OutlinedButton(onClick = vm::back) { Text("Back") }
                Spacer(Modifier.weight(1f))
                if (step in 4..5) TextButton(onClick = vm::next) { Text("Skip") }
                if (step < OnboardingViewModel.LAST) {
                    Button(onClick = vm::next, enabled = step != 2 || p.workoutDays.isNotEmpty()) { Text(if (step == 0) "Get started" else "Next") }
                } else {
                    Button(enabled = !saving, onClick = {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.finish(onFinished)
                    }) { Text("Looks good") }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            when (step) {
                0 -> Welcome()
                1 -> { Title("Your goal"); GoalSection(p, vm::update) }
                2 -> { Title("Your schedule"); ScheduleSection(p, vm::update) }
                3 -> { Title("Equipment"); EquipmentSection(p, vm::update) }
                4 -> {
                    Title("About you")
                    Muted("All optional. Only used to show your progress.")
                    AboutSection(p, vm::update)
                    val w by vm.weightText.collectAsState()
                    val waist by vm.waistText.collectAsState()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(w, { vm.weightText.value = it }, "Weight", Modifier.weight(1f), suffix = Units.weightUnit(p.unitSystem))
                        NumberField(waist, { vm.waistText.value = it }, "Waist", Modifier.weight(1f), suffix = Units.lengthUnit(p.unitSystem))
                    }
                }
                5 -> {
                    Title("Safety first")
                    Banner(SAFETY_TEXT, Tone.WARNING, Icons.Filled.Shield)
                    RestrictionsSection(p, vm::update)
                }
                else -> {
                    Title("Your first week")
                    val plan by vm.preview.collectAsState()
                    val ex by vm.exercises.collectAsState()
                    val ws by vm.previewWeekStart.collectAsState()
                    if (ws != null && ws!!.isAfter(LocalDate.now())) Muted("No workout days left this week, so your plan starts next week.")
                    Muted("Every session can be moved, shortened, swapped or skipped later.")
                    Spacer(Modifier.height(8.dp))
                    PlanPreviewList(plan, ex, p.unitSystem)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Welcome() {
    Column(Modifier.padding(top = 32.dp)) {
        Text("FitTrack", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text("A calm, personal training log and planner.", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(20.dp))
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.padding(6.dp))
                Column {
                    Text("Stays on your phone", style = MaterialTheme.typography.titleSmall)
                    Muted("No account, no ads, no tracking. Works offline. Export or delete everything any time.")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Muted("Setup takes about 2 minutes. You'll answer a few questions and get a week of workouts that fits your time and equipment.")
    }
}
