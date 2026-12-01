package com.fittrack

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import com.fittrack.domain.model.ThemeMode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.fittrack.data.prefs.AppSettings
import com.fittrack.notifications.Notifications
import com.fittrack.ui.navigation.AppNavHost
import com.fittrack.ui.navigation.Routes
import com.fittrack.ui.theme.FitTrackTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Routes requested by notification taps; consumed by the nav host. */
    private val routeRequests = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        routeRequests.value = intent?.getStringExtra(Notifications.EXTRA_ROUTE)
        val container = (application as FitTrackApp).container

        setContent {
            val settings by container.settings.settings.collectAsState(initial = AppSettings())
            // Wrap so "not loaded yet" (null) differs from "no profile" (Loaded(null)).
            val profile by remember { container.profiles.profile.map { Loaded(it) } }.collectAsState(initial = null)
            // System bar icons follow the app's theme (which can differ from the phone's), not just the system setting.
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }
            FitTrackTheme(settings.themeMode, settings.dynamicColor) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val loaded = profile
                    if (loaded == null) {
                        Box(Modifier.fillMaxSize())
                    } else {
                        // Decide the start destination once; later profile changes navigate explicitly.
                        val start = remember { if (loaded.value?.onboardingComplete == true) Routes.HOME else Routes.ONBOARDING }
                        AppNavHost(start, routeRequests)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The app is in the foreground here, which Android requires to start the step-counting service.
        val container = (application as FitTrackApp).container
        container.appScope.launch { runCatching { container.phoneSteps.ensureRunning() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifications.EXTRA_ROUTE)?.let { routeRequests.value = it }
    }

    private data class Loaded<T>(val value: T)
}
