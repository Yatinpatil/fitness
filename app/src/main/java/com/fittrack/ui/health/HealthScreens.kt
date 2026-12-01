package com.fittrack.ui.health

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.SwitchRow
import com.fittrack.ui.theme.FitTrackTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class HealthViewModel(private val c: AppContainer) : ViewModel() {
    val granted = MutableStateFlow<Set<String>>(emptySet())
    val settings = c.settings.settings
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val permissions = c.health.permissions
    val dataTypes = c.health.dataTypes
    fun permissionFor(t: kotlin.reflect.KClass<out androidx.health.connect.client.records.Record>) = c.health.permissionFor(t)
    val backgroundSupported = c.health.backgroundSupported()
    val backgroundPermission = c.health.backgroundPermission
    val available = c.health.isAvailable()
    val needsUpdate = c.health.needsUpdate()
    val syncing = MutableStateFlow(false)

    init { refresh() }

    fun refresh() = viewModelScope.launch { granted.value = c.health.granted() }

    fun onPermissionResult(result: Set<String>) = viewModelScope.launch {
        granted.value = c.health.granted()
        if (result.isNotEmpty()) {
            c.settings.update { it.copy(healthConnectEnabled = true) }
            com.fittrack.notifications.BackgroundWork.schedule(c.appContext, c.settings.get())
            sync()
        }
    }

    fun setEnabled(v: Boolean) = viewModelScope.launch {
        c.settings.update { it.copy(healthConnectEnabled = v) }
        com.fittrack.notifications.BackgroundWork.schedule(c.appContext, c.settings.get())
    }

    fun sync() = viewModelScope.launch {
        syncing.value = true
        val r = c.health.sync(30)
        syncing.value = false
        messages.emit(r.error ?: "Imported ${r.days} days of steps, ${r.activities} activities, ${r.nights} nights of sleep, ${r.weights} weigh-ins")
    }
}

@Composable
fun HealthConnectScreen(onBack: () -> Unit) {
    val vm = appViewModel { HealthViewModel(it) }
    val granted by vm.granted.collectAsState()
    val s by vm.settings.collectAsState(initial = com.fittrack.data.prefs.AppSettings())
    val syncing by vm.syncing.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { vm.onPermissionResult(it) }
    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }

    AppScaffold("Health Connect", onBack = onBack, snackbarHost = { SnackbarHost(snack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Muted("Optional. FitNiti can read steps, distance, exercise sessions, weight, sleep, resting heart rate and active calories " +
                "recorded by your phone or watch. Most watches (Samsung, Fitbit, Garmin, Mi, Amazfit and others) share through Health Connect. " +
                "FitNiti never writes to Health Connect, and everything works without it. If you use the AI coach, it can include these readings " +
                "in what it sends to the provider you choose.")
            when {
                vm.needsUpdate -> Banner("Health Connect needs an update from the Play Store.", Tone.WARNING) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")))
                }
                !vm.available -> Banner("Health Connect isn't available on this device. Enter steps manually on the Activity tab.", Tone.INFO)
                else -> {
                    AppCard {
                        val missing = vm.permissions - granted
                        Text("Permissions: ${vm.permissions.size - missing.size} of ${vm.permissions.size} granted", style = MaterialTheme.typography.titleMedium)
                        vm.dataTypes.forEach { (label, type) ->
                            val ok = vm.permissionFor(type) in granted
                            Muted((if (ok) "✓ " else "• ") + label, style = MaterialTheme.typography.bodySmall)
                        }
                        if (vm.backgroundSupported) {
                            Muted((if (vm.backgroundPermission in granted) "✓ " else "• ") + "Read in the background (for the hourly sync)",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (missing.isNotEmpty()) Button(onClick = { launcher.launch(vm.permissions) }) {
                            Text(if (granted.isEmpty()) "Connect" else "Grant remaining")
                        }
                    }
                    if (granted.isNotEmpty()) AppCard {
                        SwitchRow("Use Health Connect data", "Steps from Health Connect replace manual entries", s.healthConnectEnabled, vm::setEnabled)
                        Muted("Last sync: " + (s.lastHealthSyncEpochMs?.let {
                            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
                        } ?: "never"), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = vm::sync, enabled = !syncing) { Text(if (syncing) "Syncing…" else "Sync last 30 days") }
                        Spacer(Modifier.height(8.dp))
                        Muted(
                            (if (vm.backgroundSupported && vm.backgroundPermission in granted) "Syncs about every hour in the background and when you open the app. "
                            else "Syncs when you open the app" + (if (vm.backgroundSupported) "; allow background reading to also sync hourly. " else ". ")) +
                                "Duplicate records are skipped, and overlapping workouts are counted once in active minutes. " +
                                "Active calories are your device's estimate.",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Muted("Imported data also stays in Health Connect. Removing it from FitNiti doesn't delete it there; manage that in Health Connect settings.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Shown by Health Connect when the user asks why FitNiti wants access. Required for the permission flow. */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FitTrackTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Why FitNiti reads health data", style = MaterialTheme.typography.headlineSmall)
                        Rationale()
                        androidx.compose.material3.OutlinedButton(onClick = { com.fittrack.ui.components.openPrivacyPolicy(this@HealthRationaleActivity) }) {
                            Text("Privacy policy")
                        }
                        Button(onClick = { finish() }) { Text("Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Rationale() {
    Text("FitNiti is a personal training log. It reads:")
    Text("• Steps and distance: to show daily movement and your step goal.")
    Text("• Exercise sessions: so walks, runs and rides recorded by your watch count toward active minutes.")
    Text("• Weight: to show your weight trend.")
    Text("• Sleep: for your sleep log and the daily check-in.")
    Text("• Resting heart rate: shown with your other measurements.")
    Text("• Active calories: shown as your device's estimate on the Activity tab.")
    Text("These readings are stored on this phone and nothing is written back to Health Connect. FitNiti's developer never receives them. " +
        "If you use the optional AI coach, a summary that can include these readings is sent to the AI provider you choose, only when you send a " +
        "message or photo, and only after you agree. You can revoke access at any time in Health Connect.")
    Banner("You can use FitNiti fully without Health Connect.", Tone.INFO, Icons.Filled.Favorite)
}
