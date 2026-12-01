package com.fittrack.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class DataViewModel(private val c: AppContainer) : ViewModel() {
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val busy = MutableStateFlow(false)

    private fun run(block: suspend () -> String) = viewModelScope.launch {
        busy.value = true
        val msg = runCatching { block() }.getOrElse { "Failed: ${it.message}" }
        busy.value = false
        messages.emit(msg)
    }

    val settings = c.settings.settings

    fun exportJson(uri: android.net.Uri) = run { c.backup.exportJson(uri); "Backup saved" }

    /** Keeps write access to the chosen file, saves a first backup there and schedules the daily one. */
    fun enableAuto(uri: android.net.Uri) = run {
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            c.appContext.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            return@run "That location doesn't allow automatic backups. Pick a file on the phone, or in Google Drive or another cloud app."
        }
        c.backup.exportJson(uri)
        c.settings.update { it.copy(autoBackupUri = uri.toString(), autoBackupLastMs = System.currentTimeMillis(), autoBackupError = null) }
        com.fittrack.notifications.BackgroundWork.schedule(c.appContext, c.settings.get())
        "Automatic backup is on. The first backup is saved."
    }

    fun disableAuto() = run {
        val uri = c.settings.get().autoBackupUri
        uri?.let {
            runCatching {
                c.appContext.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(it),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        c.settings.update { it.copy(autoBackupUri = null, autoBackupError = null) }
        com.fittrack.notifications.BackgroundWork.schedule(c.appContext, c.settings.get())
        "Automatic backup is off"
    }

    fun backupNow() = run {
        val uri = c.settings.get().autoBackupUri ?: return@run "Automatic backup is off"
        c.backup.exportJson(android.net.Uri.parse(uri))
        c.settings.update { it.copy(autoBackupLastMs = System.currentTimeMillis(), autoBackupError = null) }
        "Backed up"
    }
    fun exportCsv(uri: android.net.Uri) = run { c.backup.exportCsvZip(uri); "CSV export saved" }
    fun import(uri: android.net.Uri, onDone: () -> Unit) = run {
        val m = c.backup.importJson(uri)
        c.reminders.rescheduleAll()
        onDone()
        m
    }
    fun reset(onDone: () -> Unit) = run {
        c.backup.resetAll()
        // Everything else the app keeps: meal photo files, AI provider keys, and the step counter's state.
        runCatching { c.nutrition.cleanupPhotos() }
        runCatching { c.coach.clearAllKeys() }
        runCatching { c.phoneSteps.disable() }
        c.reminders.rescheduleAll()
        onDone()
        "All data deleted"
    }
}

@Composable
fun DataScreen(onBack: () -> Unit, onReset: () -> Unit) {
    val vm = appViewModel { DataViewModel(it) }
    val busy by vm.busy.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pendingImport by remember { mutableStateOf<android.net.Uri?>(null) }
    var resetStep by remember { mutableStateOf(0) }
    val stamp = LocalDate.now().toString()
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportJson) }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::exportCsv) }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pendingImport = it }
    val autoPick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::enableAuto) }
    val s by vm.settings.collectAsState(initial = com.fittrack.data.prefs.AppSettings())
    LaunchedEffect(Unit) { vm.messages.collect { scope.launch { snack.showSnackbar(it) } } }

    AppScaffold("Data & backup", onBack = onBack, snackbarHost = { SnackbarHost(snack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppCard {
                Text("Full backup (JSON)", style = MaterialTheme.typography.titleMedium)
                Muted("Everything: profile, settings, plans, workouts, activities, measurements, sleep, food, goals, habits and coach chats. Restore it on any phone.")
                Spacer(Modifier.height(8.dp))
                Button(enabled = !busy, onClick = { exportJson.launch("fitniti-backup-$stamp.json") }) { Text("Save backup") }
            }
            AppCard {
                Text("Spreadsheet export (CSV)", style = MaterialTheme.typography.titleMedium)
                Muted("A zip of CSV files (workouts, sets, activities, steps, measurements, check-ins, sleep, water, meals, habits) for Excel or Sheets.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(enabled = !busy, onClick = { exportCsv.launch("fitniti-export-$stamp.zip") }) { Text("Export CSV") }
            }
            AppCard {
                Text("Restore from backup", style = MaterialTheme.typography.titleMedium)
                Muted("Replaces all current data with the backup's contents.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(enabled = !busy, onClick = { importJson.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }) { Text("Choose backup file") }
            }
            AppCard {
                Text("Automatic daily backup", style = MaterialTheme.typography.titleMedium)
                val auto = s.autoBackupUri
                if (auto == null) {
                    Muted("Saves a full JSON backup once a day to a file you choose. Pick a location in Google Drive (or another cloud app) to keep a copy " +
                        "off the phone.")
                    Spacer(Modifier.height(8.dp))
                    Button(enabled = !busy, onClick = { autoPick.launch("fitniti-auto-backup.json") }) { Text("Choose where to save") }
                } else {
                    Muted("On. Last backup: " + (s.autoBackupLastMs?.let {
                        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm"))
                    } ?: "not yet"), style = MaterialTheme.typography.bodySmall)
                    s.autoBackupError?.let { Muted("Last attempt failed: $it", style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy, onClick = vm::backupNow) { Text("Back up now") }
                        OutlinedButton(enabled = !busy, onClick = vm::disableAuto) { Text("Turn off") }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Muted("Meal photos aren't included in backups (they'd make the file very large). Android's built-in backup also copies app data to " +
                    "your Google account when device backup is on.", style = MaterialTheme.typography.labelSmall)
            }
            AppCard {
                Text("Delete everything", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                Muted("Removes all data from this app and restarts setup. Health Connect data is not affected.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(enabled = !busy, onClick = { resetStep = 1 }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete all data", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    pendingImport?.let { uri ->
        ConfirmDialog("Replace all data?", "Everything currently in FitNiti is replaced by the backup. Consider saving a backup first.", "Restore",
            onConfirm = { vm.import(uri) {} }, onDismiss = { pendingImport = null }, destructive = true)
    }
    if (resetStep == 1) ConfirmDialog("Delete all data?", "Workouts, plans, measurements, food and meal photos, coach chats, API keys, habits and settings will be erased from this phone.", "Continue",
        onConfirm = { resetStep = 2 }, onDismiss = { if (resetStep == 1) resetStep = 0 }, destructive = true)
    if (resetStep == 2) ConfirmDialog("Are you sure?", "This can't be undone.", "Delete everything",
        onConfirm = { vm.reset(onReset) }, onDismiss = { resetStep = 0 }, destructive = true)
}
