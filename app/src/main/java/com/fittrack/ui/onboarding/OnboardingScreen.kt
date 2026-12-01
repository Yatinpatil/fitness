package com.fittrack.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import com.fittrack.ui.components.BigButton
import com.fittrack.ui.components.IconBubble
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (step > 0) {
                    LinearProgressIndicator(progress = { step / OnboardingViewModel.LAST.toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp),
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                    Muted("Step $step of ${OnboardingViewModel.LAST}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step == 0) {
                    BigButton("Get started", vm::next, icon = Icons.AutoMirrored.Filled.ArrowForward)
                    return@Row
                }
                IconButton(onClick = vm::back, modifier = Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Spacer(Modifier.weight(1f))
                if (step in 4..5) TextButton(onClick = vm::next) { Text("Skip") }
                if (step < OnboardingViewModel.LAST) {
                    Button(onClick = vm::next, enabled = step != 2 || p.workoutDays.isNotEmpty(), shape = CircleShape,
                        modifier = Modifier.height(52.dp), contentPadding = PaddingValues(horizontal = 28.dp)) { Text("Next", style = MaterialTheme.typography.titleSmall) }
                } else {
                    Button(enabled = !saving, shape = CircleShape, modifier = Modifier.height(52.dp), contentPadding = PaddingValues(horizontal = 28.dp), onClick = {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.finish(onFinished)
                    }) { Text("Looks good", style = MaterialTheme.typography.titleSmall) }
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
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(32.dp)).background(cs.surfaceContainerLow)) {
            MountainArt(Modifier.fillMaxSize())
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Bolt, null, tint = cs.onPrimary, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("FitTrack", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Train smarter.", style = MaterialTheme.typography.displaySmall)
        Text("Live healthier.", style = MaterialTheme.typography.displaySmall, color = cs.primary)
        Spacer(Modifier.height(10.dp))
        Muted("A calm, personal training log and planner. Setup takes about 2 minutes: a few questions, then a week of workouts that fits your time and equipment.")
        Spacer(Modifier.height(18.dp))
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.Lock, cs.primary, size = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Stays on your phone", style = MaterialTheme.typography.titleSmall)
                    Muted("No account, no ads. Works offline. Export or delete everything any time.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Drawn hero art: a soft glow, a sun and two mountain ridges in the app's accent colours. Decoration only. */
@Composable
private fun MountainArt(modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val base = cs.surfaceContainerLow
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sun = Offset(w * 0.68f, h * 0.36f)
        drawCircle(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.35f), Color.Transparent), center = sun, radius = w * 0.6f), radius = w * 0.6f, center = sun)
        drawCircle(Brush.verticalGradient(listOf(cs.tertiary, cs.primary), startY = sun.y - w * 0.12f, endY = sun.y + w * 0.12f), radius = w * 0.12f, center = sun)
        val back = Path().apply {
            moveTo(0f, h * 0.64f); lineTo(w * 0.16f, h * 0.46f); lineTo(w * 0.30f, h * 0.58f); lineTo(w * 0.50f, h * 0.36f)
            lineTo(w * 0.72f, h * 0.60f); lineTo(w * 0.88f, h * 0.47f); lineTo(w, h * 0.56f); lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(back, Brush.verticalGradient(listOf(cs.secondary.copy(alpha = 0.9f), base), startY = h * 0.36f, endY = h))
        val front = Path().apply {
            moveTo(0f, h * 0.80f); lineTo(w * 0.24f, h * 0.60f); lineTo(w * 0.44f, h * 0.78f); lineTo(w * 0.64f, h * 0.56f)
            lineTo(w * 0.86f, h * 0.82f); lineTo(w, h * 0.72f); lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(front, Brush.verticalGradient(listOf(cs.primary, base), startY = h * 0.56f, endY = h))
        // Snow caps: small light triangles on the two front peaks.
        listOf(Offset(w * 0.24f, h * 0.60f), Offset(w * 0.64f, h * 0.56f)).forEach { pk ->
            val cap = Path().apply {
                moveTo(pk.x, pk.y); lineTo(pk.x - w * 0.045f, pk.y + h * 0.045f); lineTo(pk.x + w * 0.05f, pk.y + h * 0.05f); close()
            }
            drawPath(cap, Color.White.copy(alpha = 0.85f))
        }
    }
}
