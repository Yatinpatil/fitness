package com.fittrack.ui.activity

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fittrack.data.steps.PhoneStepCounter
import com.fittrack.domain.Units
import com.fittrack.ui.navigation.appContainer
import com.fittrack.ui.profile.SwitchRow
import kotlinx.coroutines.launch

/**
 * A function that turns phone step counting on, asking for the Physical activity permission first when needed.
 * [onResult] gets null when counting started, or the reason it couldn't.
 */
@Composable
fun rememberPhoneStepsEnabler(onResult: (String?) -> Unit): () -> Unit {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { onResult(if (granted) c.phoneSteps.enable() else PhoneStepCounter.NO_PERMISSION) }
    }
    return {
        when {
            !c.phoneSteps.hasSensor() -> onResult(PhoneStepCounter.NO_SENSOR)
            c.phoneSteps.hasPermission() -> scope.launch { onResult(c.phoneSteps.enable()) }
            else -> launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        }
    }
}

/** The on/off switch with status, used in Profile → Steps. */
@Composable
fun PhoneStepsSetting(enabled: Boolean, modifier: Modifier = Modifier) {
    val c = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val enable = rememberPhoneStepsEnabler { message = it }
    val hasSensor = remember { c.phoneSteps.hasSensor() }
    var permitted by remember { mutableStateOf(c.phoneSteps.hasPermission()) }
    // Re-checked on resume: the permission may change in the system dialog or Android settings.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        permitted = c.phoneSteps.hasPermission()
        onPauseOrDispose { }
    }
    val today by remember { c.phoneSteps.todayFlow() }.collectAsState(initial = null)

    Column(modifier) {
        SwitchRow(
            "Count steps with this phone",
            when {
                !hasSensor -> "This phone has no step sensor. Health Connect or manual entry still work."
                enabled && !permitted -> "Paused: FitNiti needs the Physical activity permission."
                enabled -> "On" + (today?.let { ": ${Units.grouped(it.steps)} steps today" } ?: "") +
                    ". Counts while the phone is in your pocket or hand. A quiet notification stays while it counts."
                else -> "Uses the phone's own step sensor, no other app needed. With Health Connect on too, the higher count is used."
            },
            enabled && hasSensor,
        ) { on ->
            message = null
            if (on) enable() else scope.launch { c.phoneSteps.disable() }
        }
        if (hasSensor && enabled && !permitted) TextButton(onClick = enable) { Text("Allow permission") }
        message?.let { m ->
            Text(m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 2.dp))
            if (m == PhoneStepCounter.NO_PERMISSION) {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }) { Text("Open app settings") }
            }
        }
    }
}
