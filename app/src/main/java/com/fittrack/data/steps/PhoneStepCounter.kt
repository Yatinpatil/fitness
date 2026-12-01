package com.fittrack.data.steps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.domain.activity.PhoneStepMath
import com.fittrack.domain.activity.SedentaryMath
import com.fittrack.domain.model.DataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val Context.phoneStepStore by preferencesDataStore(name = "phone_steps")

/**
 * FitTrack's own step counting from the phone's hardware step counter. [StepCounterService] feeds readings in;
 * this turns them into "This phone" rows in daily_steps (with hourly counts, so sedentary time works too).
 * The last reading is kept in its own store, not in settings, so backups never carry a stale counter value.
 */
class PhoneStepCounter(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {
    private val keyValue = longPreferencesKey("last_value")
    private val keyAt = longPreferencesKey("last_at_ms")
    private val keyElapsed = longPreferencesKey("last_elapsed_ms")
    private val mutex = Mutex()

    fun hasSensor(): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Android 10+ asks for "Physical activity" before an app may read the step counter. */
    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    fun todayFlow(): Flow<DailyStepsEntity?> = db.stepsDao().observe(LocalDate.now(), DataSource.PHONE)

    suspend fun today(): Int = db.stepsDao().get(LocalDate.now(), DataSource.PHONE)?.steps ?: 0

    /** Adds the steps since the previous reading and returns today's total. */
    suspend fun record(reading: PhoneStepMath.Reading): Int = mutex.withLock {
        val prev = last()
        val zone = ZoneId.systemDefault()
        val dao = db.stepsDao()
        for ((date, hours) in PhoneStepMath.split(prev, reading, zone)) {
            val existing = dao.get(date, DataSource.PHONE)
            val merged = PhoneStepMath.merge(SedentaryMath.decode(existing?.hourly), hours)
            dao.upsert(DailyStepsEntity(date, DataSource.PHONE, merged.sum(), updatedAt = Instant.now(), hourly = SedentaryMath.encode(merged)))
        }
        context.phoneStepStore.edit {
            it[keyValue] = reading.value
            it[keyAt] = reading.atMs
            it[keyElapsed] = reading.elapsedMs
        }
        today()
    }

    private suspend fun last(): PhoneStepMath.Reading? {
        val p = context.phoneStepStore.data.first()
        val v = p[keyValue] ?: return null
        return PhoneStepMath.Reading(v, p[keyAt] ?: return null, p[keyElapsed] ?: return null)
    }

    /** Turns counting on. Returns null when it's running, or a reason it can't. */
    suspend fun enable(): String? {
        if (!hasSensor()) return NO_SENSOR
        if (!hasPermission()) return NO_PERMISSION
        settings.update { it.copy(phoneStepsEnabled = true) }
        return if (StepCounterService.start(context)) null else "Couldn't start step counting. Open FitTrack and try again."
    }

    /** Turns counting off and forgets the baseline, so turning it on later doesn't spread a long gap over past days. */
    suspend fun disable() {
        settings.update { it.copy(phoneStepsEnabled = false) }
        StepCounterService.stop(context)
        mutex.withLock { context.phoneStepStore.edit { it.clear() } }
    }

    /** Restarts counting if it's on (app opened, phone restarted, app updated). Safe to call often. */
    suspend fun ensureRunning() {
        if (settings.get().phoneStepsEnabled && hasSensor() && hasPermission()) StepCounterService.start(context)
    }

    companion object {
        const val NO_SENSOR = "This phone has no step sensor, so FitTrack can't count steps itself. Health Connect or manual entry still work."
        const val NO_PERMISSION = "Step counting needs the Physical activity permission. Allow it, or turn it on in Android Settings → Apps → FitTrack → Permissions."
    }
}
