package com.fittrack.data.steps

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fittrack.FitTrackApp
import com.fittrack.domain.Units
import com.fittrack.domain.activity.PhoneStepMath
import com.fittrack.notifications.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Keeps the phone's step counter registered so FitTrack sees every step while you carry the phone.
 *
 * Android stops sensor events to apps in the background, so counting runs as a foreground service (type "health")
 * with a quiet, minimised notification showing today's steps. The step counter is a low-power hardware sensor and
 * events are batched, so the phone isn't kept awake. Readings are processed one at a time, in order.
 */
class StepCounterService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val readings = Channel<PhoneStepMath.Reading>(Channel.UNLIMITED)
    private lateinit var counter: PhoneStepCounter
    private var registered = false
    private var shown = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        counter = (application as FitTrackApp).container.phoneSteps
        scope.launch {
            for (r in readings) runCatching { show(counter.record(r)) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start must promote to the foreground promptly, even when already running.
        if (!goForeground(notification(shown.takeIf { it >= 0 }))) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!registered) {
            val sm = getSystemService(SensorManager::class.java)
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            if (sensor == null || !counter.hasPermission()) {
                stopSelf()
                return START_NOT_STICKY
            }
            registered = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, BATCH_LATENCY_US)
            scope.launch { runCatching { show(counter.today()) } }
        }
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val value = event.values.firstOrNull()?.toLong() ?: return
        val nowMs = System.currentTimeMillis()
        val elapsedNowNs = SystemClock.elapsedRealtimeNanos()
        // Batched events carry when the step happened (boot-time clock); fall back to now if a device reports oddly.
        val eventElapsedNs = event.timestamp.takeIf { it in 1..elapsedNowNs } ?: elapsedNowNs
        val atMs = nowMs - (elapsedNowNs - eventElapsedNs) / 1_000_000
        readings.trySend(PhoneStepMath.Reading(value, atMs, eventElapsedNs / 1_000_000))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        if (registered) getSystemService(SensorManager::class.java)?.unregisterListener(this)
        registered = false
        readings.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(n: Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifications.ID_STEPS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        else startForeground(Notifications.ID_STEPS, n)
        true
    } catch (e: Exception) {
        false
    }

    private fun show(steps: Int) {
        if (steps == shown) return
        shown = steps
        Notifications.post(this, Notifications.ID_STEPS, notification(steps))
    }

    private fun notification(steps: Int?): Notification =
        Notifications.builder(this, Notifications.CH_STEPS)
            .setContentTitle(if (steps == null) "Counting steps" else "${Units.grouped(steps)} steps today")
            .setContentText("Counted by this phone's step sensor")
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(Notifications.openApp(this, null, 31))
            .build()

    companion object {
        /** Up to 10 s of steps are batched in the sensor hub before the app is woken. */
        private const val BATCH_LATENCY_US = 10_000_000

        /** Starts or re-promotes the service. False if Android refused (e.g. the app is in the background). */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, StepCounterService::class.java))
            true
        } catch (e: Exception) {
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StepCounterService::class.java))
        }
    }
}
