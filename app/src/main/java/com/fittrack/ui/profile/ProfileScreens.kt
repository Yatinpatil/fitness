package com.fittrack.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    val chart = com.fittrack.ui.theme.LocalChartColors.current
    val cs = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    // Re-checked when the screen resumes, e.g. after coming back from Android's "Alarms & reminders" setting.
    var exactAlarms by remember { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        exactAlarms = Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
        onPauseOrDispose { }
    }
    AppScaffold("Profile") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (p != null) {
                // Header: initials avatar in a gradient ring, name, goal line, edit pill.
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(listOf(cs.primary, cs.secondary))).padding(3.dp)
                        .clip(CircleShape).background(cs.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        Text(initials(p.displayName), style = MaterialTheme.typography.headlineMedium, color = cs.primary)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(p.displayName ?: "You", style = MaterialTheme.typography.headlineSmall)
                    Muted("${p.primaryGoal.label} · ${p.experience.label}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.FilledTonalButton(onClick = onEdit, shape = CircleShape,
                        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = cs.surfaceContainerHigh)) {
                        Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Edit profile")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.fittrack.ui.components.StatTile(Icons.Filled.FitnessCenter, "${p.workoutDays.size}", "days / week", cs.primary, Modifier.weight(1f), onEdit)
                    com.fittrack.ui.components.StatTile(Icons.Filled.Timer, "${p.sessionMinutes}", "min / session", chart.violet, Modifier.weight(1f), onEdit)
                    com.fittrack.ui.components.StatTile(Icons.AutoMirrored.Filled.DirectionsWalk, com.fittrack.domain.Units.grouped(p.stepGoal), "steps / day",
                        chart.amber, Modifier.weight(1f), onEdit)
                }
                AppCard(brush = com.fittrack.ui.components.heroBrush(), onClick = onEdit) {
                    Text("My targets", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(
                            "${p.activeMinutesGoal} active min",
                            p.waterGoalMl?.let { "${com.fittrack.domain.Units.grouped(it)} ml water" },
                            p.calorieGoal?.let { "${com.fittrack.domain.Units.grouped(it)} kcal" },
                            p.proteinGoalG?.let { "$it g protein" },
                            p.fruitVegGoal?.let { "$it fruit & veg" },
                        ).forEach { com.fittrack.ui.components.Tag(it, cs.surfaceContainerHigh, cs.onSurface) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Muted(if (p.equipment.isEmpty()) "Bodyweight only" else p.equipment.joinToString { it.label }, style = MaterialTheme.typography.bodySmall)
                }
            }
            SettingsGroup("Settings") {
                NavRow(Icons.Filled.Person, "Goals, schedule & equipment", "Restrictions, targets, units", cs.primary, onEdit)
                NavRow(Icons.Filled.Notifications, "Reminders", "Workout, movement, water, check-in, review", chart.amber, onReminders)
                NavRow(Icons.Filled.Favorite, "Health Connect", if (s.healthConnectEnabled) "Connected" else "Optional: steps, sleep, weight", Color(0xFFFF6B81), onHealth)
                NavRow(Icons.Filled.Restaurant, "Food", if (s.nutritionEnabled) "Targets, saved meals, your own foods" else "Off", chart.amber, onNutrition)
                NavRow(Icons.Filled.AutoAwesome, "AI coach", if (s.coachEnabled) "API key, model, spending limits" else "Off", chart.violet, onCoach)
            }
            SettingsGroup("Steps") {
                com.fittrack.ui.activity.PhoneStepsSetting(s.phoneStepsEnabled, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            SettingsGroup("Data & safety") {
                NavRow(Icons.Filled.Save, "Data & backup", "Export, import, auto-backup, reset", chart.blue, onData)
                NavRow(Icons.Filled.Shield, "Safety", "When to stop and get help", cs.error, onSafety)
            }
            SettingsGroup("Appearance") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    com.fittrack.ui.components.SegmentedPills(listOf("Dark", "Light", "System"),
                        listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM).indexOf(s.themeMode).coerceAtLeast(0),
                        { i -> vm.updateSettings { it.copy(themeMode = listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM)[i]) } })
                    Spacer(Modifier.height(6.dp))
                    if (Build.VERSION.SDK_INT >= 31) SwitchRow("Wallpaper colours", "Use Android dynamic colour", s.dynamicColor) { v -> vm.updateSettings { it.copy(dynamicColor = v) } }
                    SwitchRow("Haptics", "Buzz when a set is completed", s.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
                    SwitchRow("Keep screen on", "During workouts", s.keepScreenOn) { v -> vm.updateSettings { it.copy(keepScreenOn = v) } }
                    SwitchRow("Rest timer alert", "Notify when rest ends, even with the screen off", s.restTimerAlerts) { v -> vm.updateSettings { it.copy(restTimerAlerts = v) } }
                    if (s.restTimerAlerts && !exactAlarms) {
                        Muted("Android may delay the alert by a minute or so. Allow exact alarms for an on-time alert.", style = MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.TextButton(onClick = {
                            if (Build.VERSION.SDK_INT >= 31) {
                                runCatching {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        android.net.Uri.parse("package:${context.packageName}")))
                                }
                            }
                        }) { Text("Allow exact alarms") }
                    }
                }
            }
            SettingsGroup("About") {
                NavRow(Icons.Filled.Policy, "Privacy policy", "What stays on your phone and what the coach sends", chart.blue) {
                    com.fittrack.ui.components.openPrivacyPolicy(context)
                }
                NavRow(Icons.Filled.Email, "Contact & feedback", com.fittrack.BuildConfig.SUPPORT_EMAIL, cs.primary) {
                    com.fittrack.ui.components.emailSupport(context)
                }
            }
            Muted("FitNiti ${com.fittrack.BuildConfig.VERSION_NAME} · your data is stored on this phone; the optional AI coach sends what you ask to the provider you pick",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun initials(name: String?): String =
    name?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }?.take(2)?.joinToString("") { it.first().uppercase() }?.ifEmpty { null } ?: "Me"

@Composable
private fun SettingsGroup(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column {
        Muted(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp, top = 4.dp))
        AppCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp), content = content)
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, tint: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        com.fittrack.ui.components.IconBubble(icon, tint, size = 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Muted(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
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
                Banner("Notifications are off for FitNiti. Tap to allow them.", Tone.WARNING, Icons.Filled.Notifications) {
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
                Text("FitNiti is a personal fitness log. Check-in readiness is a simple wellness heuristic, not a clinical score, and the app doesn't diagnose, " +
                    "treat or interpret health readings.")
            }
        }
    }
}
