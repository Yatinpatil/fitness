package com.fittrack.ui.profile

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.domain.model.ThemeMode
import com.fittrack.notifications.Notifications
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.components.TimePickerDialog
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val state = combine(c.profiles.profile, c.settings.settings) { p, s -> p to s }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null to AppSettings())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun updateSettings(t: (AppSettings) -> AppSettings) = viewModelScope.launch {
        c.settings.update(t)
        c.reminders.rescheduleAll()
    }
}

// ---------------------------------------------------------------------------------------------- profile hub

@Composable
fun ProfileScreen(
    onEdit: () -> Unit, onReminders: () -> Unit, onHealth: () -> Unit, onCoach: () -> Unit, onNutrition: () -> Unit,
    onData: () -> Unit, onSafety: () -> Unit,
) {
    val vm = appViewModel { SettingsViewModel(it) }
    val (p, s) = vm.state.collectAsState().value
    AppScaffold("Profile") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (p != null) AppCard {
                Text(p.displayName ?: "You", style = MaterialTheme.typography.titleLarge)
                Muted("${p.primaryGoal.label} · ${p.experience.label} · ${p.workoutDays.size} days/week · ${p.sessionMinutes} min")
                Muted(if (p.equipment.isEmpty()) "Bodyweight" else p.equipment.joinToString { it.label }, style = MaterialTheme.typography.bodySmall)
            }
            AppCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
                NavRow(Icons.Filled.Person, "Goals, schedule & equipment", "Restrictions, targets, units", onEdit)
                HorizontalDivider()
                NavRow(Icons.Filled.Notifications, "Reminders", "Workout, movement, water, check-in, review", onReminders)
                HorizontalDivider()
                NavRow(Icons.Filled.Favorite, "Health Connect", if (s.healthConnectEnabled) "Connected" else "Optional: steps, activities, weight", onHealth)
                HorizontalDivider()
                NavRow(Icons.Filled.Restaurant, "Food", if (s.nutritionEnabled) "Targets, saved meals, your own foods" else "Off", onNutrition)
                HorizontalDivider()
                NavRow(Icons.Filled.AutoAwesome, "AI coach", if (s.coachEnabled) "API key, model, spending limits" else "Off", onCoach)
                HorizontalDivider()
                NavRow(Icons.Filled.Save, "Data & backup", "Export, import, reset", onData)
                HorizontalDivider()
                NavRow(Icons.Filled.Shield, "Safety", "When to stop and get help", onSafety)
            }
            AppCard {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(selected = s.themeMode == m, onClick = { vm.updateSettings { it.copy(themeMode = m) } },
                            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) {
                            Text(when (m) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" })
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= 31) SwitchRow("Wallpaper colours", "Use Android dynamic colour", s.dynamicColor) { v -> vm.updateSettings { it.copy(dynamicColor = v) } }
                SwitchRow("Haptics", "Buzz when a set is completed", s.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
                SwitchRow("Keep screen on", "During workouts", s.keepScreenOn) { v -> vm.updateSettings { it.copy(keepScreenOn = v) } }
                SwitchRow("Rest timer alert", "Notify when rest ends, even with the screen off", s.restTimerAlerts) { v -> vm.updateSettings { it.copy(restTimerAlerts = v) } }
            }
            Muted("FitTrack 0.1 · personal build · all data stored on this device", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Muted(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Muted(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------------------------------------- edit profile

class EditProfileViewModel(private val c: AppContainer) : ViewModel() {
    val draft = MutableStateFlow<ProfileEntity?>(null)
    init { viewModelScope.launch { draft.value = c.profiles.require() } }
    fun update(p: ProfileEntity) { draft.value = p }
    fun save(regenerate: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        draft.value?.let { c.profiles.save(it) }
        if (regenerate) c.plans.regenerateFrom()
        c.reminders.rescheduleAll()
        onDone()
    }
}

@Composable
fun EditProfileScreen(onBack: () -> Unit) {
    val vm = appViewModel { EditProfileViewModel(it) }
    val d by vm.draft.collectAsState()
    var askRegen by remember { mutableStateOf(false) }
    AppScaffold(
        "Goals & setup", onBack = onBack,
        bottomBar = {
            Button(onClick = { askRegen = true }, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { Text("Save") }
        },
    ) { pad ->
        val p = d ?: return@AppScaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            GoalSection(p, vm::update)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            ScheduleSection(p, vm::update)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            EquipmentSection(p, vm::update)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            RestrictionsSection(p, vm::update)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            TargetsSection(p, vm::update)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            AboutSection(p, vm::update)
            Spacer(Modifier.height(24.dp))
        }
    }
    if (askRegen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askRegen = false },
            title = { Text("Update this week's plan?") },
            text = { Text("Rebuild the remaining workouts of this week from your new settings? Completed workouts stay as they are.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { askRegen = false; vm.save(true, onBack) }) { Text("Rebuild") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { askRegen = false; vm.save(false, onBack) }) { Text("Just save") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------- reminders

@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val (p, s) = vm.state.collectAsState().value
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(Notifications.canPost(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canPost = Notifications.canPost(context) }
    var timeFor by remember { mutableStateOf<String?>(null) }

    AppScaffold("Reminders", onBack = onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!canPost) {
                Banner("Notifications are off for FitTrack. Tap to allow them.", Tone.WARNING, Icons.Filled.Notifications) {
                    if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }
            Muted("All reminders are local and optional. Android may deliver them a few minutes late to save battery.", style = MaterialTheme.typography.bodySmall)
            AppCard {
                SwitchRow("Workout", "On workout days at your preferred time (${p?.preferredWorkoutTime?.let(::formatTime) ?: "no time set"})",
                    s.workoutReminder) { v -> vm.updateSettings { it.copy(workoutReminder = v) } }
            }
            AppCard {
                SwitchRow("Movement breaks", "For desk days", s.movementReminders) { v -> vm.updateSettings { it.copy(movementReminders = v) } }
                if (s.movementReminders) {
                    FieldLabel("Every")
                    ChipSelector(listOf(30, 45, 60, 90, 120), setOf(s.movementIntervalMin), { "$it min" }, { v -> vm.updateSettings { it.copy(movementIntervalMin = v) } })
                    FieldLabel("Work hours")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { timeFor = "workStart" }) { Text("From ${formatTime(s.workStart)}") }
                        OutlinedButton(onClick = { timeFor = "workEnd" }) { Text("To ${formatTime(s.workEnd)}") }
                    }
                    FieldLabel("Work days")
                    ChipSelector(orderedDays(p?.weekStartDay ?: 1), s.workDays, { dayShort(it) }, { d ->
                        vm.updateSettings { it.copy(workDays = if (d in it.workDays) it.workDays - d else it.workDays + d) }
                    })
                }
            }
            AppCard {
                SwitchRow("Water", "Only until your target (if set) is reached", s.hydrationReminders) { v -> vm.updateSettings { it.copy(hydrationReminders = v) } }
                if (s.hydrationReminders) ChipSelector(listOf(60, 90, 120, 180), setOf(s.hydrationIntervalMin), { "Every $it min" },
                    { v -> vm.updateSettings { it.copy(hydrationIntervalMin = v) } })
            }
            AppCard {
                SwitchRow("Daily check-in", "Skipped if you've already checked in", s.checkInReminder) { v -> vm.updateSettings { it.copy(checkInReminder = v) } }
                if (s.checkInReminder) OutlinedButton(onClick = { timeFor = "checkIn" }) { Text("At ${formatTime(s.checkInTime)}") }
            }
            AppCard {
                SwitchRow("Weekly review", null, s.weeklyReviewReminder) { v -> vm.updateSettings { it.copy(weeklyReviewReminder = v) } }
                if (s.weeklyReviewReminder) {
                    ChipSelector(orderedDays(p?.weekStartDay ?: 1), setOf(s.weeklyReviewDay), { dayShort(it) }, { d -> vm.updateSettings { it.copy(weeklyReviewDay = d) } })
                    OutlinedButton(onClick = { timeFor = "review" }) { Text("At ${formatTime(s.weeklyReviewTime)}") }
                }
            }
            AppCard {
                Text("Quiet hours", style = MaterialTheme.typography.titleMedium)
                Muted("Interval reminders (movement, water) stay silent in this window.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { timeFor = "quietStart" }) { Text("From ${formatTime(s.quietStart)}") }
                    OutlinedButton(onClick = { timeFor = "quietEnd" }) { Text("To ${formatTime(s.quietEnd)}") }
                }
                FieldLabel("Snooze length")
                ChipSelector(listOf(5, 10, 15, 30), setOf(s.snoozeMinutes), { "$it min" }, { v -> vm.updateSettings { it.copy(snoozeMinutes = v) } })
            }
            Muted("Habit reminders are set per habit on the Habits screen.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
        }
    }
    timeFor?.let { key ->
        val initial: LocalTime = when (key) {
            "workStart" -> s.workStart; "workEnd" -> s.workEnd; "checkIn" -> s.checkInTime; "review" -> s.weeklyReviewTime
            "quietStart" -> s.quietStart; else -> s.quietEnd
        }
        TimePickerDialog(initial, { t ->
            vm.updateSettings {
                when (key) {
                    "workStart" -> it.copy(workStart = t); "workEnd" -> it.copy(workEnd = t); "checkIn" -> it.copy(checkInTime = t)
                    "review" -> it.copy(weeklyReviewTime = t); "quietStart" -> it.copy(quietStart = t); else -> it.copy(quietEnd = t)
                }
            }
        }, { timeFor = null })
    }
}

// ---------------------------------------------------------------------------------------------- safety

@Composable
fun SafetyScreen(onBack: () -> Unit) {
    AppScaffold("Safety", onBack = onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Banner("Stop immediately and seek urgent medical help for chest pain or pressure, fainting or near-fainting, severe shortness of breath, " +
                "or sudden weakness, numbness, confusion or trouble speaking.", Tone.WARNING, Icons.Filled.Shield)
            AppCard {
                Text("Pain during exercise", style = MaterialTheme.typography.titleMedium)
                Text("Mild, dull muscle effort is normal. Sharp, joint or worsening pain is not: stop the exercise, swap it or end the session. " +
                    "Use “Flag discomfort” in a workout so progression pauses for that exercise.")
                Spacer(Modifier.height(6.dp))
                Text("See a qualified professional for pain that is severe, persistent (more than a few days), or getting worse.")
            }
            AppCard {
                Text("How suggestions work", style = MaterialTheme.typography.titleMedium)
                Text("Plans and progression are rule-based and conservative. Your restrictions always filter what's suggested. " +
                    "Load increases are only suggested after you hit the top of your rep range twice with no discomfort, and never applied without your tap.")
            }
            AppCard {
                Text("Not medical advice", style = MaterialTheme.typography.titleMedium)
                Text("FitTrack is a personal fitness log. Check-in readiness is a simple wellness heuristic, not a clinical score, and the app doesn't diagnose, " +
                    "treat or interpret health readings.")
            }
        }
    }
}
